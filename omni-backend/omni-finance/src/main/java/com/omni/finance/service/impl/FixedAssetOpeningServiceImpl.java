package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.finance.AssetOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.client.FixedAssetOpeningClient;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.dto.FixedAssetOpeningDtos;
import com.omni.finance.entity.FinFixedAsset;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinOpeningBatch;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.entity.FinVoucherLine;
import com.omni.finance.mapper.FinFixedAssetMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinOpeningBatchMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.FixedAssetOpeningService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

/** 在 Finance 本地事务中登记资产子账和接续计划，同时引用原总账期初。 */
@Service
@RequiredArgsConstructor
public class FixedAssetOpeningServiceImpl implements FixedAssetOpeningService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final FinLedgerMapper ledgers;
    private final FinOpeningBatchMapper batches;
    private final FinVoucherMapper vouchers;
    private final FinVoucherLineMapper voucherLines;
    private final FinPeriodMapper periods;
    private final FinFixedAssetMapper assets;
    private final FixedAssetPlanWriter plans;
    private final MasterFinancialAccessClient legalAccess;
    private final FixedAssetOpeningClient cards;
    private final ObjectMapper json;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode;

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public FixedAssetOpeningDtos.Receipt importOpening(FixedAssetOpeningDtos.ImportCmd command) {
        FinLedger ledger = authorizedLedger();
        FinOpeningBatch batch = openingBatch(ledger, command.batchKey());
        FinVoucher voucher = usableVoucher(ledger, batch, true);
        batch = openingBatch(ledger, command.batchKey());

        List<Line> lines = normalize(command.assets(), voucher.getBusinessDate());
        String digest = digest(lines);
        if (batch.getFixedAssetSha256() != null) {
            if (!digest.equals(batch.getFixedAssetSha256())) {
                throw new BusinessException(409, "同一总账期初批次已绑定其他资产清单");
            }
            return storedReceipt(batch);
        }

        Controls controls = controls(voucher);
        BigDecimal cost = lines.stream().map(Line::cost).reduce(ZERO, BigDecimal::add);
        BigDecimal accumulated = lines.stream().map(Line::accumulated).reduce(ZERO, BigDecimal::add);
        if (controls.impairment().signum() != 0) {
            throw new BusinessException(409, "当前账簿的期初存在资产减值，需先确认减值开账口径");
        }
        if (cost.compareTo(controls.cost()) != 0 || accumulated.compareTo(controls.accumulated()) != 0) {
            throw new BusinessException(409, "资产清单原值或累计折旧与 1601、1602 总账控制额不符");
        }

        List<AssetOpeningContracts.Card> verified = lines.stream().map(line -> requireCard(ledger, voucher, line)).toList();
        var period = periods.lockByDate(ledger.getTenantId(), ledger.getId(), voucher.getVoucherDate());
        if (period == null || !period.getId().equals(voucher.getPeriodId()) || !"OPEN".equals(period.getStatus())) {
            throw new BusinessException(409, "原总账期初所属期间须保持开放才能首次导入资产");
        }
        var guard = ledgers.lockOpeningGuard(ledger.getTenantId(), ledger.getId(), voucher.getBusinessDate());
        if (guard != null && "ACTIVE".equals(guard.status())) {
            throw new BusinessException(409, "账簿已启用，当前资产清单须按正式更正处理");
        }

        String operator = ServiceIdentityContext.require().username();
        List<FixedAssetOpeningDtos.AssetReceipt> result = new ArrayList<>();
        try {
            for (int index = 0; index < lines.size(); index++) {
                result.add(saveAsset(ledger, voucher, lines.get(index), verified.get(index), operator));
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "同一旧账资产或实物卡已登记财务子账");
        }
        FixedAssetOpeningDtos.Receipt receipt = view("MATCHED", ledger, batch, voucher, controls, result);
        if (batches.update(null, new LambdaUpdateWrapper<FinOpeningBatch>()
                .eq(FinOpeningBatch::getTenantId, ledger.getTenantId()).eq(FinOpeningBatch::getId, batch.getId())
                .isNull(FinOpeningBatch::getFixedAssetSha256)
                .set(FinOpeningBatch::getFixedAssetSha256, digest).set(FinOpeningBatch::getFixedAssetReceipt, encode(receipt))
                .set(FinOpeningBatch::getUpdateBy, operator).setSql("version = version + 1")) != 1) {
            throw new BusinessException(409, "资产期初批次状态已改变，请按原键回查");
        }
        return receipt;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FixedAssetOpeningDtos.Receipt receipt(String batchKey) {
        FinLedger ledger = authorizedLedger();
        FinOpeningBatch batch = openingBatch(ledger, batchKey);
        FinVoucher voucher = usableVoucher(ledger, batch, false);
        if (batch.getFixedAssetSha256() != null) {
            return storedReceipt(batch);
        }
        Controls totals = controls(voucher);
        String status = totals.impairment().signum() != 0 || totals.cost().signum() < 0
                || totals.accumulated().signum() < 0 || totals.cost().compareTo(totals.accumulated()) < 0
                ? "BLOCKED" : totals.cost().signum() == 0 ? "NOT_APPLICABLE" : "PENDING";
        return view(status, ledger, batch, voucher, totals, List.of());
    }

    private FinLedger authorizedLedger() {
        var actor = ServiceIdentityContext.require();
        FinLedger ledger = ledgers.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, actor.tenantId()).eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        legalAccess.requireScope(actor.tenantId(), actor.userId(), ledger.getLegalEntityCode());
        return ledger;
    }

    private FinOpeningBatch openingBatch(FinLedger ledger, String key) {
        FinOpeningBatch batch = batches.findInLedger(ledger.getTenantId(), ledger.getId(), key);
        if (batch == null || batch.getVoucherId() == null || !"IMPORTED".equals(batch.getStatus())) {
            throw new BusinessException(404, "当前账簿未找到已过账的总账期初批次");
        }
        return batch;
    }

    private FinVoucher usableVoucher(FinLedger ledger, FinOpeningBatch batch, boolean lock) {
        FinVoucher voucher = vouchers.usableOpening(ledger, batch, lock);
        if (voucher == null) {
            throw new BusinessException(409, "原凭证不可用于固定资产期初");
        }
        return voucher;
    }

    private Controls controls(FinVoucher voucher) {
        List<FinVoucherLine> entries = voucherLines.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                .eq(FinVoucherLine::getTenantId, voucher.getTenantId()).eq(FinVoucherLine::getVoucherId, voucher.getId())
                .in(FinVoucherLine::getAccountCode, "1601", "1602", "1603"));
        return new Controls(netDebit(entries, "1601"), netDebit(entries, "1602").negate(),
                netDebit(entries, "1603").negate());
    }

    private BigDecimal netDebit(List<FinVoucherLine> entries, String code) {
        return entries.stream().filter(line -> code.equals(line.getAccountCode()))
                .map(line -> line.getDebitAmount().subtract(line.getCreditAmount())).reduce(ZERO, BigDecimal::add);
    }

    private List<Line> normalize(List<FixedAssetOpeningDtos.Line> input, LocalDate openingDate) {
        List<Line> lines = new ArrayList<>();
        var unique = new HashSet<Long>();
        YearMonth openingMonth = YearMonth.from(openingDate);
        for (var row : input) {
            if (!unique.add(row.assetId())) {
                throw new BusinessException(409, "同一期初清单内实物卡重复");
            }
            BigDecimal cost = money(row.originalCost());
            BigDecimal accumulated = money(row.accumulatedDepreciation());
            BigDecimal impairment = money(row.accumulatedImpairment());
            BigDecimal residual = money(row.residualValue());
            BigDecimal net = money(row.netValue());
            if (impairment.signum() != 0) {
                throw new BusinessException(409, "当前固定资产期初仅处理无减值旧卡");
            }
            BigDecimal left = net.subtract(residual);
            if (cost.signum() <= 0 || cost.subtract(accumulated).compareTo(net) != 0 || left.signum() < 0
                    || row.remainingMonths() > row.usefulLifeMonths() || (row.remainingMonths() == 0) != (left.signum() == 0)) {
                throw new BusinessException(409, "固定资产原值、已提折旧、净值、残值或剩余寿命不匹配");
            }
            YearMonth legacyThrough = YearMonth.parse(row.legacyThroughPeriod());
            YearMonth latestLegacyMonth = openingDate.getDayOfMonth() == 1 ? openingMonth.minusMonths(1) : openingMonth;
            if (row.legacyCapitalizedDate().isAfter(row.depreciationStartDate())
                    || row.legacyCapitalizedDate().isAfter(openingDate)
                    || row.depreciationStartDate().isAfter(legacyThrough.plusMonths(1).atEndOfMonth())
                    || legacyThrough.isBefore(openingMonth.minusMonths(1)) || legacyThrough.isAfter(latestLegacyMonth)
                    || (accumulated.signum() > 0 && legacyThrough.isBefore(YearMonth.from(row.depreciationStartDate())))) {
                throw new BusinessException(409, "旧账折旧截止月或折旧起始日与开账日期不衔接");
            }
            lines.add(new Line(row.assetId(), cost, accumulated, residual, net, row.usefulLifeMonths(),
                    row.remainingMonths(), row.legacyCapitalizedDate(), row.depreciationStartDate(), legacyThrough.toString(),
                    legacyThrough.plusMonths(1).toString(), row.depreciationPolicyRef().strip(),
                    row.legacyDepreciationRef().strip()));
        }
        lines.sort(Comparator.comparing(Line::id));
        return lines;
    }

    private AssetOpeningContracts.Card requireCard(FinLedger ledger, FinVoucher voucher, Line line) {
        try {
            var response = cards.card(ledger.getTenantId(), ledger.getTenantId(), line.id());
            var card = response == null ? null : response.getData();
            if (response != null && response.getCode() == 404) {
                throw new BusinessException(409, "缺少同一切换日的有效实物期初卡");
            }
            if (response == null || response.getCode() != 200 || card == null) {
                throw new BusinessException(503, "暂时无法核对实物期初来源");
            }
            if (!ledger.getTenantId().equals(card.tenantId()) || !line.id().equals(card.assetId())
                    || !ledger.getLegalEntityCode().equals(card.legalEntityCode())
                    || !ledger.getBaseCurrency().equals(card.currencyCode())
                    || !voucher.getBusinessDate().equals(card.openingDate())
                    || line.cost().compareTo(money(card.originalCost())) != 0) {
                throw new BusinessException(409, "实物期初卡与总账法人、币种、基准日或原值不一致");
            }
            return card;
        } catch (FeignException.NotFound exception) {
            throw new BusinessException(409, "缺少同一切换日的有效实物期初卡");
        } catch (FeignException exception) {
            throw new BusinessException(503, "暂时无法核对实物期初来源");
        }
    }

    private FixedAssetOpeningDtos.AssetReceipt saveAsset(FinLedger ledger, FinVoucher voucher, Line line,
                                                         AssetOpeningContracts.Card card, String operator) {
        if (assets.exists(new LambdaQueryWrapper<FinFixedAsset>()
                .eq(FinFixedAsset::getTenantId, ledger.getTenantId()).eq(FinFixedAsset::getLedgerId, ledger.getId())
                .eq(FinFixedAsset::getAssetRefId, card.assetId()))) {
            throw new BusinessException(409, "实物期初卡已关联固定资产子账");
        }
        FinFixedAsset asset = new FinFixedAsset();
        asset.setTenantId(ledger.getTenantId());
        asset.setLedgerId(ledger.getId());
        asset.setAssetRefId(card.assetId());
        asset.setAssetNo(card.assetNo());
        asset.setAssetName(card.assetName());
        asset.setCategoryCode(card.categoryCode());
        asset.setOriginalCost(line.cost());
        asset.setResidualValue(line.residual());
        asset.setUsefulLifeMonths(line.life());
        asset.setStartDate(line.start());
        asset.setAccumulatedDepreciation(line.accumulated());
        asset.setNetValue(line.net());
        asset.setSourceType("OPENING");
        asset.setSourceActionId("OPENING-CARD:" + card.assetId());
        asset.setCapitalizedDate(line.capitalized());
        asset.setOpeningDate(voucher.getBusinessDate());
        asset.setVoucherId(voucher.getId());
        asset.setStatus("ACTIVE");
        asset.setVersion(0);
        asset.setDeleted(0);
        asset.setCreateBy(operator);
        asset.setUpdateBy(operator);
        assets.insert(asset);
        if (line.remaining() > 0) {
            plans.write(asset, YearMonth.parse(line.first()), line.remaining(), line.net().subtract(line.residual()));
        }
        return new FixedAssetOpeningDtos.AssetReceipt(asset.getId(), card.assetId(), card.assetNo(), card.sourceSystem(),
                card.sourceCardId(), card.sourceCardNo(), card.legacyRef(), line.cost().toPlainString(),
                line.accumulated().toPlainString(), line.net().toPlainString(), line.residual().toPlainString(),
                line.life(), line.remaining(), line.capitalized(), line.start(), line.through(),
                line.remaining() > 0 ? line.first() : null,
                line.policy(), line.reference());
    }

    private FixedAssetOpeningDtos.Receipt view(String status, FinLedger ledger, FinOpeningBatch batch, FinVoucher voucher,
                                               Controls controls, List<FixedAssetOpeningDtos.AssetReceipt> result) {
        return new FixedAssetOpeningDtos.Receipt(status, batch.getBatchKey(), voucher.getId(), ledger.getLedgerCode(),
                ledger.getLegalEntityCode(), ledger.getBaseCurrency(), voucher.getBusinessDate(), controls.cost().toPlainString(),
                controls.accumulated().toPlainString(),
                controls.cost().subtract(controls.accumulated()).subtract(controls.impairment()).toPlainString(), result);
    }

    private BigDecimal money(String amount) {
        return new BigDecimal(amount).setScale(2);
    }

    private String encode(Object payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法保存固定资产期初回执", exception);
        }
    }

    private String digest(List<Line> lines) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(lines)));
        } catch (NoSuchAlgorithmException | JsonProcessingException exception) {
            throw new IllegalStateException("无法生成固定资产期初摘要", exception);
        }
    }

    private FixedAssetOpeningDtos.Receipt storedReceipt(FinOpeningBatch batch) {
        try {
            return json.readValue(batch.getFixedAssetReceipt(), FixedAssetOpeningDtos.Receipt.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法读取固定资产期初回执", exception);
        }
    }

    private record Controls(BigDecimal cost, BigDecimal accumulated, BigDecimal impairment) {
    }

    private record Line(Long id, BigDecimal cost, BigDecimal accumulated, BigDecimal residual, BigDecimal net,
                        int life, int remaining, LocalDate capitalized, LocalDate start, String through, String first, String policy,
                        String reference) {
    }
}
