package com.omni.flight.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.entity.FltAirportShareConfig;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltAirportShareConfigMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 机场与共享航站服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FlightAirportServiceImplTest {

    @Mock
    private FltAirportMapper airportMapper;

    @Mock
    private FltAirportShareConfigMapper shareConfigMapper;

    @InjectMocks
    private FlightAirportServiceImpl service;

    @Test
    void isInternationalShouldDistinguishDomesticAndInternationalRoutes() {
        FltAirport pvg = airport("PVG", "CN", "D", 120, 168, 336);
        FltAirport pek = airport("PEK", "CN", "D", 120, 168, 336);
        FltAirport lax = airport("LAX", "US", "I", 120, 168, 336);

        when(airportMapper.selectOne(any())).thenReturn(pvg, pek);
        assertThat(service.isInternational("pvg", "pek")).isFalse();

        when(airportMapper.selectOne(any())).thenReturn(pvg, lax);
        assertThat(service.isInternational("PVG", "LAX")).isTrue();
    }

    @Test
    void getByCodeShouldThrow400WhenAirportMissing() {
        when(airportMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.getByCode("XYZ"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("机场未配置");
    }

    @Test
    void resolveReplaceAirportAndSaleHoursShouldRespectConfig() {
        FltAirportShareConfig cfg = new FltAirportShareConfig();
        cfg.setAirportCode("SHA");
        cfg.setReplaceAirportCode("PVG");
        cfg.setStatus("NORMAL");
        when(shareConfigMapper.selectOne(any())).thenReturn(cfg);

        assertThat(service.resolveReplaceAirport("sha")).isEqualTo("PVG");

        FltAirport pvg = airport("PVG", "CN", "D", 120, 168, 336);
        when(airportMapper.selectOne(any())).thenReturn(pvg);
        assertThat(service.resolveMaxSaleHours("PVG", false, false)).isEqualTo(120);
        assertThat(service.resolveMaxSaleHours("PVG", true, false)).isEqualTo(168);
        assertThat(service.resolveMaxSaleHours("PVG", false, true)).isEqualTo(336);
    }

    private FltAirport airport(String code, String country, String di,
                               int originHours, int transferHours, int interHours) {
        FltAirport a = new FltAirport();
        a.setAirportCode(code);
        a.setAirportName(code);
        a.setCityCode(code);
        a.setCountryCode(country);
        a.setDi(di);
        a.setMeasUnit("CM");
        a.setOriginSaleHours(originHours);
        a.setTransferSaleHours(transferHours);
        a.setInterSaleHours(interHours);
        a.setStatus("NORMAL");
        return a;
    }
}
