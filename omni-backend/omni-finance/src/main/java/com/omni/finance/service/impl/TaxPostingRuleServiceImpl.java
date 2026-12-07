package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.TaxPostingRuleDtos;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinRuleVersion;
import com.omni.finance.entity.FinTaxConfiguration;
import com.omni.finance.entity.FinTaxPostingRule;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinRuleVersionMapper;
import com.omni.finance.mapper.FinTaxConfigurationMapper;
import com.omni.finance.mapper.FinTaxPostingRuleMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.TaxPostingRuleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** 管理外部票据会计规则和账簿内可用的应交税费明细。 */
@Service
@RequiredArgsConstructor
public class TaxPostingRuleServiceImpl implements TaxPostingRuleService {
    private static final Set<String> CONTROL_ACCOUNTS = Set.of(
            "1002", "1122", "1405", "2202", "2202.01", "2211", "2221", "6001", "6401");

    private final TaxLedgerScope ledgerScope;
    private final FinRuleVersionMapper versions;
    private final FinTaxPostingRuleMapper mappings;
    private final FinTaxConfigurationMapper configurations;
    private final FinAccountMapper accounts;

    /** {@inheritDoc} */
    @Override
    public List<TaxPostingRuleDtos.View> list() {
        FinLedger ledger = ledgerScope.authorizedLedger();
        return versions.selectList(versionsIn(ledger).orderByDesc(FinRuleVersion::getVersionNo).last("LIMIT 30"))
                .stream().map(version -> view(version, requireMapping(ledger, version))).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public TaxPostingRuleDtos.View publish(TaxPostingRuleDtos.Publish command) {
        FinLedger ledger = ledgerScope.lock(ledgerScope.authorizedLedger());
        String input = optional(command.inputAccountCode());
        String output = optional(command.outputAccountCode());
        String provider = command.providerCode().strip();
        String approval = command.approvalRef().strip();
        FinRuleVersion previous = versions.selectOne(versionsIn(ledger)
                .eq(FinRuleVersion::getVersionNo, command.versionNo()));
        if (previous != null) {
            FinTaxPostingRule mapping = requireMapping(ledger, previous);
            if (!previous.getEffectiveFrom().equals(command.effectiveFrom())
                    || !provider.equals(mapping.getProviderCode()) || !approval.equals(mapping.getApprovalRef())
                    || !Objects.equals(input, mapping.getInputAccountCode())
                    || !Objects.equals(output, mapping.getOutputAccountCode())) {
                throw new BusinessException(409, "已发布的票据会计规则版本不可改写");
            }
            return view(previous, mapping);
        }
        FinRuleVersion newest = versions.selectOne(versionsIn(ledger).orderByDesc(FinRuleVersion::getVersionNo).last("LIMIT 1"));
        if (command.versionNo() != (newest == null ? 1 : newest.getVersionNo() + 1)
                || newest != null && !command.effectiveFrom().isAfter(newest.getEffectiveFrom())) {
            throw new BusinessException(409, "会计规则须使用下一版本以及晚于旧规则的生效日");
        }
        if (input == null && output == null || input != null && input.equalsIgnoreCase(output)) {
            throw new BusinessException(400, "至少配置一个方向，各方向使用独立的税额科目");
        }
        if (input != null) {
            requireProvider(ledger, provider, "PURCHASE");
            requireAccount(ledger, input, true);
        }
        if (output != null) {
            requireProvider(ledger, provider, "SALE");
            requireAccount(ledger, output, false);
        }
        String actor = ServiceIdentityContext.require().username();
        FinRuleVersion version = new FinRuleVersion();
        version.setTenantId(ledger.getTenantId());
        version.setLedgerId(ledger.getId());
        version.setRuleCode(LedgerPostingService.TAX_INVOICE_RULE);
        version.setVersionNo(command.versionNo());
        version.setEffectiveFrom(command.effectiveFrom());
        version.setStatus("ACTIVE");
        version.setVersion(0);
        version.setDeleted(0);
        version.setCreateBy(actor);
        versions.insert(version);
        FinTaxPostingRule mapping = new FinTaxPostingRule();
        mapping.setId(version.getId());
        mapping.setTenantId(ledger.getTenantId());
        mapping.setLedgerId(ledger.getId());
        mapping.setProviderCode(provider);
        mapping.setInputAccountCode(input);
        mapping.setOutputAccountCode(output);
        mapping.setApprovalRef(approval);
        mapping.setCreateBy(actor);
        mappings.insert(mapping);
        return view(version, mapping);
    }

    /** {@inheritDoc} */
    @Override
    public Effective effective(FinLedger ledger, String provider, LocalDate date, boolean purchase) {
        FinRuleVersion version = versions.selectOne(versionsIn(ledger).eq(FinRuleVersion::getStatus, "ACTIVE")
                .le(FinRuleVersion::getEffectiveFrom, date).orderByDesc(FinRuleVersion::getVersionNo).last("LIMIT 1"));
        if (version == null) {
            throw new BusinessException(409, "票据会计日期没有已批准的过账规则");
        }
        return effectiveMapping(ledger, provider, purchase, version);
    }

    /** {@inheritDoc} */
    @Override
    public Effective frozenPurchase(FinLedger ledger, String provider, String ruleVersion, String approvalRef) {
        String prefix = LedgerPostingService.TAX_INVOICE_RULE + ":v";
        if (ruleVersion == null || !ruleVersion.startsWith(prefix)
                || !ruleVersion.substring(prefix.length()).matches("[1-9][0-9]{0,8}")) {
            throw new BusinessException(409, "原采购凭证缺少可复核的税务会计规则版本");
        }
        int versionNo = Integer.parseInt(ruleVersion.substring(prefix.length()));
        FinRuleVersion version = versions.selectOne(versionsIn(ledger).eq(FinRuleVersion::getVersionNo, versionNo)
                .eq(FinRuleVersion::getStatus, "ACTIVE"));
        if (version == null) {
            throw new BusinessException(409, "原采购凭证的税务会计规则已不可用");
        }
        Effective result = effectiveMapping(ledger, provider, true, version);
        if (!result.approvalRef().equals(approvalRef)) {
            throw new BusinessException(409, "原采购凭证的批准依据与冻结的会计规则不一致");
        }
        return result;
    }

    private Effective effectiveMapping(FinLedger ledger, String provider, boolean purchase, FinRuleVersion version) {
        FinTaxPostingRule mapping = requireMapping(ledger, version);
        String code = purchase ? mapping.getInputAccountCode() : mapping.getOutputAccountCode();
        if (!provider.equals(mapping.getProviderCode()) || code == null) {
            throw new BusinessException(409, "该平台或票据方向尚无批准的过账映射");
        }
        requireAccount(ledger, code, purchase);
        return new Effective(version.getVersionNo(), code, mapping.getApprovalRef());
    }

    private LambdaQueryWrapper<FinRuleVersion> versionsIn(FinLedger ledger) {
        return new LambdaQueryWrapper<FinRuleVersion>().eq(FinRuleVersion::getTenantId, ledger.getTenantId())
                .eq(FinRuleVersion::getLedgerId, ledger.getId())
                .eq(FinRuleVersion::getRuleCode, LedgerPostingService.TAX_INVOICE_RULE);
    }

    private FinTaxPostingRule requireMapping(FinLedger ledger, FinRuleVersion version) {
        FinTaxPostingRule mapping = mappings.selectOne(new LambdaQueryWrapper<FinTaxPostingRule>()
                .eq(FinTaxPostingRule::getTenantId, ledger.getTenantId())
                .eq(FinTaxPostingRule::getLedgerId, ledger.getId()).eq(FinTaxPostingRule::getId, version.getId()));
        if (mapping == null) {
            throw new BusinessException(409, "票据会计规则缺少已批准的科目映射");
        }
        return mapping;
    }

    private void requireProvider(FinLedger ledger, String provider, String direction) {
        if (!configurations.exists(new LambdaQueryWrapper<FinTaxConfiguration>()
                .eq(FinTaxConfiguration::getTenantId, ledger.getTenantId())
                .eq(FinTaxConfiguration::getLegalEntityCode, ledger.getLegalEntityCode())
                .eq(FinTaxConfiguration::getCurrencyCode, ledger.getBaseCurrency())
                .eq(FinTaxConfiguration::getDirection, direction)
                .eq(FinTaxConfiguration::getProviderCode, provider))) {
            throw new BusinessException(409, "平台和票据方向缺少同法人批准的税务配置");
        }
    }

    private void requireAccount(FinLedger ledger, String code, boolean purchase) {
        List<String> accountTypes = purchase ? List.of("ASSET", "LIABILITY") : List.of("LIABILITY");
        if (CONTROL_ACCOUNTS.contains(code.toUpperCase(Locale.ROOT))
                || !accounts.exists(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, ledger.getTenantId())
                .eq(FinAccount::getLedgerId, ledger.getId())
                .eq(FinAccount::getAccountCode, code).eq(FinAccount::getStatus, 1)
                .in(FinAccount::getAccountType, accountTypes))) {
            throw new BusinessException(409, "请使用当前账簿已启用且适用的独立税额科目");
        }
    }

    private static TaxPostingRuleDtos.View view(FinRuleVersion version, FinTaxPostingRule mapping) {
        return new TaxPostingRuleDtos.View(version.getRuleCode() + ":v" + version.getVersionNo(),
                version.getVersionNo(), version.getEffectiveFrom(), mapping.getProviderCode(),
                mapping.getInputAccountCode(), mapping.getOutputAccountCode(), mapping.getApprovalRef());
    }

    private static String optional(String input) {
        return StringUtils.hasText(input) ? input.strip() : null;
    }

}
