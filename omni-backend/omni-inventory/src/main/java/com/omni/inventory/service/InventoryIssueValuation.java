package com.omni.inventory.service;

import com.omni.common.core.result.BusinessException;
import com.omni.inventory.entity.InvStockBalance;
import com.omni.inventory.mapper.InvIssueValuationExceptionMapper;
import io.micrometer.core.instrument.Metrics;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 按移动加权成本核对归零出库的结存尾差。
 */
@Component
public class InventoryIssueValuation {

    private static final BigDecimal ROUNDING_LIMIT = new BigDecimal("0.01");
    private static final String ROUNDING_METRIC = "omni.inventory.issue.rounding";

    private final InvIssueValuationExceptionMapper exceptionMapper;
    private final TransactionTemplate rejectionTransaction;

    /**
     * 估值拒绝的事实单独提交，使出库回滚后仍可复核。
     *
     * @param exceptionMapper 估值拒绝证据数据访问
     * @param transactionManager 库存库事务管理器
     */
    public InventoryIssueValuation(
            InvIssueValuationExceptionMapper exceptionMapper, PlatformTransactionManager transactionManager) {
        this.exceptionMapper = exceptionMapper;
        this.rejectionTransaction = new TransactionTemplate(transactionManager);
        this.rejectionTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 需要清空可用量时，核对账面结存和理论发出成本。
     *
     * @param balance 同一 SKU 和仓库的加锁余额
     * @param quantity 出库数量
     * @param domain 来源域
     * @param actionId 来源动作键
     * @return 实际用于出库的金额
     */
    public BigDecimal cost(InvStockBalance balance, BigDecimal quantity, String domain, String actionId) {
        BigDecimal expected = quantity.multiply(balance.getAvgCost()).setScale(2, RoundingMode.HALF_UP);
        if (quantity.compareTo(balance.getAvailableQty()) != 0) {
            return expected;
        }
        BigDecimal booked = balance.getValue();
        BigDecimal difference = booked.subtract(expected).abs();
        if (booked.signum() < 0 || expected.signum() < 0 || difference.compareTo(ROUNDING_LIMIT) > 0) {
            rejectionTransaction.executeWithoutResult(status ->
                    exceptionMapper.retainRejection(balance, domain, actionId, expected));
            Metrics.counter(ROUNDING_METRIC, "result", "rejected").increment();
            throw new BusinessException(409, "归零出库的账面价值与理论成本不符，请复核估值异常");
        }
        if (difference.signum() > 0) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    Metrics.counter(ROUNDING_METRIC, "result", "absorbed").increment();
                }
            });
        }
        return booked;
    }
}
