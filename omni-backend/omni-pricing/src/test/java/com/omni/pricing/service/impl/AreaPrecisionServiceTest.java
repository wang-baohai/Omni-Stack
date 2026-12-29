package com.omni.pricing.service.impl;

import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAreaPrecision;
import com.omni.pricing.mapper.PrcAreaPrecisionMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * WP-P02-S02 区域与币种计费精度四级回退与舍入模式单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AreaPrecisionServiceTest {

    @Mock
    private PrcAreaPrecisionMapper precisionMapper;

    @InjectMocks
    private AreaPrecisionServiceImpl service;

    @Test
    void shouldResolvePrecisionByFourLevelFallbackAndApplyRounding() {
        PrcAreaPrecision jpExact = rule("JP", "JPY", "CHARGE", 0, "UP");
        PrcAreaPrecision globalWildcard = rule("GLOBAL", "*", "CHARGE", 2, "HALF_UP");
        when(precisionMapper.selectList(any())).thenReturn(List.of(globalWildcard, jpExact));

        // 精确命中 JP/JPY -> scale=0, UP
        PricingMasterDataDtos.PrecisionRule resolvedJp = service.resolvePrecision("jp", "jpy", "charge");
        assertThat(resolvedJp.decimalScale()).isEqualTo(0);
        assertThat(resolvedJp.roundingMode()).isEqualTo("UP");
        assertThat(service.round("JP", "JPY", "CHARGE", new BigDecimal("1234.1"))).isEqualByComparingTo("1235");

        // 回退 GLOBAL/* -> scale=2, HALF_UP
        when(precisionMapper.selectList(any())).thenReturn(List.of(globalWildcard));
        assertThat(service.round("EU", "EUR", "CHARGE", new BigDecimal("12.345"))).isEqualByComparingTo("12.35");

        // 无配置硬兜底 -> scale=2, HALF_UP
        when(precisionMapper.selectList(any())).thenReturn(List.of());
        assertThat(service.round("SG", "SGD", "HANDLE", new BigDecimal("9.874"))).isEqualByComparingTo("9.87");
    }

    private PrcAreaPrecision rule(String area, String currency, String scene, int scale, String mode) {
        PrcAreaPrecision p = new PrcAreaPrecision();
        p.setAreaCode(area);
        p.setCurrencyCode(currency);
        p.setSceneType(scene);
        p.setDecimalScale(scale);
        p.setRoundingMode(mode);
        p.setStatus("ACTIVE");
        return p;
    }
}
