package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.PartnerFinanceDtos;
import com.omni.finance.entity.FinPartnerSettlementRule;
import com.omni.finance.entity.FinPaymentTerm;
import com.omni.finance.mapper.FinPartnerSettlementRuleMapper;
import com.omni.finance.mapper.FinPaymentTermMapper;
import com.omni.finance.security.FinanceLegalEntityScopeContext;
import com.omni.finance.service.PaymentTermService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 付款条件与三层继承账期配置服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PaymentTermServiceImpl implements PaymentTermService {

    private final FinPaymentTermMapper paymentTermMapper;
    private final FinPartnerSettlementRuleMapper ruleMapper;

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:payment-term:list")
    public List<PartnerFinanceDtos.PaymentTermVO> listTerms() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return paymentTermMapper.selectList(new LambdaQueryWrapper<FinPaymentTerm>()
                        .eq(FinPaymentTerm::getTenantId, tenantId)
                        .orderByAsc(FinPaymentTerm::getTermCode))
                .stream().map(this::toTermVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:payment-term:manage")
    @Transactional(rollbackFor = Exception.class)
    public PartnerFinanceDtos.PaymentTermVO createTerm(PartnerFinanceDtos.PaymentTermRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String code = request.getTermCode().trim().toUpperCase(Locale.ROOT);
        Long duplicate = paymentTermMapper.selectCount(new LambdaQueryWrapper<FinPaymentTerm>()
                .eq(FinPaymentTerm::getTenantId, tenantId).eq(FinPaymentTerm::getTermCode, code));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(409, "付款条件编码已存在: " + code);
        }
        FinPaymentTerm term = new FinPaymentTerm();
        term.setTenantId(tenantId);
        term.setTermCode(code);
        term.setTermName(request.getTermName().trim());
        term.setSettlementMode(StringUtils.hasText(request.getSettlementMode())
                ? request.getSettlementMode() : "CREDIT");
        term.setCalcBasis(StringUtils.hasText(request.getCalcBasis()) ? request.getCalcBasis() : "INVOICE_DATE");
        term.setNetDays(request.getNetDays() == null ? 0 : request.getNetDays());
        term.setGraceDays(request.getGraceDays() == null ? 0 : request.getGraceDays());
        term.setIsDefault(request.getIsDefault() == null ? 0 : request.getIsDefault());
        term.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        term.setVersion(0);
        term.setDeleted(0);
        try {
            paymentTermMapper.insert(term);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "付款条件编码已存在: " + code);
        }
        return toTermVO(term);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:payment-term:manage")
    @Transactional(rollbackFor = Exception.class)
    public PartnerFinanceDtos.PaymentTermVO updateTerm(Long id, PartnerFinanceDtos.PaymentTermRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinPaymentTerm current = requireTerm(tenantId, id);
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "付款条件已被修改，请刷新后重试");
        }
        int updated = paymentTermMapper.update(null, new LambdaUpdateWrapper<FinPaymentTerm>()
                .eq(FinPaymentTerm::getTenantId, tenantId).eq(FinPaymentTerm::getId, id)
                .eq(FinPaymentTerm::getVersion, request.getVersion())
                .set(FinPaymentTerm::getTermName, request.getTermName().trim())
                .set(StringUtils.hasText(request.getSettlementMode()), FinPaymentTerm::getSettlementMode,
                        request.getSettlementMode())
                .set(StringUtils.hasText(request.getCalcBasis()), FinPaymentTerm::getCalcBasis, request.getCalcBasis())
                .set(request.getNetDays() != null, FinPaymentTerm::getNetDays, request.getNetDays())
                .set(request.getGraceDays() != null, FinPaymentTerm::getGraceDays, request.getGraceDays())
                .set(request.getIsDefault() != null, FinPaymentTerm::getIsDefault, request.getIsDefault())
                .set(request.getStatus() != null, FinPaymentTerm::getStatus, request.getStatus())
                .set(FinPaymentTerm::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "付款条件已被修改，请刷新后重试");
        }
        return toTermVO(requireTerm(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:payment-term:list")
    public List<PartnerFinanceDtos.SettlementRuleVO> listRules() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return ruleMapper.selectList(new LambdaQueryWrapper<FinPartnerSettlementRule>()
                        .eq(FinPartnerSettlementRule::getTenantId, tenantId)
                        .orderByAsc(FinPartnerSettlementRule::getScopeLevel)
                        .orderByAsc(FinPartnerSettlementRule::getId))
                .stream().map(this::toRuleVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:payment-term:manage")
    @Transactional(rollbackFor = Exception.class)
    public PartnerFinanceDtos.SettlementRuleVO createRule(PartnerFinanceDtos.SettlementRuleRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String scopeLevel = request.getScopeLevel();
        String legalEntityCode = normalizeScopeCode(request);
        assertRuleWritable(legalEntityCode);
        long partnerId = request.getPartnerId() == null ? 0L : request.getPartnerId();
        if ("ENTITY_DEFAULT".equals(scopeLevel)) {
            if (partnerId != 0L) {
                throw new BusinessException(400, "ENTITY_DEFAULT 层级的 partnerId 必须为 0");
            }
        } else if ("PARTNER_DEFAULT".equals(scopeLevel)) {
            if (partnerId <= 0L) {
                throw new BusinessException(400, "PARTNER_DEFAULT 层级必须指定有效的 partnerId");
            }
            legalEntityCode = "";
        } else if ("PARTNER_ENTITY".equals(scopeLevel)) {
            if (partnerId <= 0L) {
                throw new BusinessException(400, "PARTNER_ENTITY 层级必须指定有效的 partnerId");
            }
        }
        requireTerm(tenantId, request.getPaymentTermCode().trim().toUpperCase(Locale.ROOT));
        Long duplicate = ruleMapper.selectCount(new LambdaQueryWrapper<FinPartnerSettlementRule>()
                .eq(FinPartnerSettlementRule::getTenantId, tenantId)
                .eq(FinPartnerSettlementRule::getScopeLevel, request.getScopeLevel())
                .eq(FinPartnerSettlementRule::getLegalEntityCode, legalEntityCode)
                .eq(FinPartnerSettlementRule::getPartnerId, partnerId));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(409, "相同层级的账期配置已存在");
        }
        FinPartnerSettlementRule rule = new FinPartnerSettlementRule();
        rule.setTenantId(tenantId);
        rule.setScopeLevel(request.getScopeLevel());
        rule.setLegalEntityCode(legalEntityCode);
        rule.setPartnerId(partnerId);
        rule.setPaymentTermCode(request.getPaymentTermCode().trim().toUpperCase(Locale.ROOT));
        rule.setSettlementMode(StringUtils.hasText(request.getSettlementMode()) ? request.getSettlementMode() : "CREDIT");
        rule.setStatementReviewerUserId(request.getStatementReviewerUserId());
        rule.setRequireActiveContract(request.getRequireActiveContract() == null ? 0 : request.getRequireActiveContract());
        rule.setOverdueBlockEnabled(request.getOverdueBlockEnabled() == null ? 1 : request.getOverdueBlockEnabled());
        rule.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        rule.setVersion(0);
        rule.setDeleted(0);
        try {
            ruleMapper.insert(rule);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "相同层级的账期配置已存在");
        }
        return toRuleVO(rule);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:payment-term:manage")
    @Transactional(rollbackFor = Exception.class)
    public PartnerFinanceDtos.SettlementRuleVO updateRule(Long id, PartnerFinanceDtos.SettlementRuleRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinPartnerSettlementRule current = requireRule(tenantId, id);
        assertRuleWritable(current.getLegalEntityCode());
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "账期配置已被修改，请刷新后重试");
        }
        requireTerm(tenantId, request.getPaymentTermCode().trim().toUpperCase(Locale.ROOT));
        int updated = ruleMapper.update(null, new LambdaUpdateWrapper<FinPartnerSettlementRule>()
                .eq(FinPartnerSettlementRule::getTenantId, tenantId).eq(FinPartnerSettlementRule::getId, id)
                .eq(FinPartnerSettlementRule::getVersion, request.getVersion())
                .set(FinPartnerSettlementRule::getPaymentTermCode, request.getPaymentTermCode().trim().toUpperCase(Locale.ROOT))
                .set(StringUtils.hasText(request.getSettlementMode()), FinPartnerSettlementRule::getSettlementMode,
                        request.getSettlementMode())
                .set(FinPartnerSettlementRule::getStatementReviewerUserId, request.getStatementReviewerUserId())
                .set(request.getRequireActiveContract() != null, FinPartnerSettlementRule::getRequireActiveContract,
                        request.getRequireActiveContract())
                .set(request.getOverdueBlockEnabled() != null, FinPartnerSettlementRule::getOverdueBlockEnabled,
                        request.getOverdueBlockEnabled())
                .set(request.getStatus() != null, FinPartnerSettlementRule::getStatus, request.getStatus())
                .set(FinPartnerSettlementRule::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "账期配置已被修改，请刷新后重试");
        }
        return toRuleVO(requireRule(tenantId, id));
    }

    private String normalizeScopeCode(PartnerFinanceDtos.SettlementRuleRequest request) {
        if ("PARTNER_DEFAULT".equals(request.getScopeLevel())) {
            if (StringUtils.hasText(request.getLegalEntityCode())) {
                throw new BusinessException(400, "PARTNER_DEFAULT 层级不得填写我方法人编码");
            }
            return "";
        }
        if ("PARTNER_ENTITY".equals(request.getScopeLevel()) || "ENTITY_DEFAULT".equals(request.getScopeLevel())) {
            if (!StringUtils.hasText(request.getLegalEntityCode())) {
                throw new BusinessException(400, request.getScopeLevel() + " 层级必须填写我方法人编码");
            }
            return request.getLegalEntityCode().trim();
        }
        return request.getLegalEntityCode() == null ? "" : request.getLegalEntityCode().trim();
    }

    private void assertRuleWritable(String legalEntityCode) {
        if (!FinanceLegalEntityScopeContext.permits(legalEntityCode)) {
            throw new BusinessException(403, "无权维护该法人的账期配置: " + legalEntityCode);
        }
    }

    private FinPaymentTerm requireTerm(Long tenantId, Long id) {
        FinPaymentTerm term = paymentTermMapper.selectOne(new LambdaQueryWrapper<FinPaymentTerm>()
                .eq(FinPaymentTerm::getTenantId, tenantId).eq(FinPaymentTerm::getId, id).last("LIMIT 1"));
        if (term == null) {
            throw new BusinessException(404, "付款条件不存在");
        }
        return term;
    }

    private FinPaymentTerm requireTerm(Long tenantId, String termCode) {
        FinPaymentTerm term = paymentTermMapper.selectOne(new LambdaQueryWrapper<FinPaymentTerm>()
                .eq(FinPaymentTerm::getTenantId, tenantId).eq(FinPaymentTerm::getTermCode, termCode)
                .eq(FinPaymentTerm::getStatus, 1).last("LIMIT 1"));
        if (term == null) {
            throw new BusinessException(404, "付款条件不存在: " + termCode);
        }
        return term;
    }

    private FinPartnerSettlementRule requireRule(Long tenantId, Long id) {
        FinPartnerSettlementRule rule = ruleMapper.selectOne(new LambdaQueryWrapper<FinPartnerSettlementRule>()
                .eq(FinPartnerSettlementRule::getTenantId, tenantId).eq(FinPartnerSettlementRule::getId, id)
                .last("LIMIT 1"));
        if (rule == null) {
            throw new BusinessException(404, "账期配置不存在");
        }
        return rule;
    }

    private PartnerFinanceDtos.PaymentTermVO toTermVO(FinPaymentTerm term) {
        return PartnerFinanceDtos.PaymentTermVO.builder()
                .id(term.getId()).termCode(term.getTermCode()).termName(term.getTermName())
                .settlementMode(term.getSettlementMode()).calcBasis(term.getCalcBasis())
                .netDays(term.getNetDays()).graceDays(term.getGraceDays())
                .isDefault(term.getIsDefault()).status(term.getStatus()).version(term.getVersion())
                .build();
    }

    private PartnerFinanceDtos.SettlementRuleVO toRuleVO(FinPartnerSettlementRule rule) {
        return PartnerFinanceDtos.SettlementRuleVO.builder()
                .id(rule.getId()).scopeLevel(rule.getScopeLevel()).legalEntityCode(rule.getLegalEntityCode())
                .partnerId(rule.getPartnerId()).paymentTermCode(rule.getPaymentTermCode())
                .settlementMode(rule.getSettlementMode()).statementReviewerUserId(rule.getStatementReviewerUserId())
                .requireActiveContract(rule.getRequireActiveContract())
                .overdueBlockEnabled(rule.getOverdueBlockEnabled()).status(rule.getStatus())
                .version(rule.getVersion()).build();
    }
}
