package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.mapper.FinAccountMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 共用首期试点付款科目约束。 */
@Component
@RequiredArgsConstructor
class PaymentBankAccount {

    private final FinAccountMapper mapper;

    @Value("${omni.finance.bank-account-code:1002}")
    private String configuredCode;

    void require(Long tenantId, Long ledgerId, String accountCode) {
        if (!configuredCode.equals(accountCode) || mapper.selectCount(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, tenantId).eq(FinAccount::getLedgerId, ledgerId)
                .eq(FinAccount::getAccountCode, accountCode).eq(FinAccount::getStatus, 1)) != 1) {
            throw new BusinessException(409, "银行科目不属于当前账簿的有效试点账户");
        }
    }
}
