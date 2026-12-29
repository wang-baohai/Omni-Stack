package com.omni.flight.job;

import com.omni.common.job.SystemJobMeta;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.security.FlightSystemScope;
import com.omni.flight.service.FlightScheduleGeneratorService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;

/**
 * 航空运力排班自动生成 XXL-JOB 系统任务处理器。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlightScheduleGeneratorJobHandler {

    private static final Long DEFAULT_TENANT_ID = 1L;
    private static final int DEFAULT_DAYS = 14;

    private final FlightScheduleGeneratorService scheduleGeneratorService;

    /**
     * 每日自动幂等生成未来 14 天仿真排班。
     */
    @XxlJob("flightScheduleGenerateHandler")
    @SystemJobMeta(
            name = "航空运力排班自动生成",
            description = "每日自动幂等生成未来14天客货机与RFS卡班动态航段及默认业载",
            defaultCron = "0 30 0 * * ?"
    )
    public void generateDailySchedule() {
        String param = XxlJobHelper.getJobParam();
        int days = DEFAULT_DAYS;
        if (StringUtils.hasText(param)) {
            try {
                days = Integer.parseInt(param.trim());
            } catch (NumberFormatException ignored) {
                log.warn("排班生成任务参数非数字，回退默认天数 {}: param={}", DEFAULT_DAYS, param);
            }
        }
        int finalDays = days;
        FlightDtos.GenerateScheduleResult result = FlightSystemScope.runAsTenant(
                DEFAULT_TENANT_ID,
                () -> scheduleGeneratorService.generateSchedule(LocalDate.now(), finalDays));
        XxlJobHelper.log("航空运力排班生成完成: createdLegs={}, skippedLegs={}, createdPayloads={}",
                result.createdLegs(), result.skippedLegs(), result.createdPayloads());
    }
}
