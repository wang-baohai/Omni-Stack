package com.omni.flight.service.impl;

import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltSeasonAirportScr;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltSeasonAirportScrMapper;
import com.omni.flight.mapper.FltSeasonAirportScrVersionMapper;
import com.omni.flight.mapper.FltSeasonApplyMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 航季三口径 80% 时刻执行率核算单元测试（单日去重与 80% 红线分级）。
 */
@ExtendWith(MockitoExtension.class)
class FlightExecutionRateServiceImplTest {

    @Mock private FltSeasonFlightTimeMapper domesticTimeMapper;
    @Mock private FltSeasonAirportScrMapper airportScrMapper;
    @Mock private FltSeasonAirportScrVersionMapper scrVersionMapper;
    @Mock private FltSeasonApplyMapper seasonApplyMapper;
    @Mock private FltDynamicLegMapper dynamicLegMapper;

    @InjectMocks
    private FlightExecutionRateServiceImpl service;

    @Test
    void shouldDeduplicatePerDayAndClassify80PercentCompliance() {
        FltSeasonAirportScr sal = new FltSeasonAirportScr();
        sal.setFlightSession("W26");
        sal.setScrType("SAL");
        sal.setFirstFltNo("CK221");
        sal.setStartDate(LocalDate.of(2026, 11, 1));
        sal.setEndDate(LocalDate.of(2026, 11, 5)); // 5 个计划日
        sal.setFltWeekBj("1234567");
        when(scrVersionMapper.selectOne(any())).thenReturn(null);
        when(airportScrMapper.selectList(any())).thenReturn(List.of(sal));

        // 实际执行 4 天（其中 11-01 有 2 条物理航段，单日只能计 1 次！）-> 4 / 5 = 80.00% -> NORMAL
        FltDynamicLeg l1a = leg(LocalDate.of(2026, 11, 1));
        FltDynamicLeg l1b = leg(LocalDate.of(2026, 11, 1));
        FltDynamicLeg l2 = leg(LocalDate.of(2026, 11, 2));
        FltDynamicLeg l3 = leg(LocalDate.of(2026, 11, 3));
        FltDynamicLeg l4 = leg(LocalDate.of(2026, 11, 4));
        when(dynamicLegMapper.selectList(any())).thenReturn(List.of(l1a, l1b, l2, l3, l4));

        FlightSeasonScrDtos.ExecutionRateQueryRequest req = new FlightSeasonScrDtos.ExecutionRateQueryRequest();
        req.setFlightSession("W26");
        req.setFlightCarrierNo("CK221");
        req.setRateType("INTERNATIONAL");

        FlightSeasonScrDtos.ExecutionRateResultVO res = service.queryExecutionRate(req);
        assertThat(res.totalPlanned()).isEqualTo(5);
        assertThat(res.totalExecuted()).isEqualTo(4);
        assertThat(res.overallRate()).isEqualTo("80.00");
        assertThat(res.complianceLevel()).isEqualTo("NORMAL");
    }

    private FltDynamicLeg leg(LocalDate d) {
        FltDynamicLeg l = new FltDynamicLeg();
        l.setCarrierCode("CK");
        l.setFlightNo("221");
        l.setFlightDate(d);
        l.setFlightStatus("NORMAL");
        return l;
    }
}
