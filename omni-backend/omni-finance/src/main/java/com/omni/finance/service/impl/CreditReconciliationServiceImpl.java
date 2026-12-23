package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.client.MasterPartnerInternalClient;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinCreditInvoiceAlloc;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.entity.FinCreditReconciliationLog;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinCreditInvoiceAllocMapper;
import com.omni.finance.mapper.FinCreditPoolMapper;
import com.omni.finance.mapper.FinCreditReconciliationLogMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.metrics.CreditMetrics;
import com.omni.finance.security.FinanceSystemScope;
import com.omni.finance.service.CreditReconciliationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 信控定时对账巡检服务实现。
 * <p>支持单法人池（ENTITY_SINGLE）、多法人共享池（ENTITY_SHARED）与集团共享池（GROUP_SHARED），
 * 按 Option A 预收口径核对在途冻结净额与授信占用余额，按单池独立事务落盘并避免远程 RPC 占用数据库连接。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreditReconciliationServiceImpl implements CreditReconciliationService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinCreditPoolMapper poolMapper;
    private final FinCreditInvoiceAllocMapper allocMapper;
    private final FinArBalanceMapper balanceMapper;
    private final FinLedgerMapper ledgerMapper;
    private final FinCreditReconciliationLogMapper reconciliationLogMapper;
    private final SalesInternalClient salesInternalClient;
    private final MasterPartnerInternalClient masterPartnerInternalClient;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;
    private final CreditMetrics creditMetrics;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    public List<FinCreditReconciliationLog> reconcileAll() {
        String runId = "RCR-" + UUID.randomUUID().toString().substring(0, 8);
        List<FinCreditPool> pools = poolMapper.selectAllActivePoolsAcrossTenants();
        return executeBatch(runId, pools, "xxl-job");
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:reconcile")
    public List<CreditDtos.ReconciliationLogView> reconcileCurrentTenant() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String runId = "RCR-" + UUID.randomUUID().toString().substring(0, 8);
        List<FinCreditPool> pools = poolMapper.selectList(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId)
                .eq(FinCreditPool::getStatus, 1)
                .orderByAsc(FinCreditPool::getId));
        return executeBatch(runId, pools, "manual-reconcile").stream()
                .map(this::toView)
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:list")
    public List<CreditDtos.ReconciliationLogView> listLogs(Long poolId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return reconciliationLogMapper.selectList(new LambdaQueryWrapper<FinCreditReconciliationLog>()
                        .eq(FinCreditReconciliationLog::getTenantId, tenantId)
                        .eq(poolId != null, FinCreditReconciliationLog::getPoolId, poolId)
                        .orderByDesc(FinCreditReconciliationLog::getId)
                        .last("LIMIT 100"))
                .stream()
                .map(this::toView)
                .toList();
    }

    private List<FinCreditReconciliationLog> executeBatch(String runId, List<FinCreditPool> pools, String actor) {
        List<FinCreditReconciliationLog> logs = new ArrayList<>();
        for (FinCreditPool pool : pools) {
            logs.add(reconcilePoolIsolated(runId, pool, actor));
        }
        if (creditMetrics != null) {
            long diffCount = logs.stream()
                    .filter(item -> "CRITICAL".equals(item.getAlertLevel()))
                    .count();
            creditMetrics.recordReconcileDiffs(diffCount);
        }
        return logs;
    }

    private FinCreditReconciliationLog reconcilePoolIsolated(String runId, FinCreditPool pool, String actor) {
        Long tenantId = pool.getTenantId();
        // 1. 解析对账范围（账簿集合 + 伙伴集合），远程 RPC 放在事务外执行
        ReconcileTargets targets = resolveTargets(tenantId, pool, actor);
        BigDecimal salesUnbilled = ZERO;
        boolean dataUnavailable = targets.unavailable();
        String note = targets.note();
        if (!dataUnavailable && !targets.legalEntityCodes().isEmpty() && !targets.partnerIds().isEmpty()) {
            try {
                for (String leCode : targets.legalEntityCodes()) {
                    for (Long partnerId : targets.partnerIds()) {
                        R<SalesInternalClient.OpenUnbilledSummary> response = salesInternalClient.openUnbilledSummary(
                                tenantId, tenantId, leCode, partnerId, pool.getCurrencyCode());
                        if (response == null || response.getCode() != 200 || response.getData() == null) {
                            throw new IllegalStateException("销售未开票净额接口返回异常");
                        }
                        if (response.getData().getTotalAmount() != null) {
                            salesUnbilled = salesUnbilled.add(new BigDecimal(response.getData().getTotalAmount()));
                        }
                    }
                }
            } catch (RuntimeException exception) {
                dataUnavailable = true;
                note = "对账数据源不可用: " + exception.getClass().getSimpleName();
                log.warn("信控对账数据源不可用: tenantId={}, poolId={}, message={}",
                        tenantId, pool.getId(), exception.getMessage());
            }
        }
        final BigDecimal resolvedSalesUnbilled = salesUnbilled;
        final boolean finalDataUnavailable = dataUnavailable;
        final String finalNote = note;
        // 2. 在单池独立事务中核对本地账本并落盘日志与 Outbox 告警
        return FinanceSystemScope.runAsSystem(tenantId, actor,
                () -> inNewTransaction(() -> computeAndPersist(
                        runId, pool, targets, resolvedSalesUnbilled, finalDataUnavailable, finalNote)));
    }

    private ReconcileTargets resolveTargets(Long tenantId, FinCreditPool pool, String actor) {
        String scope = pool.getPoolScope() == null ? "ENTITY_SINGLE" : pool.getPoolScope();
        List<FinLedger> ledgers = FinanceSystemScope.runAsSystem(tenantId, actor, () -> {
            LambdaQueryWrapper<FinLedger> wrapper = new LambdaQueryWrapper<FinLedger>()
                    .eq(FinLedger::getTenantId, tenantId)
                    .eq(FinLedger::getStatus, 1)
                    .orderByAsc(FinLedger::getId);
            if ("ENTITY_SINGLE".equals(scope) && !"*".equals(pool.getLegalEntityCode())) {
                wrapper.eq(FinLedger::getLegalEntityCode, pool.getLegalEntityCode());
            }
            return ledgerMapper.selectList(wrapper);
        });
        Set<String> legalEntityCodes = new LinkedHashSet<>();
        List<Long> ledgerIds = new ArrayList<>();
        for (FinLedger ledger : ledgers) {
            if (ledger.getId() != null) {
                ledgerIds.add(ledger.getId());
            }
            if (ledger.getLegalEntityCode() != null && !ledger.getLegalEntityCode().isBlank()) {
                legalEntityCodes.add(ledger.getLegalEntityCode());
            }
        }
        if ("ENTITY_SINGLE".equals(scope) && legalEntityCodes.isEmpty()
                && pool.getLegalEntityCode() != null && !"*".equals(pool.getLegalEntityCode())) {
            legalEntityCodes.add(pool.getLegalEntityCode());
        }
        if ("GROUP_SHARED".equals(scope)) {
            if (pool.getPartnerGroupId() == null || pool.getPartnerGroupId() <= 0) {
                return new ReconcileTargets(ledgerIds, legalEntityCodes, List.of(), true, "集团共享池缺少有效群组 ID");
            }
            if (masterPartnerInternalClient == null) {
                return new ReconcileTargets(ledgerIds, legalEntityCodes, List.of(), true, "主数据群组成员客户端未配置");
            }
            try {
                R<List<Long>> response = masterPartnerInternalClient.groupMemberIds(
                        tenantId, tenantId, pool.getPartnerGroupId());
                if (response == null || response.getCode() != 200 || response.getData() == null) {
                    return new ReconcileTargets(ledgerIds, legalEntityCodes, List.of(), true, "查询集团群组成员返回异常");
                }
                return new ReconcileTargets(ledgerIds, legalEntityCodes, response.getData(), false, null);
            } catch (RuntimeException exception) {
                log.warn("信控对账查询集团群组成员失败: tenantId={}, poolId={}, groupId={}, message={}",
                        tenantId, pool.getId(), pool.getPartnerGroupId(), exception.getMessage());
                return new ReconcileTargets(ledgerIds, legalEntityCodes, List.of(), true,
                        "群组成员数据源不可用: " + exception.getClass().getSimpleName());
            }
        }
        List<Long> partners = pool.getPartnerId() != null && pool.getPartnerId() > 0
                ? List.of(pool.getPartnerId()) : List.of();
        return new ReconcileTargets(ledgerIds, legalEntityCodes, partners, false, null);
    }

    private FinCreditReconciliationLog computeAndPersist(String runId, FinCreditPool pool,
                                                         ReconcileTargets targets,
                                                         BigDecimal salesUnbilled,
                                                         boolean dataUnavailable, String note) {
        Long tenantId = pool.getTenantId();
        BigDecimal actualFrozen = nz(pool.getFrozenAmount());
        BigDecimal actualOccupied = nz(pool.getOccupiedAmount());
        BigDecimal expectedFrozen = actualFrozen;
        BigDecimal expectedOccupied = actualOccupied;
        BigDecimal allocOrderInvoiced = ZERO;
        BigDecimal allocCreditRemaining = ZERO;
        BigDecimal allocPrepaidRemaining = ZERO;
        BigDecimal openReceivable = ZERO;

        if (!dataUnavailable) {
            List<FinCreditInvoiceAlloc> allocs = allocMapper.selectList(
                    new LambdaQueryWrapper<FinCreditInvoiceAlloc>()
                            .eq(FinCreditInvoiceAlloc::getTenantId, tenantId)
                            .eq(FinCreditInvoiceAlloc::getPoolId, pool.getId()));
            for (FinCreditInvoiceAlloc alloc : allocs) {
                BigDecimal creditOcc = nz(alloc.getCreditOccupied());
                BigDecimal prepaidOcc = nz(alloc.getPrepaidOccupied());
                if (alloc.getOrderId() == null || alloc.getOrderId() > 0) {
                    allocOrderInvoiced = allocOrderInvoiced.add(creditOcc).add(prepaidOcc);
                }
                BigDecimal creditRem = creditOcc
                        .subtract(nz(alloc.getReversedCredit()))
                        .subtract(nz(alloc.getReleasedCredit()))
                        .max(ZERO);
                BigDecimal prepaidRem = prepaidOcc
                        .subtract(nz(alloc.getReversedPrepaid()))
                        .subtract(nz(alloc.getReleasedPrepaid()))
                        .max(ZERO);
                allocCreditRemaining = allocCreditRemaining.add(creditRem);
                allocPrepaidRemaining = allocPrepaidRemaining.add(prepaidRem);
            }
            expectedFrozen = salesUnbilled.subtract(allocOrderInvoiced).max(ZERO);
            if (!targets.ledgerIds().isEmpty() && !targets.partnerIds().isEmpty()) {
                List<FinArBalance> openBalances = balanceMapper.selectList(new LambdaQueryWrapper<FinArBalance>()
                        .eq(FinArBalance::getTenantId, tenantId)
                        .in(FinArBalance::getLedgerId, targets.ledgerIds())
                        .in(FinArBalance::getPartnerId, targets.partnerIds())
                        .eq(FinArBalance::getCurrencyCode, pool.getCurrencyCode())
                        .eq(FinArBalance::getStatus, "OPEN"));
                for (FinArBalance balance : openBalances) {
                    openReceivable = openReceivable.add(nz(balance.getOutstandingAmount()));
                }
            }
            // Option A 会计口径：未清应收余额 = 授信占用剩余 + 预收缓冲占用剩余
            expectedOccupied = openReceivable.subtract(allocPrepaidRemaining).max(ZERO);
        }

        BigDecimal frozenDiff = expectedFrozen.subtract(actualFrozen);
        BigDecimal occupiedDiff = expectedOccupied.subtract(actualOccupied);
        boolean allocMismatch = !dataUnavailable && allocCreditRemaining.compareTo(expectedOccupied) != 0;
        boolean diff = frozenDiff.signum() != 0 || occupiedDiff.signum() != 0 || allocMismatch;
        String alertLevel = (dataUnavailable || diff) ? "CRITICAL" : "OK";
        String finalNote = note;
        if (finalNote == null && allocMismatch) {
            finalNote = "AR 未清净授信与分摊子账剩余授信不一致: arExpected="
                    + expectedOccupied.toPlainString() + ", allocCreditRemaining=" + allocCreditRemaining.toPlainString();
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("poolCode", pool.getPoolCode());
        detail.put("poolScope", pool.getPoolScope());
        detail.put("salesUnbilled", salesUnbilled.toPlainString());
        detail.put("allocOrderInvoiced", allocOrderInvoiced.toPlainString());
        detail.put("openReceivable", openReceivable.toPlainString());
        detail.put("allocCreditRemaining", allocCreditRemaining.toPlainString());
        detail.put("allocPrepaidRemaining", allocPrepaidRemaining.toPlainString());
        detail.put("expectedFrozen", expectedFrozen.toPlainString());
        detail.put("actualFrozen", actualFrozen.toPlainString());
        detail.put("frozenDiff", frozenDiff.toPlainString());
        detail.put("expectedOccupied", expectedOccupied.toPlainString());
        detail.put("actualOccupied", actualOccupied.toPlainString());
        detail.put("occupiedDiff", occupiedDiff.toPlainString());
        detail.put("note", finalNote);

        FinCreditReconciliationLog logEntity = new FinCreditReconciliationLog();
        logEntity.setTenantId(tenantId);
        logEntity.setRunId(runId);
        logEntity.setPoolId(pool.getId());
        logEntity.setExpectedFrozen(expectedFrozen);
        logEntity.setActualFrozen(actualFrozen);
        logEntity.setFrozenDiff(frozenDiff);
        logEntity.setExpectedOccupied(expectedOccupied);
        logEntity.setActualOccupied(actualOccupied);
        logEntity.setOccupiedDiff(occupiedDiff);
        logEntity.setAlertLevel(alertLevel);
        logEntity.setDetailJson(json(detail));
        logEntity.setCheckedTime(LocalDateTime.now());
        reconciliationLogMapper.insert(logEntity);
        if ("CRITICAL".equals(alertLevel)) {
            emitAlert(tenantId, runId, pool, frozenDiff, occupiedDiff, detail);
        }
        return logEntity;
    }

    private CreditDtos.ReconciliationLogView toView(FinCreditReconciliationLog entity) {
        return CreditDtos.ReconciliationLogView.builder()
                .id(entity.getId())
                .runId(entity.getRunId())
                .poolId(entity.getPoolId())
                .expectedFrozen(plain(entity.getExpectedFrozen()))
                .actualFrozen(plain(entity.getActualFrozen()))
                .frozenDiff(plain(entity.getFrozenDiff()))
                .expectedOccupied(plain(entity.getExpectedOccupied()))
                .actualOccupied(plain(entity.getActualOccupied()))
                .occupiedDiff(plain(entity.getOccupiedDiff()))
                .alertLevel(entity.getAlertLevel())
                .detailJson(entity.getDetailJson())
                .checkedTime(entity.getCheckedTime())
                .build();
    }

    private void emitAlert(Long tenantId, String runId, FinCreditPool pool,
                           BigDecimal frozenDiff, BigDecimal occupiedDiff, Map<String, Object> detail) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("eventType", "finance.credit.reconcile.alert.v1");
        event.put("tenantId", tenantId);
        event.put("runId", runId);
        event.put("poolId", pool.getId());
        event.put("poolCode", pool.getPoolCode());
        event.put("alertLevel", "CRITICAL");
        event.put("frozenDiff", frozenDiff.toPlainString());
        event.put("occupiedDiff", occupiedDiff.toPlainString());
        event.put("detail", detail);
        event.put("occurredAt", LocalDateTime.now().format(DATE_TIME));
        try {
            reliableMessageRelay.send("finance-domain-out-0", event, tenantId);
        } catch (RuntimeException exception) {
            log.warn("信控对账告警 Outbox 写入失败: tenantId={}, poolId={}, message={}",
                    tenantId, pool.getId(), exception.getMessage());
        }
    }

    private <T> T inNewTransaction(Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> action.get());
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("对账详情序列化失败", exception);
        }
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private String plain(BigDecimal value) {
        return value == null ? "0.00" : value.toPlainString();
    }

    /** 资金池对账目标账簿与客商集合。 */
    private record ReconcileTargets(List<Long> ledgerIds, Set<String> legalEntityCodes,
                                    List<Long> partnerIds, boolean unavailable, String note) {
    }
}
