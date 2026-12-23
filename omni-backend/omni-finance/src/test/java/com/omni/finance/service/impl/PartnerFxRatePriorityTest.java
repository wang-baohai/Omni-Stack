package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.finance.entity.FinExchangeRate;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPartnerFxRate;
import com.omni.finance.mapper.FinExchangeRateMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPartnerFxRateMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 客商自定义汇率优先级单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerFxRatePriorityTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(FinPartnerFxRate.class);
        init(FinExchangeRate.class);
        init(FinLedger.class);
    }

    @Mock private FinPartnerFxRateMapper fxRateMapper;
    @Mock private FinExchangeRateMapper exchangeRateMapper;
    @Mock private FinLedgerMapper ledgerMapper;
    @InjectMocks private PartnerExchangeRateServiceImpl service;

    /** 客商自定义汇率命中时优先于通用外币汇率。 */
    @Test
    void shouldPreferPartnerRateOverGeneralRate() {
        FinPartnerFxRate partnerRate = new FinPartnerFxRate();
        partnerRate.setRate(new BigDecimal("7.250000"));
        when(fxRateMapper.selectOne(any())).thenReturn(partnerRate);

        BigDecimal resolved = service.resolveEffectiveRate(
                1L, "LE-PILOT-01", 10L, "USD", "CNY", LocalDate.of(2026, 6, 1));

        assertThat(resolved).isEqualByComparingTo("7.250000");
        verify(ledgerMapper, never()).selectOne(any());
        verify(exchangeRateMapper, never()).selectOne(any());
    }

    /** 客商自定义未命中时回退通用外币汇率。 */
    @Test
    void shouldFallbackToGeneralExchangeRate() {
        when(fxRateMapper.selectOne(any())).thenReturn(null);
        FinLedger ledger = new FinLedger();
        ledger.setId(5L);
        ledger.setTenantId(1L);
        ledger.setLegalEntityCode("LE-PILOT-01");
        when(ledgerMapper.selectOne(any())).thenReturn(ledger);
        FinExchangeRate general = new FinExchangeRate();
        general.setRateValue(new BigDecimal("7.100000"));
        general.setRateDate(LocalDate.of(2026, 5, 31));
        when(exchangeRateMapper.selectOne(any())).thenReturn(general);

        BigDecimal resolved = service.resolveEffectiveRate(
                1L, "LE-PILOT-01", 10L, "USD", "CNY", LocalDate.of(2026, 6, 1));

        assertThat(resolved).isEqualByComparingTo("7.100000");
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "partner-fx-priority-test");
        assistant.setCurrentNamespace("com.omni.finance.fx." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
