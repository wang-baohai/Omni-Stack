package com.omni.flight.service.impl;

import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.service.FlightScheduleGeneratorService;
import com.omni.flight.service.FlightScheduleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * 未来多日排班生成服务实现（WP-01 以新换旧：彻底淘汰硬编码 DEFAULT_PATTERNS，改为由 flt_schedule 数据驱动引擎展开）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightScheduleGeneratorServiceImpl implements FlightScheduleGeneratorService {

    private final FlightScheduleService flightScheduleService;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightDtos.GenerateScheduleResult generateSchedule(LocalDate startDate, int days) {
        LocalDate baseDate = startDate != null ? startDate : LocalDate.now();
        int safeDays = Math.max(1, Math.min(days > 0 ? days : 14, 60));

        FlightSsotDtos.ScheduleExecuteRequest req = new FlightSsotDtos.ScheduleExecuteRequest();
        req.setStartDate(baseDate);
        req.setEndDate(baseDate.plusDays(safeDays - 1L));
        req.setReconstruct(false);

        FlightSsotDtos.ScheduleExecuteResult exec = flightScheduleService.executeSchedules(req);
        log.info("数据驱动排班生成完成: startDate={}, days={}, createdLegs={}, skipped={}, createdPayloads={}",
                baseDate, safeDays, exec.createdLegs(), exec.skipNum(), exec.createdPayloads());
        return new FlightDtos.GenerateScheduleResult(
                baseDate, safeDays, exec.createdLegs(), exec.skipNum(), exec.createdPayloads());
    }
}
