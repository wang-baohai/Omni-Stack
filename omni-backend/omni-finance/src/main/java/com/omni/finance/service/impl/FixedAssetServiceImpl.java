package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.dto.FixedAssetDtos;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinAssetDisposal;
import com.omni.finance.entity.FinDepreciationPlan;
import com.omni.finance.entity.FinFixedAsset;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.entity.FinVoucherLine;
import com.omni.finance.mapper.FinAssetDisposalMapper;
import com.omni.finance.mapper.FinDepreciationPlanMapper;
import com.omni.finance.mapper.FinFixedAssetMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.FixedAssetService;
import com.omni.finance.service.LedgerPostingService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 固定资产会计实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FixedAssetServiceImpl implements FixedAssetService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final FinFixedAssetMapper assetMapper;
    private final FinDepreciationPlanMapper planMapper;
    private final FinAssetDisposalMapper disposalMapper;
    private final FinLedgerMapper ledgerMapper;
    private final FinVoucherMapper voucherMapper;
    private final FinVoucherLineMapper lineMapper;
    private final LedgerPostingService ledgerPostingService;
    private final FixedAssetPlanWriter planWriter;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FixedAssetDtos.AssetView capitalize(
            Long tenantId, FixedAssetDtos.CapitalizeCmd command) {
        FinLedger ledger = requireLedger(tenantId);
        FinFixedAsset existing = assetMapper.selectOne(new LambdaQueryWrapper<FinFixedAsset>()
                .eq(FinFixedAsset::getTenantId, tenantId)
                .eq(FinFixedAsset::getSourceActionId, command.getSourceActionId())
                .last("LIMIT 1"));
        if (existing != null) {
            return view(existing);
        }
        if ("OPENING".equals(command.getSourceType())) {
            throw new BusinessException(409, "期初资产请使用原总账凭证和固定资产期初入口");
        }
        if (command.getAssetRefId() != null && assetMapper.exists(new LambdaQueryWrapper<FinFixedAsset>()
                .eq(FinFixedAsset::getTenantId, tenantId).eq(FinFixedAsset::getLedgerId, ledger.getId())
                .eq(FinFixedAsset::getAssetRefId, command.getAssetRefId()).isNotNull(FinFixedAsset::getOpeningDate))) {
            throw new BusinessException(409, "该实物卡已通过期初登记，不能再次资本化");
        }
        if (command.getResidualValue().compareTo(command.getOriginalCost()) >= 0) {
            throw new BusinessException(409, "残值必须小于原值");
        }
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("FIXED_ASSET");
        posting.setSourceActionId("CAPITALIZE:" + command.getAssetNo());
        posting.setPostingType("ASSET_CAPITALIZE");
        posting.setBusinessDate(command.getStartDate());
        posting.setCurrencyCode(ledger.getBaseCurrency());
        posting.setMemo("资产资本化 " + command.getAssetNo());
        posting.setLines(List.of(
                line("1601", command.getOriginalCost(), true),
                line(command.getCreditAccountCode(), command.getOriginalCost(), false)));
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        FinFixedAsset asset = new FinFixedAsset();
        asset.setTenantId(tenantId);
        asset.setLedgerId(ledger.getId());
        asset.setAssetRefId(command.getAssetRefId());
        asset.setAssetNo(command.getAssetNo());
        asset.setAssetName(command.getAssetName());
        asset.setCategoryCode(command.getCategoryCode());
        asset.setOriginalCost(command.getOriginalCost().setScale(2, RoundingMode.HALF_UP));
        asset.setResidualValue(command.getResidualValue().setScale(2, RoundingMode.HALF_UP));
        asset.setUsefulLifeMonths(command.getUsefulLifeMonths());
        asset.setStartDate(command.getStartDate());
        asset.setAccumulatedDepreciation(ZERO);
        asset.setNetValue(command.getOriginalCost().setScale(2, RoundingMode.HALF_UP));
        asset.setSourceType(command.getSourceType());
        asset.setSourceActionId(command.getSourceActionId());
        asset.setCapitalizedDate(command.getStartDate());
        asset.setVoucherId(voucher.getId());
        asset.setStatus("ACTIVE");
        asset.setVersion(0);
        asset.setDeleted(0);
        asset.setCreateBy("finance");
        asset.setUpdateBy("finance");
        assetMapper.insert(asset);
        planWriter.write(asset, YearMonth.from(asset.getStartDate()), asset.getUsefulLifeMonths(),
                asset.getOriginalCost().subtract(asset.getResidualValue()));
        return view(asset);
    }

    /** {@inheritDoc} */
    @Override
    public List<FixedAssetDtos.AssetView> assets(Long tenantId) {
        return assetMapper.selectList(new LambdaQueryWrapper<FinFixedAsset>()
                        .eq(FinFixedAsset::getTenantId, tenantId)
                        .orderByAsc(FinFixedAsset::getAssetNo))
                .stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<FixedAssetDtos.PlanView> plans(Long tenantId, String periodCode) {
        LambdaQueryWrapper<FinDepreciationPlan> query = new LambdaQueryWrapper<FinDepreciationPlan>()
                .eq(FinDepreciationPlan::getTenantId, tenantId)
                .orderByAsc(FinDepreciationPlan::getPeriodCode)
                .orderByAsc(FinDepreciationPlan::getFixedAssetId);
        if (periodCode != null && !periodCode.isBlank()) {
            query.eq(FinDepreciationPlan::getPeriodCode, periodCode);
        }
        List<FinDepreciationPlan> plans = planMapper.selectList(query);
        List<FixedAssetDtos.PlanView> result = new ArrayList<>();
        for (FinDepreciationPlan plan : plans) {
            FinFixedAsset asset = assetMapper.selectById(plan.getFixedAssetId());
            FixedAssetDtos.PlanView view = new FixedAssetDtos.PlanView();
            view.setId(plan.getId());
            view.setFixedAssetId(plan.getFixedAssetId());
            view.setAssetNo(asset == null ? null : asset.getAssetNo());
            view.setPeriodCode(plan.getPeriodCode());
            view.setAmount(plan.getAmount().toPlainString());
            view.setStatus(plan.getStatus());
            view.setVoucherId(plan.getVoucherId());
            view.setActionKey(plan.getActionKey());
            result.add(view);
        }
        return result;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FixedAssetDtos.DepreciationResult depreciate(
            Long tenantId, FixedAssetDtos.DepreciationCmd command) {
        FinLedger ledger = requireLedger(tenantId);
        List<FinDepreciationPlan> plans = planMapper.selectList(
                new LambdaQueryWrapper<FinDepreciationPlan>()
                        .eq(FinDepreciationPlan::getTenantId, tenantId)
                        .eq(FinDepreciationPlan::getLedgerId, ledger.getId())
                        .eq(FinDepreciationPlan::getPeriodCode, command.getPeriodCode())
                        .eq(FinDepreciationPlan::getStatus, "PLANNED")
                        .orderByAsc(FinDepreciationPlan::getFixedAssetId));
        BigDecimal total = ZERO;
        int posted = 0;
        for (FinDepreciationPlan plan : plans) {
            if (plan.getAmount().signum() == 0) {
                plan.setStatus("POSTED");
                plan.setActionKey(plan.getActionKey() + ":ZERO");
                if (planMapper.updateById(plan) != 1) {
                    throw new BusinessException(409, "折旧计划已变化，请重新查询期间计划");
                }
                continue;
            }
            FinFixedAsset asset = assetMapper.selectById(plan.getFixedAssetId());
            if (asset == null || !"ACTIVE".equals(asset.getStatus())) {
                continue;
            }
            LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
            posting.setLedgerCode(ledger.getLedgerCode());
            posting.setLegalEntityCode(ledger.getLegalEntityCode());
            posting.setSourceDomain("FIXED_ASSET");
            posting.setSourceActionId(plan.getActionKey());
            posting.setPostingType("DEPRECIATION");
            posting.setBusinessDate(YearMonth.parse(plan.getPeriodCode()).atEndOfMonth());
            posting.setCurrencyCode(ledger.getBaseCurrency());
            posting.setMemo("折旧 " + asset.getAssetNo() + " " + plan.getPeriodCode());
            posting.setLines(List.of(
                    line("6602", plan.getAmount(), true),
                    line("1602", plan.getAmount(), false)));
            LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
            plan.setStatus("POSTED");
            plan.setVoucherId(voucher.getId());
            if (planMapper.updateById(plan) != 1) {
                throw new BusinessException(409, "折旧计划已变化，请重新查询期间计划");
            }
            asset.setAccumulatedDepreciation(
                    asset.getAccumulatedDepreciation().add(plan.getAmount()));
            asset.setNetValue(asset.getOriginalCost()
                    .subtract(asset.getAccumulatedDepreciation())
                    .setScale(2, RoundingMode.HALF_UP));
            if (assetMapper.updateById(asset) != 1) {
                throw new BusinessException(409, "固定资产余额已变化，请重新查询期间计划");
            }
            total = total.add(plan.getAmount());
            posted++;
        }
        FixedAssetDtos.DepreciationResult result = new FixedAssetDtos.DepreciationResult();
        result.setPeriodCode(command.getPeriodCode());
        result.setPosted(posted);
        result.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP).toPlainString());
        result.setPlans(plans(tenantId, command.getPeriodCode()));
        return result;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FixedAssetDtos.DisposalView dispose(
            Long tenantId, FixedAssetDtos.DisposalCmd command) {
        FinAssetDisposal existing = disposalMapper.selectOne(
                new LambdaQueryWrapper<FinAssetDisposal>()
                        .eq(FinAssetDisposal::getTenantId, tenantId)
                        .eq(FinAssetDisposal::getDisposalActionId, command.getDisposalActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return disposalView(existing);
        }
        FinFixedAsset asset = assetMapper.selectOne(new LambdaQueryWrapper<FinFixedAsset>()
                .eq(FinFixedAsset::getTenantId, tenantId)
                .eq(FinFixedAsset::getId, command.getFixedAssetId())
                .last("LIMIT 1"));
        if (asset == null) {
            throw new BusinessException(404, "固定资产不存在");
        }
        if (!"ACTIVE".equals(asset.getStatus())) {
            throw new BusinessException(409, "固定资产已处置");
        }
        if (asset.getOpeningDate() != null && command.getDisposalDate().isBefore(asset.getOpeningDate())) {
            throw new BusinessException(409, "处置日期不能早于资产开账日期");
        }
        FinLedger ledger = requireLedger(tenantId);
        BigDecimal netBookValue = asset.getNetValue();
        BigDecimal gainLoss = command.getProceeds().subtract(netBookValue)
                .setScale(2, RoundingMode.HALF_UP);
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        if (asset.getAccumulatedDepreciation().signum() > 0) {
            lines.add(line("1602", asset.getAccumulatedDepreciation(), true));
        }
        if (command.getProceeds().signum() > 0) {
            lines.add(line(command.getProceedsAccountCode(), command.getProceeds(), true));
        }
        if (gainLoss.signum() < 0) {
            lines.add(line("4103", gainLoss.negate(), true));
        }
        lines.add(line("1601", asset.getOriginalCost(), false));
        if (gainLoss.signum() > 0) {
            lines.add(line("4103", gainLoss, false));
        }
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("FIXED_ASSET");
        posting.setSourceActionId("DISPOSAL:" + command.getDisposalActionId());
        posting.setPostingType("ASSET_DISPOSAL");
        posting.setBusinessDate(command.getDisposalDate());
        posting.setCurrencyCode(ledger.getBaseCurrency());
        posting.setMemo("资产处置 " + asset.getAssetNo());
        posting.setLines(lines);
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        FinAssetDisposal disposal = new FinAssetDisposal();
        disposal.setTenantId(tenantId);
        disposal.setLedgerId(ledger.getId());
        disposal.setFixedAssetId(asset.getId());
        disposal.setDisposalActionId(command.getDisposalActionId());
        disposal.setProceeds(command.getProceeds().setScale(2, RoundingMode.HALF_UP));
        disposal.setNetBookValue(netBookValue);
        disposal.setGainLoss(gainLoss);
        disposal.setVoucherId(voucher.getId());
        disposal.setStatus("POSTED");
        disposal.setDisposalDate(command.getDisposalDate());
        disposal.setVersion(0);
        disposal.setDeleted(0);
        disposal.setCreateBy("finance");
        disposal.setUpdateBy("finance");
        disposalMapper.insert(disposal);
        asset.setStatus("DISPOSED");
        asset.setAccumulatedDepreciation(asset.getOriginalCost());
        asset.setNetValue(ZERO);
        asset.setUpdateBy("finance");
        assetMapper.updateById(asset);
        planMapper.delete(new LambdaQueryWrapper<FinDepreciationPlan>()
                .eq(FinDepreciationPlan::getTenantId, tenantId)
                .eq(FinDepreciationPlan::getFixedAssetId, asset.getId())
                .eq(FinDepreciationPlan::getStatus, "PLANNED"));
        return disposalView(disposal);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FixedAssetDtos.DisposalView writeOff(
            Long tenantId, FixedAssetDtos.WriteOffCmd command) {
        FinAssetDisposal existing = disposalMapper.selectOne(
                new LambdaQueryWrapper<FinAssetDisposal>()
                        .eq(FinAssetDisposal::getTenantId, tenantId)
                        .eq(FinAssetDisposal::getDisposalActionId,
                                "STOCKTAKE:" + command.getSourceActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return disposalView(existing);
        }
        FinFixedAsset asset = assetMapper.selectOne(new LambdaQueryWrapper<FinFixedAsset>()
                .eq(FinFixedAsset::getTenantId, tenantId)
                .eq(FinFixedAsset::getAssetRefId, command.getAssetRefId())
                .eq(FinFixedAsset::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        if (asset == null) {
            throw new BusinessException(409, "未找到可核销的固定资产子账");
        }
        FixedAssetDtos.DisposalCmd disposal = new FixedAssetDtos.DisposalCmd();
        disposal.setDisposalActionId("STOCKTAKE:" + command.getSourceActionId());
        disposal.setFixedAssetId(asset.getId());
        disposal.setProceeds(BigDecimal.ZERO);
        disposal.setProceedsAccountCode("1002");
        disposal.setDisposalDate(LocalDate.now());
        disposal.setReason(command.getReason());
        return dispose(tenantId, disposal);
    }

    /** {@inheritDoc} */
    @Override
    public FixedAssetDtos.AssetReconciliation reconciliation(Long tenantId) {
        FinLedger ledger = requireLedger(tenantId);
        BigDecimal assetGl = ZERO;
        BigDecimal depreciationGl = ZERO;
        List<Long> voucherIds = voucherMapper.selectList(new LambdaQueryWrapper<FinVoucher>()
                        .eq(FinVoucher::getTenantId, tenantId)
                        .eq(FinVoucher::getLedgerId, ledger.getId())
                        .eq(FinVoucher::getStatus, "POSTED"))
                .stream().map(FinVoucher::getId).toList();
        if (!voucherIds.isEmpty()) {
            for (FinVoucherLine line : lineMapper.selectList(
                    new LambdaQueryWrapper<FinVoucherLine>()
                            .eq(FinVoucherLine::getTenantId, tenantId)
                            .in(FinVoucherLine::getVoucherId, voucherIds)
                            .in(FinVoucherLine::getAccountCode, List.of("1601", "1602")))) {
                if ("1601".equals(line.getAccountCode())) {
                    assetGl = assetGl.add(line.getDebitAmount()).subtract(line.getCreditAmount());
                } else {
                    depreciationGl = depreciationGl.add(line.getCreditAmount())
                            .subtract(line.getDebitAmount());
                }
            }
        }
        BigDecimal subledgerCost = ZERO;
        BigDecimal subledgerDepreciation = ZERO;
        for (FinFixedAsset asset : assetMapper.selectList(new LambdaQueryWrapper<FinFixedAsset>()
                .eq(FinFixedAsset::getTenantId, tenantId)
                .eq(FinFixedAsset::getLedgerId, ledger.getId())
                .eq(FinFixedAsset::getStatus, "ACTIVE"))) {
            subledgerCost = subledgerCost.add(asset.getOriginalCost());
            subledgerDepreciation = subledgerDepreciation.add(asset.getAccumulatedDepreciation());
        }
        FixedAssetDtos.AssetReconciliation view = new FixedAssetDtos.AssetReconciliation();
        view.setLedgerCode(ledger.getLedgerCode());
        view.setGlOriginalCost(assetGl.setScale(2, RoundingMode.HALF_UP).toPlainString());
        view.setSubledgerOriginalCost(subledgerCost.toPlainString());
        view.setGlAccumulatedDepreciation(
                depreciationGl.setScale(2, RoundingMode.HALF_UP).toPlainString());
        view.setSubledgerAccumulatedDepreciation(subledgerDepreciation.toPlainString());
        view.setBalanced(assetGl.compareTo(subledgerCost) == 0
                && depreciationGl.compareTo(subledgerDepreciation) == 0);
        return view;
    }

    private FinLedger requireLedger(Long tenantId) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        return ledger;
    }

    private LedgerDtos.PostingLine line(String accountCode, BigDecimal amount, boolean debit) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(accountCode);
        if (debit) {
            line.setDebit(amount);
        } else {
            line.setCredit(amount);
        }
        return line;
    }

    private FixedAssetDtos.AssetView view(FinFixedAsset asset) {
        FixedAssetDtos.AssetView view = new FixedAssetDtos.AssetView();
        view.setId(asset.getId());
        view.setAssetRefId(asset.getAssetRefId());
        view.setAssetNo(asset.getAssetNo());
        view.setAssetName(asset.getAssetName());
        view.setCategoryCode(asset.getCategoryCode());
        view.setOriginalCost(asset.getOriginalCost().toPlainString());
        view.setResidualValue(asset.getResidualValue().toPlainString());
        view.setUsefulLifeMonths(asset.getUsefulLifeMonths());
        view.setStartDate(asset.getStartDate().toString());
        view.setAccumulatedDepreciation(asset.getAccumulatedDepreciation().toPlainString());
        view.setNetValue(asset.getNetValue().toPlainString());
        view.setSourceType(asset.getSourceType());
        view.setSourceActionId(asset.getSourceActionId());
        view.setCapitalizedDate(asset.getCapitalizedDate().toString());
        view.setOpeningDate(asset.getOpeningDate() == null ? null : asset.getOpeningDate().toString());
        view.setVoucherId(asset.getVoucherId());
        view.setStatus(asset.getStatus());
        return view;
    }

    private FixedAssetDtos.DisposalView disposalView(FinAssetDisposal disposal) {
        FixedAssetDtos.DisposalView view = new FixedAssetDtos.DisposalView();
        view.setId(disposal.getId());
        view.setFixedAssetId(disposal.getFixedAssetId());
        view.setDisposalActionId(disposal.getDisposalActionId());
        view.setProceeds(disposal.getProceeds().toPlainString());
        view.setNetBookValue(disposal.getNetBookValue().toPlainString());
        view.setGainLoss(disposal.getGainLoss().toPlainString());
        view.setVoucherId(disposal.getVoucherId());
        view.setStatus(disposal.getStatus());
        view.setDisposalDate(disposal.getDisposalDate().toString());
        return view;
    }
}
