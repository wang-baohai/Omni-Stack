package com.omni.finance.service;

import com.omni.common.core.workflow.ApprovedPayrollNet;
import com.omni.finance.dto.LedgerDtos;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 工资批次过账服务（C-19）。
 *
 * @author Omni-Stack Team
 */
public interface PayrollHandoffService {

    /**
     * 幂等受理工资批次并过账 P-18。
     *
     * @param tenantId 租户
     * @param legalEntityCode 法人
     * @param batchKey 批次键
     * @param handoffActionId 原交接动作
     * @param period 期间
     * @param currencyCode 币种
     * @param totalAmount 汇总金额
     * @return 凭证 ID
     */
    Long post(Long tenantId, String legalEntityCode, String batchKey, String handoffActionId, String period,
              String currencyCode, BigDecimal totalAmount);

    /** 按原批次受理已批准的汇总，并冻结实际可付净额的依据。 */
    Long post(Long tenantId, String legalEntityCode, String batchKey, String handoffActionId, String period,
              String currencyCode, BigDecimal totalAmount, ApprovedPayrollNet approvedNet);

    /**
     * 从原受理快照重放工资过账异常。其他来源交给其原有重放路径。
     *
     * @param tenantId 可信租户
     * @param exceptionId 过账异常 ID
     * @return 工资过账结果或空值表示其他来源
     */
    Optional<LedgerDtos.VoucherView> retryIfPayroll(Long tenantId, Long exceptionId);
}
