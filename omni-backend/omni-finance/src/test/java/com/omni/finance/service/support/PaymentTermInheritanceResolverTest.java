package com.omni.finance.service.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.finance.entity.FinPartnerSettlementRule;
import com.omni.finance.entity.FinPaymentTerm;
import com.omni.finance.mapper.FinPartnerSettlementRuleMapper;
import com.omni.finance.mapper.FinPaymentTermMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 三层继承账期解析与到期日计算单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaymentTermInheritanceResolverTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(FinPartnerSettlementRule.class);
        init(FinPaymentTerm.class);
    }

    @Mock private FinPartnerSettlementRuleMapper ruleMapper;
    @Mock private FinPaymentTermMapper paymentTermMapper;
    @InjectMocks private PaymentTermResolver resolver;

    /** L3 PARTNER_ENTITY 规则优先于其他层级。 */
    @Test
    void shouldPreferPartnerEntityRule() {
        when(ruleMapper.selectOne(any())).thenReturn(rule("PARTNER_ENTITY", "LE-PILOT-01", 10L, "NET60", 1, 1));
        when(paymentTermMapper.selectOne(any())).thenReturn(term("NET60", "CREDIT", "INVOICE_DATE", 60, 0));

        PaymentTermResolver.ResolvedPaymentTerm resolved = resolver.resolve(1L, "LE-PILOT-01", 10L);

        assertThat(resolved.sourceLevel()).isEqualTo("PARTNER_ENTITY");
        assertThat(resolved.termCode()).isEqualTo("NET60");
        assertThat(resolved.netDays()).isEqualTo(60);
    }

    /** L3 未命中时按 L2 → L1 → 租户默认模板逐层回退。 */
    @Test
    void shouldFallbackToDefaultTemplateWhenNoRuleMatches() {
        when(ruleMapper.selectOne(any())).thenReturn(null);
        when(paymentTermMapper.selectOne(any())).thenReturn(term("EOM30", "CREDIT", "MONTH_END", 30, 5));

        PaymentTermResolver.ResolvedPaymentTerm resolved = resolver.resolve(1L, "LE-PILOT-01", 10L);

        assertThat(resolved.sourceLevel()).isEqualTo("TENANT_DEFAULT");
        assertThat(resolved.calcBasis()).isEqualTo("MONTH_END");
        assertThat(resolved.graceDays()).isEqualTo(5);
        assertThat(resolver.computeDueDate(resolved, LocalDate.of(2026, 2, 10)))
                .isEqualTo(LocalDate.of(2026, 3, 30));
        assertThat(resolver.computeDueDate(
                new PaymentTermResolver.ResolvedPaymentTerm("NET30", "CREDIT", "INVOICE_DATE", 30, 0, true, false, "X"),
                LocalDate.of(2026, 2, 10)))
                .isEqualTo(LocalDate.of(2026, 3, 12));
    }

    private FinPartnerSettlementRule rule(String scope, String legalEntityCode, Long partnerId,
                                          String termCode, int overdueBlock, int requireContract) {
        FinPartnerSettlementRule rule = new FinPartnerSettlementRule();
        rule.setId(1L);
        rule.setTenantId(1L);
        rule.setScopeLevel(scope);
        rule.setLegalEntityCode(legalEntityCode);
        rule.setPartnerId(partnerId);
        rule.setPaymentTermCode(termCode);
        rule.setSettlementMode("CREDIT");
        rule.setOverdueBlockEnabled(overdueBlock);
        rule.setRequireActiveContract(requireContract);
        rule.setStatus(1);
        return rule;
    }

    private FinPaymentTerm term(String code, String mode, String basis, int netDays, int graceDays) {
        FinPaymentTerm term = new FinPaymentTerm();
        term.setId(1L);
        term.setTenantId(1L);
        term.setTermCode(code);
        term.setTermName(code);
        term.setSettlementMode(mode);
        term.setCalcBasis(basis);
        term.setNetDays(netDays);
        term.setGraceDays(graceDays);
        term.setStatus(1);
        return term;
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "payment-term-resolver-test");
        assistant.setCurrentNamespace("com.omni.finance.term." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
