package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.mapper.FinLedgerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 外部税务入口共享单账簿权限及短事务锁。 */
@Component
@RequiredArgsConstructor
class TaxLedgerScope {
    private final FinLedgerMapper ledgers;
    private final MasterFinancialAccessClient master;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    FinLedger authorizedLedger() {
        var actor = ServiceIdentityContext.require();
        FinLedger ledger = ledgers.selectOne(scope(actor.tenantId()).eq(FinLedger::getLedgerCode, ledgerCode));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        master.requireScope(actor.tenantId(), actor.userId(), ledger.getLegalEntityCode());
        return ledger;
    }

    FinLedger lock(FinLedger authorized) {
        FinLedger locked = ledgers.selectOne(scope(authorized.getTenantId())
                .eq(FinLedger::getId, authorized.getId())
                .eq(FinLedger::getLegalEntityCode, authorized.getLegalEntityCode())
                .eq(FinLedger::getBaseCurrency, authorized.getBaseCurrency())
                .last("FOR UPDATE"));
        if (locked == null) {
            throw new BusinessException(409, "试点账簿已变更，请重新核对");
        }
        return locked;
    }

    private LambdaQueryWrapper<FinLedger> scope(Long tenant) {
        return new LambdaQueryWrapper<FinLedger>().eq(FinLedger::getTenantId, tenant).eq(FinLedger::getStatus, 1);
    }
}
