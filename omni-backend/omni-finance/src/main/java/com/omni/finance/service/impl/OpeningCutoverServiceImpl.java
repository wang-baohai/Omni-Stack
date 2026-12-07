package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.dto.OpeningCutoverDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinOpeningCutover;
import com.omni.finance.entity.FinPeriod;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinOpeningCutoverMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.OpeningCutoverService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** 在同一账簿的既有期间锁下冻结及启用开账。 */
@Service
@RequiredArgsConstructor
public class OpeningCutoverServiceImpl implements OpeningCutoverService {

    private final FinLedgerMapper ledgers;
    private final FinPeriodMapper periods;
    private final FinOpeningCutoverMapper cutovers;
    private final FinVoucherMapper vouchers;
    private final MasterFinancialAccessClient legalAccess;
    private final OpeningCutoverReview review;
    private final ObjectMapper json;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode;

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public OpeningCutoverDtos.View begin(OpeningCutoverDtos.BeginCmd command) {
        FinLedger ledger = authorizedLedger();
        String key = command.cutoverKey().strip();
        String freezeRef = command.freezeRef().strip();
        FinOpeningCutover existing = find(ledger, false);
        if (existing != null) {
            return beginReplay(ledger, command, existing, key, freezeRef);
        }
        var linked = periods.lockFromDate(ledger.getTenantId(), ledger.getId(), command.openingDate());
        existing = find(ledger, true);
        if (existing != null) {
            return beginReplay(ledger, command, existing, key, freezeRef);
        }
        requireOpenPeriods(linked, command.openingDate());
        if (vouchers.hasNormalCutoverPosting(ledger.getTenantId(), ledger.getId(), command.openingDate())) {
            throw new BusinessException(409, "切换日之后已有正常凭证，需核对静默窗口后再登记");
        }

        String operator = ServiceIdentityContext.require().username();
        FinOpeningCutover window = new FinOpeningCutover();
        window.setTenantId(ledger.getTenantId());
        window.setLedgerId(ledger.getId());
        window.setCutoverKey(key);
        window.setOpeningDate(command.openingDate());
        window.setFreezeRef(freezeRef);
        window.setStatus("FROZEN");
        window.setCreateBy(operator);
        window.setUpdateBy(operator);
        window.setCreateTime(now());
        window.setUpdateTime(window.getCreateTime());
        cutovers.insert(window);
        return view(ledger, window);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public OpeningCutoverDtos.View get(String cutoverKey) {
        FinLedger ledger = authorizedLedger();
        return view(ledger, requireWindow(ledger, cutoverKey, false));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public OpeningCutoverDtos.View review(String cutoverKey, OpeningCutoverDtos.Manifest request, boolean activate) {
        FinLedger ledger = authorizedLedger();
        FinOpeningCutover window = requireWindow(ledger, cutoverKey, false);
        var manifest = canonical(request);
        String sha = digest(manifest);
        if ("ACTIVE".equals(window.getStatus())) {
            return activeReplay(ledger, window, sha);
        }

        var linked = periods.lockFromDate(ledger.getTenantId(), ledger.getId(), window.getOpeningDate());
        window = requireWindow(ledger, cutoverKey, true);
        if ("ACTIVE".equals(window.getStatus())) {
            return activeReplay(ledger, window, sha);
        }
        requireOpenPeriods(linked, window.getOpeningDate());
        if (window.getOpeningDate().isAfter(LocalDate.now())) {
            throw new BusinessException(409, "在实际切换日到达后核对开账回执");
        }

        var checks = review.check(ledger, window.getOpeningDate(), manifest);
        boolean ready = checks.stream().allMatch(check -> "MATCHED".equals(check.status()));
        String operator = ServiceIdentityContext.require().username();
        LocalDateTime at = now();
        String watermark = vouchers.openingCutoverWatermark(ledger.getTenantId(), ledger.getId(), window.getOpeningDate());
        var result = new OpeningCutoverDtos.Review(ready ? "READY" : "BLOCKED", manifest, checks, operator, at, watermark);
        window.setReviewJson(encode(result));
        window.setUpdateBy(operator);
        window.setUpdateTime(at);
        if (ready && activate) {
            window.setStatus("ACTIVE");
            window.setManifestSha256(sha);
            window.setActivatedBy(operator);
            window.setActivatedAt(at);
        }
        if (cutovers.updateById(window) != 1) {
            throw new BusinessException(409, "切换记录已变化，请按原键查询");
        }
        return view(ledger, window);
    }

    private FinLedger authorizedLedger() {
        var actor = ServiceIdentityContext.require();
        FinLedger ledger = ledgers.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, actor.tenantId()).eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1));
        if (ledger == null) {
            throw new BusinessException(404, "财务账簿不存在或已停用");
        }
        legalAccess.requireScope(actor.tenantId(), actor.userId(), ledger.getLegalEntityCode());
        return ledger;
    }

    private void requireOpenPeriods(List<FinPeriod> linked, LocalDate openingDate) {
        if (linked.stream().noneMatch(period -> !period.getStartDate().isAfter(openingDate) && "OPEN".equals(period.getStatus()))
                || linked.stream().anyMatch(period -> "CLOSING".equals(period.getStatus()))) {
            throw new BusinessException(409, "切换日所在账期须开放，切换范围内的关账操作须先结束");
        }
    }

    private OpeningCutoverDtos.View beginReplay(FinLedger ledger, OpeningCutoverDtos.BeginCmd command,
                                                 FinOpeningCutover existing, String key, String freezeRef) {
        if (!key.equals(existing.getCutoverKey()) || !command.openingDate().equals(existing.getOpeningDate())
                || !freezeRef.equals(existing.getFreezeRef())) {
            throw new BusinessException(409, "账簿已有其他切换窗口，请核对已登记的批次");
        }
        return view(ledger, existing);
    }

    private FinOpeningCutover find(FinLedger ledger, boolean lock) {
        return cutovers.selectOne(new LambdaQueryWrapper<FinOpeningCutover>()
                .eq(FinOpeningCutover::getTenantId, ledger.getTenantId()).eq(FinOpeningCutover::getLedgerId, ledger.getId())
                .last(lock, "FOR UPDATE"));
    }

    private FinOpeningCutover requireWindow(FinLedger ledger, String key, boolean lock) {
        FinOpeningCutover window = find(ledger, lock);
        if (window == null || !key.strip().equals(window.getCutoverKey())) {
            throw new BusinessException(404, "指定账簿切换窗口不存在");
        }
        return window;
    }

    private OpeningCutoverDtos.View activeReplay(FinLedger ledger, FinOpeningCutover window, String digest) {
        if (!digest.equals(window.getManifestSha256())) {
            throw new BusinessException(409, "账簿已经按另一份核准清单启用");
        }
        return view(ledger, window);
    }

    private OpeningCutoverDtos.Manifest canonical(OpeningCutoverDtos.Manifest request) {
        var keys = request.ledgerBatchKeys().stream().map(String::strip).sorted().distinct().toList();
        if (keys.size() != request.ledgerBatchKeys().size()) {
            throw new BusinessException(400, "总账期初批次键重复");
        }
        var inventory = request.inventory();
        var subledger = request.subledger();
        var assets = request.assets();
        return new OpeningCutoverDtos.Manifest(request.approvalRef().strip(), keys, request.totalDebit().setScale(2),
                new OpeningCutoverDtos.InventoryControl(reference(inventory.batchKey()), inventory.lineCount(),
                        inventory.quantity().setScale(6), inventory.value().setScale(2)),
                new OpeningCutoverDtos.SubledgerControl(reference(subledger.batchKey()), subledger.receivableCount(),
                        subledger.receivable().setScale(2), subledger.payableCount(), subledger.payable().setScale(2)),
                new OpeningCutoverDtos.AssetControl(reference(assets.batchKey()), assets.assetCount(),
                        assets.originalCost().setScale(2), assets.accumulated().setScale(2)),
                orders(request.procurement()), orders(request.sales()));
    }

    private OpeningCutoverDtos.OrderControl orders(OpeningCutoverDtos.OrderControl input) {
        return new OpeningCutoverDtos.OrderControl(input.orderCount(), input.openLineCount(), input.netAmount().setScale(4));
    }

    private String reference(String value) {
        return Objects.requireNonNullElse(value, "").strip();
    }

    private OpeningCutoverDtos.View view(FinLedger ledger, FinOpeningCutover window) {
        OpeningCutoverDtos.Review stored = null;
        if (window.getReviewJson() != null) {
            try {
                stored = json.readValue(window.getReviewJson(), OpeningCutoverDtos.Review.class);
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("无法读取起始切换验收记录", exception);
            }
        }
        return new OpeningCutoverDtos.View(window.getCutoverKey(), window.getStatus(), ledger.getLedgerCode(),
                ledger.getLegalEntityCode(), ledger.getBaseCurrency(), window.getOpeningDate(), window.getFreezeRef(),
                window.getCreateBy(), window.getCreateTime(), window.getActivatedBy(), window.getActivatedAt(), stored);
    }

    private String digest(OpeningCutoverDtos.Manifest manifest) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(manifest)));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法生成开账清单摘要", exception);
        }
    }

    private String encode(OpeningCutoverDtos.Review result) {
        try {
            return json.writeValueAsString(result);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法保存起始切换验收记录", exception);
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }
}
