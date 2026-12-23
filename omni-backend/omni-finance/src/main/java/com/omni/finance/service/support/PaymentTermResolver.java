package com.omni.finance.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.entity.FinPartnerSettlementRule;
import com.omni.finance.entity.FinPaymentTerm;
import com.omni.finance.mapper.FinPartnerSettlementRuleMapper;
import com.omni.finance.mapper.FinPaymentTermMapper;
import com.omni.finance.security.FinanceSystemScope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/**
 * 三层继承账期解析器：L3 PARTNER_ENTITY → L2 PARTNER_DEFAULT → L1 ENTITY_DEFAULT → 租户默认模板。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentTermResolver {

    private final FinPartnerSettlementRuleMapper ruleMapper;
    private final FinPaymentTermMapper paymentTermMapper;

    /**
     * 解析生效付款条件。
     *
     * @param tenantId        租户 ID
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @return 生效账期
     */
    public ResolvedPaymentTerm resolve(Long tenantId, String legalEntityCode, Long partnerId) {
        // 账期解析是开票与逾期计算的内部取数，按业务法人读取规则，不继承操作者的参数维护可见范围。
        return FinanceSystemScope.runAsSystem(tenantId, "payment-term-resolver",
                () -> resolveInSystemScope(tenantId, legalEntityCode, partnerId));
    }

    private ResolvedPaymentTerm resolveInSystemScope(Long tenantId, String legalEntityCode, Long partnerId) {
        ResolvedPaymentTerm resolved = fromRule(tenantId, "PARTNER_ENTITY", legalEntityCode, partnerId);
        if (resolved == null) {
            resolved = fromRule(tenantId, "PARTNER_DEFAULT", "", partnerId);
        }
        if (resolved == null) {
            resolved = fromRule(tenantId, "ENTITY_DEFAULT", legalEntityCode, 0L);
        }
        if (resolved != null) {
            return resolved;
        }
        FinPaymentTerm template = paymentTermMapper.selectOne(new LambdaQueryWrapper<FinPaymentTerm>()
                .eq(FinPaymentTerm::getTenantId, tenantId)
                .eq(FinPaymentTerm::getIsDefault, 1)
                .eq(FinPaymentTerm::getStatus, 1)
                .orderByAsc(FinPaymentTerm::getId)
                .last("LIMIT 1"));
        if (template == null) {
            throw new BusinessException(409, "未配置默认付款条件模板");
        }
        return fromTemplate(template, null, true, false, "TENANT_DEFAULT", null);
    }

    /**
     * 根据账期计算到期日：INVOICE_DATE 取开票日；MONTH_END 取开票月末；STATEMENT_DATE 取对账日（缺省回退月末）；再加净账期天数。
     *
     * @param resolved    生效账期
     * @param invoiceDate 开票日
     * @return 到期日
     */
    public LocalDate computeDueDate(ResolvedPaymentTerm resolved, LocalDate invoiceDate) {
        return computeDueDate(resolved, invoiceDate, null);
    }

    /**
     * 根据账期与可选对账日计算到期日。
     *
     * @param resolved      生效账期
     * @param invoiceDate   开票日
     * @param statementDate 对账日（可空，STATEMENT_DATE 缺省取开票月末）
     * @return 到期日
     */
    public LocalDate computeDueDate(ResolvedPaymentTerm resolved, LocalDate invoiceDate, LocalDate statementDate) {
        if (resolved == null || invoiceDate == null) {
            return invoiceDate;
        }
        LocalDate base = invoiceDate;
        if ("MONTH_END".equals(resolved.calcBasis())) {
            base = invoiceDate.with(TemporalAdjusters.lastDayOfMonth());
        } else if ("STATEMENT_DATE".equals(resolved.calcBasis())) {
            base = statementDate != null ? statementDate : invoiceDate.with(TemporalAdjusters.lastDayOfMonth());
        }
        return base.plusDays(Math.max(0, resolved.netDays()));
    }

    private ResolvedPaymentTerm fromRule(Long tenantId, String scopeLevel, String legalEntityCode, Long partnerId) {
        FinPartnerSettlementRule rule = ruleMapper.selectOne(new LambdaQueryWrapper<FinPartnerSettlementRule>()
                .eq(FinPartnerSettlementRule::getTenantId, tenantId)
                .eq(FinPartnerSettlementRule::getScopeLevel, scopeLevel)
                .eq(FinPartnerSettlementRule::getLegalEntityCode, legalEntityCode == null ? "" : legalEntityCode)
                .eq(FinPartnerSettlementRule::getPartnerId, partnerId == null ? 0L : partnerId)
                .eq(FinPartnerSettlementRule::getStatus, 1)
                .last("LIMIT 1"));
        if (rule == null) {
            return null;
        }
        FinPaymentTerm template = paymentTermMapper.selectOne(new LambdaQueryWrapper<FinPaymentTerm>()
                .eq(FinPaymentTerm::getTenantId, tenantId)
                .eq(FinPaymentTerm::getTermCode, rule.getPaymentTermCode())
                .eq(FinPaymentTerm::getStatus, 1)
                .last("LIMIT 1"));
        if (template == null) {
            log.warn("账期规则引用的付款条件模板不存在，回退下一层: scope={}, termCode={}",
                    scopeLevel, rule.getPaymentTermCode());
            return null;
        }
        return fromTemplate(template,
                rule.getSettlementMode() == null ? template.getSettlementMode() : rule.getSettlementMode(),
                rule.getOverdueBlockEnabled() == null || rule.getOverdueBlockEnabled() == 1,
                rule.getRequireActiveContract() != null && rule.getRequireActiveContract() == 1,
                scopeLevel,
                rule.getStatementReviewerUserId());
    }

    private ResolvedPaymentTerm fromTemplate(FinPaymentTerm template, String settlementMode,
                                             boolean overdueBlockEnabled, boolean requireActiveContract,
                                             String sourceLevel, Long statementReviewerUserId) {
        return new ResolvedPaymentTerm(
                template.getTermCode(),
                settlementMode == null ? template.getSettlementMode() : settlementMode,
                template.getCalcBasis(),
                template.getNetDays() == null ? 0 : template.getNetDays(),
                template.getGraceDays() == null ? 0 : template.getGraceDays(),
                overdueBlockEnabled,
                requireActiveContract,
                sourceLevel,
                statementReviewerUserId);
    }

    /**
     * 生效账期解析结果。
     *
     * @param termCode                付款条件编码
     * @param settlementMode          结算模式
     * @param calcBasis               计算基准
     * @param netDays                 净账期天数
     * @param graceDays               宽限天数
     * @param overdueBlockEnabled     是否开启逾期硬拦截
     * @param requireActiveContract   是否要求有效合同
     * @param sourceLevel             命中的层级
     * @param statementReviewerUserId 账单复核人用户 ID
     */
    public record ResolvedPaymentTerm(String termCode, String settlementMode, String calcBasis,
                                      int netDays, int graceDays, boolean overdueBlockEnabled,
                                      boolean requireActiveContract, String sourceLevel,
                                      Long statementReviewerUserId) {
        /** 兼容旧 8 参数构造器。 */
        public ResolvedPaymentTerm(String termCode, String settlementMode, String calcBasis,
                                   int netDays, int graceDays, boolean overdueBlockEnabled,
                                   boolean requireActiveContract, String sourceLevel) {
            this(termCode, settlementMode, calcBasis, netDays, graceDays,
                    overdueBlockEnabled, requireActiveContract, sourceLevel, null);
        }
    }
}
