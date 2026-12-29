package com.omni.flight.service.impl;

import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltAircraftPayloadTemplate;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltPayload;
import com.omni.flight.mapper.FltAircraftPayloadTemplateMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltPayloadMapper;
import com.omni.flight.service.FlightAirportService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 航班业载三级回退优先级单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FlightPayloadServiceImplTest {

    @Mock
    private FltPayloadMapper payloadMapper;
    @Mock
    private FltDynamicLegMapper dynamicLegMapper;
    @Mock
    private FltAircraftPayloadTemplateMapper templateMapper;
    @Mock
    private FlightAirportService airportService;

    @InjectMocks
    private FlightPayloadServiceImpl service;

    @Test
    void resolvePayloadShouldFollowThreeLevelFallbackAndAutoVolume() {
        FltDynamicLeg shaLeg = new FltDynamicLeg();
        shaLeg.setId(100L);
        shaLeg.setCarrierCode("MU");
        shaLeg.setFlightNo("5102");
        shaLeg.setFlightDate(LocalDate.of(2026, 5, 1));
        shaLeg.setDepAirportCode("SHA");
        shaLeg.setArrAirportCode("PEK");
        shaLeg.setActype("A333");

        // 1. 精确命中航班业载
        FltPayload direct = new FltPayload();
        direct.setDynamicLegId(100L);
        direct.setMaxWeight(new BigDecimal("10000"));
        direct.setMaxVolume(BigDecimal.ZERO); // 触发 0.006 兜底换算 => 60.000
        direct.setSourceType("PAYLOAD_INFO");
        when(dynamicLegMapper.selectById(100L)).thenReturn(shaLeg);
        when(payloadMapper.selectOne(any())).thenReturn(direct);

        FlightDtos.PayloadResolveVO level1 = service.resolvePayload(100L);
        assertThat(level1.sourceType()).isEqualTo("PAYLOAD_INFO");
        assertThat(level1.maxWeight()).isEqualTo("10000.000");
        assertThat(level1.maxVolume()).isEqualTo("60.000");

        // 2. 共享航站回退 SHA -> PVG
        FltDynamicLeg pvgPeer = new FltDynamicLeg();
        pvgPeer.setId(101L);
        FltPayload peerPayload = new FltPayload();
        peerPayload.setDynamicLegId(101L);
        peerPayload.setMaxWeight(new BigDecimal("15000"));
        peerPayload.setMaxVolume(new BigDecimal("90"));
        when(airportService.resolveReplaceAirport("SHA")).thenReturn("PVG");
        when(dynamicLegMapper.selectOne(any())).thenReturn(pvgPeer);
        when(payloadMapper.selectOne(any())).thenReturn(null, peerPayload);

        FlightDtos.PayloadResolveVO level2 = service.resolvePayload(100L);
        assertThat(level2.sourceType()).isEqualTo("SHARED_AIRPORT");
        assertThat(level2.maxWeight()).isEqualTo("15000.000");

        // 3. 机型模板回退
        FltAircraftPayloadTemplate tpl = new FltAircraftPayloadTemplate();
        tpl.setDefaultMaxWeight(new BigDecimal("16000"));
        tpl.setDefaultMaxVolume(new BigDecimal("96"));
        when(dynamicLegMapper.selectOne(any())).thenReturn(null);
        when(payloadMapper.selectOne(any())).thenReturn(null);
        when(templateMapper.selectOne(any())).thenReturn(tpl);

        FlightDtos.PayloadResolveVO level3 = service.resolvePayload(100L);
        assertThat(level3.sourceType()).isEqualTo("TEMPLATE");
        assertThat(level3.maxWeight()).isEqualTo("16000.000");
        assertThat(level3.maxVolume()).isEqualTo("96.000");
    }
}
