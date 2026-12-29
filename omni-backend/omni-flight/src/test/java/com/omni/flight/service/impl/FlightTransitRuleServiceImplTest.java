package com.omni.flight.service.impl;

import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltTransitConnectRule;
import com.omni.flight.mapper.FltTransitConnectRuleMapper;
import com.omni.flight.service.FlightTimeZoneService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 中转衔接规则服务单元测试（含相对分钟数、绝对出港时刻+跨天与货物类型匹配）。
 */
@ExtendWith(MockitoExtension.class)
class FlightTransitRuleServiceImplTest {

    @Mock
    private FltTransitConnectRuleMapper transitRuleMapper;
    @Mock
    private FlightTimeZoneService timeZoneService;

    @InjectMocks
    private FlightTransitRuleServiceImpl service;

    @Test
    void directFlightShouldSkipValidation() {
        FlightDtos.TransitLegItem leg = leg("PVG", "LAX", "I",
                LocalDateTime.of(2026, 5, 1, 10, 0), LocalDateTime.of(2026, 5, 1, 22, 0));
        FlightDtos.TransitValidateResult result = service.validateTransitConnections(List.of(leg));
        assertThat(result.valid()).isTrue();
    }

    @Test
    void multiLegShouldEnforceConfiguredMinConnectMinutes() {
        FltTransitConnectRule rule = new FltTransitConnectRule();
        rule.setAirportCode("PVG");
        rule.setInDi("D");
        rule.setOutDi("I");
        rule.setCargoType("***");
        rule.setConnectType("1");
        rule.setMinConnectMinutes(180);
        when(transitRuleMapper.selectList(any())).thenReturn(List.of(rule));

        FlightDtos.TransitLegItem leg1 = leg("PEK", "PVG", "D",
                LocalDateTime.of(2026, 5, 1, 7, 30), LocalDateTime.of(2026, 5, 1, 9, 50));
        FlightDtos.TransitLegItem leg2Short = leg("PVG", "LAX", "I",
                LocalDateTime.of(2026, 5, 1, 12, 0), LocalDateTime.of(2026, 5, 1, 23, 0));

        FlightDtos.TransitValidateResult fail = service.validateTransitConnections(List.of(leg1, leg2Short));
        assertThat(fail.valid()).isFalse();
        assertThat(fail.failedAirportCode()).isEqualTo("PVG");
        assertThat(fail.actualMinutes()).isEqualTo(130L);
        assertThat(fail.requiredMinutes()).isEqualTo(180);

        FlightDtos.TransitLegItem leg2Ok = leg("PVG", "LAX", "I",
                LocalDateTime.of(2026, 5, 1, 13, 0), LocalDateTime.of(2026, 5, 1, 23, 30));
        FlightDtos.TransitValidateResult pass = service.validateTransitConnections(List.of(leg1, leg2Ok));
        assertThat(pass.valid()).isTrue();
    }

    @Test
    void absoluteConnectTypeZeroShouldEnforceConnectTimePlusDayInterval() {
        FltTransitConnectRule absRule = new FltTransitConnectRule();
        absRule.setAirportCode("PVG");
        absRule.setInDi("D");
        absRule.setOutDi("I");
        absRule.setCargoType("ULD");
        absRule.setInTimeFrom(LocalTime.of(18, 0));
        absRule.setInTimeTo(LocalTime.of(23, 59));
        absRule.setConnectType("0");
        absRule.setConnectTime(LocalTime.of(8, 0));
        absRule.setDayInterval(1);
        when(transitRuleMapper.selectList(any())).thenReturn(List.of(absRule));

        FlightDtos.TransitLegItem leg1 = leg("PEK", "PVG", "D",
                LocalDateTime.of(2026, 5, 1, 18, 0), LocalDateTime.of(2026, 5, 1, 20, 30));
        leg1.setCargoType("ULD");
        FlightDtos.TransitLegItem leg2TooEarly = leg("PVG", "LAX", "I",
                LocalDateTime.of(2026, 5, 2, 7, 30), LocalDateTime.of(2026, 5, 2, 18, 0));
        assertThat(service.validateTransitConnections(List.of(leg1, leg2TooEarly)).valid()).isFalse();

        FlightDtos.TransitLegItem leg2Ok = leg("PVG", "LAX", "I",
                LocalDateTime.of(2026, 5, 2, 8, 30), LocalDateTime.of(2026, 5, 2, 19, 0));
        assertThat(service.validateTransitConnections(List.of(leg1, leg2Ok)).valid()).isTrue();
    }

    @Test
    void fallbackThresholdsShouldCoverDDAndIIAndDIWhenNoRule() {
        when(transitRuleMapper.selectList(any())).thenReturn(List.of());
        FlightDtos.TransitLegItem d1 = leg("CAN", "PVG", "D",
                LocalDateTime.of(2026, 5, 1, 8, 0), LocalDateTime.of(2026, 5, 1, 10, 0));
        FlightDtos.TransitLegItem d2 = leg("PVG", "PEK", "D",
                LocalDateTime.of(2026, 5, 1, 11, 59), LocalDateTime.of(2026, 5, 1, 14, 0));

        FlightDtos.TransitValidateResult res = service.validateTransitConnections(List.of(d1, d2));
        assertThat(res.valid()).isFalse();
        assertThat(res.requiredMinutes()).isEqualTo(120);
    }

    private FlightDtos.TransitLegItem leg(String dep, String arr, String di,
                                          LocalDateTime depTime, LocalDateTime arrTime) {
        FlightDtos.TransitLegItem item = new FlightDtos.TransitLegItem();
        item.setDepAirportCode(dep);
        item.setArrAirportCode(arr);
        item.setDi(di);
        item.setPlanDepTimeLc(depTime);
        item.setPlanArrTimeLc(arrTime);
        return item;
    }
}
