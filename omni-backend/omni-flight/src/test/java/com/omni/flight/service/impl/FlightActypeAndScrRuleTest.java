package com.omni.flight.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.mapper.FltActypeCabinDoorMapper;
import com.omni.flight.mapper.FltActypeCabinMapper;
import com.omni.flight.mapper.FltActypeMapper;
import com.omni.flight.mapper.FltAirportWorkConfigMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 机型货舱门物理约束与 SCR 周班期移位单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FlightActypeAndScrRuleTest {

    @Mock private FltActypeMapper actypeMapper;
    @Mock private FltActypeCabinMapper cabinMapper;
    @Mock private FltActypeCabinDoorMapper doorMapper;
    @Mock private FltAirportWorkConfigMapper workConfigMapper;

    @InjectMocks
    private FlightActypeServiceImpl actypeService;

    @Test
    void saveCabinShouldRejectEmptyDoorsList() {
        FlightSeasonScrDtos.ActypeCabinSaveRequest req = new FlightSeasonScrDtos.ActypeCabinSaveRequest();
        req.setActypeId(1L);
        req.setCabinType("MAIN_DECK");
        req.setMaxVolume(new BigDecimal("480.000"));
        req.setMaxPayload(new BigDecimal("82000.000"));
        req.setDoors(List.of());

        assertThatThrownBy(() -> actypeService.saveCabin(null, req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少配置一个舱门");
    }

    @Test
    void shiftFltWeekShouldWrapSundayToMondayCorrectly() {
        assertThat(FlightSeasonScrServiceImpl.shiftFltWeek("137", 1)).isEqualTo("124");
        assertThat(FlightSeasonScrServiceImpl.shiftFltWeek("1", -1)).isEqualTo("7");
        assertThat(FlightSeasonScrServiceImpl.shiftFltWeek("1234567", 2)).isEqualTo("1234567");
    }
}
