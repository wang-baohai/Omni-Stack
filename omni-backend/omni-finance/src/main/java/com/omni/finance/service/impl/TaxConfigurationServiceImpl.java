package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.TaxConfigurationDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinTaxConfiguration;
import com.omni.finance.mapper.FinTaxConfigurationMapper;
import com.omni.finance.service.TaxConfigurationService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.List;

/** 核对批准依据、发布版本并在本地事务记录投递。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaxConfigurationServiceImpl implements TaxConfigurationService {
    private final FinTaxConfigurationMapper versions;
    private final TaxLedgerScope ledgerScope;
    private final ReliableMessageRelay relay;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public TaxConfigurationDtos.View publish(TaxConfigurationDtos.Publish request) {
        FinLedger ledger = ledgerScope.lock(ledgerScope.authorizedLedger());
        if (!ledger.getLegalEntityCode().equals(request.legalEntityCode())
                || !ledger.getBaseCurrency().equals(request.currencyCode())) {
            throw reject("配置法人或币种与试点账簿不符");
        }
        if (request.effectiveThrough().isBefore(request.effectiveFrom())) {
            throw new BusinessException(400, "配置截止日早于开始日");
        }
        FinTaxConfiguration candidate = configuration(ledger.getTenantId(), request);
        FinTaxConfiguration current = versions.selectOne(scope(ledger)
                .eq(FinTaxConfiguration::getDirection, candidate.getDirection())
                .eq(FinTaxConfiguration::getProviderCode, candidate.getProviderCode())
                .eq(FinTaxConfiguration::getExternalConfigCode, candidate.getExternalConfigCode())
                .eq(FinTaxConfiguration::getExternalVersion, candidate.getExternalVersion()));
        if (current != null) {
            candidate.setId(current.getId());
            if (!view(current).equals(view(candidate))) {
                throw reject("相同外部配置版本与原批准内容不一致");
            }
            metric("reused");
            return view(current);
        }
        if (versions.exists(scope(ledger).ne(FinTaxConfiguration::getProviderCode, candidate.getProviderCode()))) {
            throw reject("试点账簿已有另一外部税务平台");
        }
        if (versions.exists(scope(ledger)
                .eq(FinTaxConfiguration::getDirection, candidate.getDirection())
                .eq(FinTaxConfiguration::getCurrencyCode, candidate.getCurrencyCode())
                .eq(FinTaxConfiguration::getInvoiceType, candidate.getInvoiceType())
                .eq(FinTaxConfiguration::getTaxCode, candidate.getTaxCode())
                .le(FinTaxConfiguration::getEffectiveFrom, candidate.getEffectiveThrough())
                .ge(FinTaxConfiguration::getEffectiveThrough, candidate.getEffectiveFrom()))) {
            throw reject("同一票种和税码的已批准生效窗口重叠");
        }
        versions.insert(candidate);
        TaxConfigurationDtos.View result = view(candidate);
        relay.send("finance-tax-configuration-out-0", new TaxConfigurationContracts.Published(
                TaxConfigurationContracts.EVENT_TYPE, TaxConfigurationContracts.PRODUCER, ledger.getTenantId(),
                result.configuration()), ledger.getTenantId(), "TAX-CONFIG:" + candidate.getId());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                metric("published");
                log.info("税务配置版本已发布: configId={}, direction={}", candidate.getId(), candidate.getDirection());
            }
        });
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public List<TaxConfigurationDtos.View> versions() {
        return versions.selectList(scope(ledgerScope.authorizedLedger()).orderByDesc(FinTaxConfiguration::getEffectiveFrom,
                FinTaxConfiguration::getId)).stream().map(this::view).toList();
    }

    private LambdaQueryWrapper<FinTaxConfiguration> scope(FinLedger ledger) {
        return new LambdaQueryWrapper<FinTaxConfiguration>()
                .eq(FinTaxConfiguration::getTenantId, ledger.getTenantId())
                .eq(FinTaxConfiguration::getLegalEntityCode, ledger.getLegalEntityCode());
    }

    private FinTaxConfiguration configuration(Long tenant, TaxConfigurationDtos.Publish request) {
        var row = new FinTaxConfiguration();
        row.setTenantId(tenant);
        row.setLegalEntityCode(request.legalEntityCode());
        row.setCurrencyCode(request.currencyCode());
        row.setDirection(request.direction());
        row.setProviderCode(request.providerCode().trim());
        row.setExternalConfigCode(request.externalConfigCode().trim());
        row.setExternalVersion(request.externalVersion().trim());
        row.setInvoiceType(request.invoiceType().trim());
        row.setTaxCode(request.taxCode().trim());
        row.setRate(new BigDecimal(request.rate()).setScale(6));
        row.setEffectiveFrom(request.effectiveFrom());
        row.setEffectiveThrough(request.effectiveThrough());
        row.setApprovalRef(request.approvalRef().trim());
        row.setCreateBy(ServiceIdentityContext.require().username());
        return row;
    }

    private TaxConfigurationDtos.View view(FinTaxConfiguration row) {
        return new TaxConfigurationDtos.View(new TaxConfigurationContracts.Version(row.getId(), row.getProviderCode(),
                row.getExternalConfigCode(), row.getExternalVersion(), row.getLegalEntityCode(), row.getCurrencyCode(),
                row.getDirection(), row.getInvoiceType(), row.getTaxCode(), row.getRate().toPlainString(),
                row.getEffectiveFrom(), row.getEffectiveThrough()), row.getApprovalRef());
    }

    private BusinessException reject(String message) {
        metric("rejected");
        return new BusinessException(409, message);
    }

    private void metric(String result) {
        Metrics.counter("omni.finance.tax.configuration", "result", result).increment();
    }
}
