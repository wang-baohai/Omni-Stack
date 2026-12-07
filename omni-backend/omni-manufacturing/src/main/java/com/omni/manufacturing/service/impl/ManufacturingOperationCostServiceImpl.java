package com.omni.manufacturing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.manufacturing.client.FinancePostingClient;
import com.omni.manufacturing.entity.ManufacturingCostCollection;
import com.omni.manufacturing.entity.ManufacturingWoOperation;
import com.omni.manufacturing.entity.ManufacturingWorkCenterRate;
import com.omni.manufacturing.entity.ManufacturingWorkOrder;
import com.omni.manufacturing.mapper.ManufacturingCostCollectionMapper;
import com.omni.manufacturing.mapper.ManufacturingWoOperationMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkCenterRateMapper;
import com.omni.manufacturing.service.ManufacturingOperationCostService;
import feign.FeignException;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.function.Supplier;

/** 用一次工序确认保留实际工时和受批准费率，本地状态可按原键恢复。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManufacturingOperationCostServiceImpl implements ManufacturingOperationCostService {

    private static final String PENDING_COST = "PENDING_COST";
    private static final String PENDING_POSTING = "PENDING_POSTING";
    private static final String POSTING_FAILED = "POSTING_FAILED";
    private static final String COLLECTED = "COLLECTED";
    private static final String METRIC = "omni.manufacturing.operation.cost";
    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final ManufacturingCostCollectionMapper costMapper;
    private final ManufacturingWoOperationMapper operationMapper;
    private final ManufacturingWorkCenterRateMapper rateMapper;
    private final FinancePostingClient financeClient;
    private final PlatformTransactionManager transactionManager;

    @Value("${omni.manufacturing.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode;

    @Value("${omni.manufacturing.currency-code:CNY}")
    private String currencyCode;

    /** {@inheritDoc} */
    @Override
    public void record(ManufacturingWorkOrder order, ManufacturingWoOperation operation, LocalDate businessDate) {
        ManufacturingCostCollection cost = new ManufacturingCostCollection();
        cost.setTenantId(order.getTenantId());
        cost.setWorkOrderId(order.getId());
        cost.setSourceActionId("OP:" + operation.getConfirmedActionId());
        cost.setSourceType("OPERATION");
        cost.setOperationId(operation.getId());
        cost.setOperationMinutes(operation.getConfirmedMinutes());
        cost.setBusinessDate(businessDate);
        cost.setPeriod(YearMonth.from(businessDate).toString());
        cost.setMemo("工序 " + operation.getOperationName() + " 工时成本");
        cost.setVersion(0);
        cost.setDeleted(0);
        cost.setCreateBy("manufacturing");
        cost.setUpdateBy("manufacturing");
        freezeRate(cost, operation.getWorkCenterId());
        try {
            costMapper.insert(cost);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "工序确认动作已被使用");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                if (PENDING_COST.equals(cost.getStatus())) {
                    count("pending_cost");
                } else if (PENDING_POSTING.equals(cost.getStatus())) {
                    try {
                        post(order, cost);
                    } catch (DataAccessException | BusinessException exception) {
                        log.warn("工序成本待恢复，工单={}, 来源={}, 原因={}",
                                order.getWorkOrderNo(), cost.getSourceActionId(), exception.getMessage());
                    }
                }
            }
        });
    }

    /** {@inheritDoc} */
    @Override
    public ManufacturingCostCollection retry(ManufacturingWorkOrder order, Long collectionId) {
        ManufacturingCostCollection cost = inNewTransaction(() -> {
            ManufacturingCostCollection current = lock(order, collectionId);
            if (PENDING_COST.equals(current.getStatus())) {
                ManufacturingWoOperation operation = operationMapper.selectOne(new LambdaQueryWrapper<ManufacturingWoOperation>()
                        .eq(ManufacturingWoOperation::getTenantId, order.getTenantId())
                        .eq(ManufacturingWoOperation::getWorkOrderId, order.getId())
                        .eq(ManufacturingWoOperation::getId, current.getOperationId()));
                if (operation == null) {
                    throw new BusinessException(409, "原确认工序已不可核对");
                }
                freezeRate(current, operation.getWorkCenterId());
                if (!PENDING_COST.equals(current.getStatus())) {
                    save(current);
                }
            }
            return current;
        });
        return PENDING_POSTING.equals(cost.getStatus()) || POSTING_FAILED.equals(cost.getStatus()) ? post(order, cost) : cost;
    }

    private void freezeRate(ManufacturingCostCollection cost, Long workCenterId) {
        cost.setAmount(ZERO);
        if (cost.getOperationMinutes().signum() == 0) {
            cost.setStatus(COLLECTED);
            return;
        }
        ManufacturingWorkCenterRate rate = rateMapper.selectOne(new LambdaQueryWrapper<ManufacturingWorkCenterRate>()
                .eq(ManufacturingWorkCenterRate::getTenantId, cost.getTenantId())
                .eq(ManufacturingWorkCenterRate::getWorkCenterId, workCenterId)
                .eq(ManufacturingWorkCenterRate::getStatus, "ACTIVE")
                .isNotNull(ManufacturingWorkCenterRate::getApprovalRef)
                .le(ManufacturingWorkCenterRate::getEffectiveFrom, cost.getBusinessDate())
                .orderByDesc(ManufacturingWorkCenterRate::getEffectiveFrom)
                .last("LIMIT 1"));
        if (rate == null || rate.getApprovalRef().isBlank()) {
            cost.setStatus(PENDING_COST);
            return;
        }
        BigDecimal amount = cost.getOperationMinutes().multiply(rate.getRatePerHour())
                .divide(MINUTES_PER_HOUR, 2, RoundingMode.HALF_UP);
        if (amount.precision() > 19) {
            throw new BusinessException(400, "工序成本超出金额范围");
        }
        cost.setRateId(rate.getId());
        cost.setRatePerHour(rate.getRatePerHour());
        cost.setRateApprovalRef(rate.getApprovalRef());
        cost.setAmount(amount);
        cost.setStatus(amount.signum() == 0 ? COLLECTED : PENDING_POSTING);
    }

    private ManufacturingCostCollection post(ManufacturingWorkOrder order, ManufacturingCostCollection cost) {
        var body = new FinancePostingClient.OperationCostBody(ledgerCode, order.getLegalEntityCode(), currencyCode,
                "OPERATION:" + cost.getOperationId(), order.getWorkOrderNo(), cost.getOperationId(), cost.getRateId(),
                cost.getBusinessDate().toString(), cost.getOperationMinutes().toPlainString(), cost.getRatePerHour().toPlainString(),
                cost.getAmount().toPlainString(), cost.getRateApprovalRef());
        FinancePostingClient.VoucherResult voucher = null;
        String failure = null;
        try {
            var response = financeClient.postOperationCost(order.getTenantId(), order.getTenantId(), body);
            if (response != null && response.getCode() == 200 && response.getData() != null
                    && "POSTED".equals(response.getData().getStatus()) && response.getData().getId() != null
                    && response.getData().getRuleVersion() != null) {
                voucher = response.getData();
            } else {
                failure = response == null ? "财务未返回工序凭证" : response.getMessage();
            }
        } catch (FeignException exception) {
            failure = "财务工序过账调用失败 HTTP " + exception.status();
        } catch (BusinessException exception) {
            failure = exception.getMessage();
        }
        FinancePostingClient.VoucherResult result = voucher;
        String reason = failure == null ? "工序过账未确认" : failure.substring(0, Math.min(failure.length(), 480));
        return inNewTransaction(() -> {
            ManufacturingCostCollection latest = lock(order, cost.getId());
            if (COLLECTED.equals(latest.getStatus())) {
                return latest;
            }
            boolean newFailure = result == null && !POSTING_FAILED.equals(latest.getStatus());
            latest.setStatus(result == null ? POSTING_FAILED : COLLECTED);
            latest.setPostingFailure(result == null ? reason : null);
            if (result != null) {
                latest.setVoucherId(result.getId());
                latest.setPostingRuleVersion(result.getRuleVersion());
            }
            save(latest);
            if (newFailure || result != null) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        count(result == null ? "posting_failed" : "posted");
                        if (result == null) {
                            log.warn("工序过账待处理，工单={}, 来源={}, 原因={}", order.getWorkOrderNo(),
                                    cost.getSourceActionId(), reason);
                        }
                    }
                });
            }
            return latest;
        });
    }

    private ManufacturingCostCollection lock(ManufacturingWorkOrder order, Long id) {
        ManufacturingCostCollection cost = costMapper.selectOne(new LambdaQueryWrapper<ManufacturingCostCollection>()
                .eq(ManufacturingCostCollection::getTenantId, order.getTenantId())
                .eq(ManufacturingCostCollection::getWorkOrderId, order.getId())
                .eq(ManufacturingCostCollection::getId, id)
                .isNotNull(ManufacturingCostCollection::getOperationId)
                .last("FOR UPDATE"));
        if (cost == null) {
            throw new BusinessException(404, "工单工序成本不存在");
        }
        return cost;
    }

    private void save(ManufacturingCostCollection cost) {
        if (costMapper.updateById(cost) != 1) {
            throw new BusinessException(409, "工序成本已变更，请按原动作重试");
        }
    }

    private <T> T inNewTransaction(Supplier<T> operation) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> operation.get());
    }

    private void count(String result) {
        Metrics.counter(METRIC, "result", result).increment();
    }
}
