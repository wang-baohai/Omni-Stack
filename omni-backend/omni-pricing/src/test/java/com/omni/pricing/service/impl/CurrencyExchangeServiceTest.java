package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcFxRate;
import com.omni.pricing.mapper.PrcFxRateMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * WP-P02-S02 运价 30 天三跳汇率（直兑 → 逆兑 → CNY 桥接，6 位 HALF_UP）单元测试。
 */
@ExtendWith(MockitoExtension.class)
class CurrencyExchangeServiceTest {

    @Mock
    private PrcFxRateMapper fxRateMapper;

    @InjectMocks
    private CurrencyExchangeServiceImpl service;

    @Test
    void shouldSupportSameCurrencyDirectInverseAndCnyBridgeHops() {
        LocalDate asOf = LocalDate.of(2026, 12, 26);

        // 1. 同币种免查库
        PricingMasterDataDtos.FxConvertResult same = service.convert("CNY", "CNY", new BigDecimal("100"), asOf);
        assertThat(same.hopMode()).isEqualTo("SAME_CURRENCY");
        assertThat(same.exchangeRate()).isEqualTo("1.000000");
        assertThat(same.convertedAmount()).isEqualTo("100.0000");

        // 2. 直兑 USD -> CNY
        PrcFxRate usdToCny = rate("USD", "CNY", "7.250000", LocalDate.of(2026, 12, 20));
        when(fxRateMapper.selectOne(any())).thenReturn(usdToCny);
        PricingMasterDataDtos.FxConvertResult direct = service.convert("USD", "CNY", new BigDecimal("100"), asOf);
        assertThat(direct.hopMode()).isEqualTo("DIRECT");
        assertThat(direct.exchangeRate()).isEqualTo("7.250000");
        assertThat(direct.convertedAmount()).isEqualTo("725.0000");

        // 3. 逆兑 CNY -> USD（直兑为空，查到 USD -> CNY 取倒数）
        when(fxRateMapper.selectOne(any())).thenReturn(null, usdToCny);
        PricingMasterDataDtos.FxConvertResult inverse = service.convert("CNY", "USD", new BigDecimal("725"), asOf);
        assertThat(inverse.hopMode()).isEqualTo("INVERSE");
        assertThat(inverse.exchangeRate()).isEqualTo("0.137931");

        // 4. CNY 桥接 USD -> EUR（直兑无、逆兑无；USD->CNY=7.25，EUR->CNY=7.85 逆兑为 CNY->EUR=0.127389）
        PrcFxRate eurToCny = rate("EUR", "CNY", "7.850000", LocalDate.of(2026, 12, 18));
        when(fxRateMapper.selectOne(any())).thenReturn(
                null,      // USD->EUR direct
                null,      // EUR->USD inverse
                usdToCny,  // USD->CNY direct
                null,      // CNY->EUR direct
                eurToCny   // EUR->CNY inverse
        );
        PricingMasterDataDtos.FxConvertResult bridge = service.convert("USD", "EUR", new BigDecimal("100"), asOf);
        assertThat(bridge.hopMode()).isEqualTo("CNY_BRIDGE");
        assertThat(bridge.exchangeRate()).isEqualTo("0.923570");
        assertThat(bridge.effectiveRateDate()).isEqualTo(LocalDate.of(2026, 12, 18));
    }

    @Test
    void shouldThrow404WhenNoRateWithin30Days() {
        when(fxRateMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.convert("AUD", "CAD", new BigDecimal("50"), LocalDate.of(2026, 12, 26)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("30 天内可用汇率");
    }

    private PrcFxRate rate(String from, String to, String value, LocalDate date) {
        PrcFxRate r = new PrcFxRate();
        r.setFromCurrency(from);
        r.setToCurrency(to);
        r.setExchangeRate(new BigDecimal(value));
        r.setRateDate(date);
        r.setStatus("ACTIVE");
        return r;
    }
}
