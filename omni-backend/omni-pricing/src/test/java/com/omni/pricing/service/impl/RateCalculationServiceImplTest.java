package com.omni.pricing.service.impl;

import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcRateTariff;
import com.omni.pricing.mapper.PrcRateTariffMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 阶梯运价试算引擎单元测试（阶梯跃迁、最低收费、累计重、协议优先级与多航段精确分摊）。
 */
@ExtendWith(MockitoExtension.class)
class RateCalculationServiceImplTest {

    @Mock
    private PrcRateTariffMapper tariffMapper;

    @InjectMocks
    private RateCalculationServiceImpl service;

    @Test
    void calculateRateShouldHandleMinChargeTierJumpAddUpWeightAndMultiLegSplit() {
        PrcRateTariff nRate = tariff("TF-N", "STD_112", null, "N", "0", "44.999", "45.0000", "380.0000");
        PrcRateTariff q300Rate = tariff("TF-Q300", "STD_112", null, "Q300", "300", "999.999", "28.5000", "380.0000");
        PrcRateTariff agentRate = tariff("TF-AGT", "STD_112", "AGT001", "Q300", "300", null, "25.0000", "380.0000");
        when(tariffMapper.selectList(any())).thenReturn(List.of(nRate, q300Rate, agentRate));

        // 1. 触发最低收费（5kg * 45 = 225 < minCharge 380 => 380.0000）
        PricingDtos.RateCalcQuery small = query("5", "0.01", null, "STD_112", null);
        PricingDtos.RateCalcResult smallRes = service.calculateRate(small);
        assertThat(smallRes.hasValidRate()).isTrue();
        assertThat(smallRes.totalCharge()).isEqualTo("380.0000");

        // 2. 累计重 addUpWeight=350 跨阶梯享受 Q300 代理协议价（25.0000）并按 2 航段分摊求和精确一致
        PricingDtos.RateCalcQuery addUp = query("100", "0.3", "350", "STD_112", "AGT001");
        PricingDtos.SegmentShareInput s1 = new PricingDtos.SegmentShareInput();
        s1.setSegmentId(1L);
        s1.setDepAirportCode("PEK");
        s1.setArrAirportCode("PVG");
        s1.setDistanceWeight(1);
        PricingDtos.SegmentShareInput s2 = new PricingDtos.SegmentShareInput();
        s2.setSegmentId(2L);
        s2.setDepAirportCode("PVG");
        s2.setArrAirportCode("LAX");
        s2.setDistanceWeight(2);
        addUp.setSegments(List.of(s1, s2));

        PricingDtos.RateCalcResult multiRes = service.calculateRate(addUp);
        assertThat(multiRes.hasValidRate()).isTrue();
        assertThat(multiRes.tariffCode()).isEqualTo("TF-AGT");
        assertThat(multiRes.totalCharge()).isEqualTo("2500.0000");
        assertThat(multiRes.costSegmentInfos()).hasSize(2);
        BigDecimal sumFee = multiRes.costSegmentInfos().stream()
                .map(c -> new BigDecimal(c.segmentFee()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sumFee).isEqualByComparingTo("2500.0000");

        // 3. 无有效运价返回 hasValidRate=false
        when(tariffMapper.selectList(any())).thenReturn(List.of());
        PricingDtos.RateCalcResult emptyRes = service.calculateRate(small);
        assertThat(emptyRes.hasValidRate()).isFalse();
    }

    private PricingDtos.RateCalcQuery query(String gross, String vol, String addUp, String policy, String agent) {
        PricingDtos.RateCalcQuery q = new PricingDtos.RateCalcQuery();
        q.setOrigin("PVG");
        q.setDest("LAX");
        q.setDi("I");
        q.setSalesPolicyCode(policy);
        q.setAgentSixCode(agent);
        q.setGrossWeight(new BigDecimal(gross));
        q.setVolume(new BigDecimal(vol));
        if (addUp != null) {
            q.setAddUpWeight(new BigDecimal(addUp));
        }
        q.setFlightDate(LocalDate.of(2026, 6, 1));
        return q;
    }

    private PrcRateTariff tariff(String code, String policy, String agent, String wb,
                                 String minW, String maxW, String price, String minCharge) {
        PrcRateTariff t = new PrcRateTariff();
        t.setTariffCode(code);
        t.setSalesPolicyCode(policy);
        t.setOrigin("PVG");
        t.setDest("LAX");
        t.setAgentSixCode(agent);
        t.setDi("I");
        t.setWeightBreakCode(wb);
        t.setMinWeight(new BigDecimal(minW));
        t.setMaxWeight(maxW != null ? new BigDecimal(maxW) : null);
        t.setUnitPrice(new BigDecimal(price));
        t.setMinCharge(new BigDecimal(minCharge));
        t.setCurrencyCode("CNY");
        t.setEffectiveDate(LocalDate.of(2026, 1, 1));
        t.setStatus("NORMAL");
        return t;
    }
}
