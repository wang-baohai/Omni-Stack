package com.omni.flight.service.impl;

import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.service.FlightScheduleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 排班生成器单元测试（WP-01 以新换旧：验证委派至数据驱动班期引擎执行与天数边界收敛）。
 */
@ExtendWith(MockitoExtension.class)
class FlightScheduleGeneratorServiceImplTest {

    @Mock
    private FlightScheduleService flightScheduleService;

    @InjectMocks
    private FlightScheduleGeneratorServiceImpl service;

    @Test
    void generateScheduleShouldDelegateToDataDrivenScheduleEngine() {
        when(flightScheduleService.executeSchedules(any()))
                .thenReturn(new FlightSsotDtos.ScheduleExecuteResult(18, 18, 0, 0, 18, 18, List.of()));

        FlightDtos.GenerateScheduleResult first = service.generateSchedule(LocalDate.of(2026, 6, 1), 2);
        assertThat(first.createdLegs()).isEqualTo(18);
        assertThat(first.skippedLegs()).isZero();
        assertThat(first.createdPayloads()).isEqualTo(18);

        ArgumentCaptor<FlightSsotDtos.ScheduleExecuteRequest> cap =
                ArgumentCaptor.forClass(FlightSsotDtos.ScheduleExecuteRequest.class);
        verify(flightScheduleService).executeSchedules(cap.capture());
        assertThat(cap.getValue().getStartDate()).isEqualTo(LocalDate.of(2026, 6, 1));
        assertThat(cap.getValue().getEndDate()).isEqualTo(LocalDate.of(2026, 6, 2));
        assertThat(cap.getValue().isReconstruct()).isFalse();
    }
}
