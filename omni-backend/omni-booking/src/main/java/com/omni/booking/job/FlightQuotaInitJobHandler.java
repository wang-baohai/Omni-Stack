package com.omni.booking.job;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.security.BookingSystemScope;
import com.omni.booking.service.FlightQuotaInitService;
import com.omni.common.job.SystemJobMeta;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;

/**
 * 订舱航班舱位自动初始化 XXL-JOB 系统任务处理器。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlightQuotaInitJobHandler {

    private static final Long DEFAULT_TENANT_ID = 1L;
    private static final int DEFAULT_DAYS = 14;

    private final FlightQuotaInitService flightQuotaInitService;

    /** 每日自动执行未来 14 天航班舱位与销售开关初始化 */
    @XxlJob("bookingFlightQuotaInitHandler")
    @SystemJobMeta(
            name = "订舱航班舱位自动初始化",
            description = "拉取未来14天航班动态，按三重过滤与集合差集幂等初始化航班舱位配额及销售开关",
            defaultCron = "0 0 1 * * ?"
    )
    public void executeAutoInit() {
        String param = XxlJobHelper.getJobParam();
        int days = DEFAULT_DAYS;
        if (StringUtils.hasText(param)) {
            try {
                days = Integer.parseInt(param.trim());
            } catch (NumberFormatException ignored) {
                log.warn("舱位初始化任务参数非数字，使用默认天数 {}: param={}", DEFAULT_DAYS, param);
            }
        }
        int finalDays = days;
        BookingSpaceDtos.FlightInitResult result = BookingSystemScope.runAsSystem(
                DEFAULT_TENANT_ID,
                () -> flightQuotaInitService.runAutoInit(LocalDate.now(), finalDays));
        XxlJobHelper.log("订舱航班舱位初始化完成: batchNo={}, handled={}, created={}, updated={}, ignored={}, failed={}",
                result.batchNo(), result.handledCount(), result.createdCount(),
                result.updatedCount(), result.ignoredCount(), result.failedCount());
    }
}
