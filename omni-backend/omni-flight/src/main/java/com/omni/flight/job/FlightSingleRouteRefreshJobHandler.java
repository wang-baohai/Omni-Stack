package com.omni.flight.job;

import com.omni.common.job.SystemJobMeta;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.security.FlightSystemScope;
import com.omni.flight.service.FlightSingleRouteService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * O&amp;D 单航线直达运力覆盖定时刷新 XXL-JOB 处理器。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlightSingleRouteRefreshJobHandler {

    private static final Long DEFAULT_TENANT_ID = 1L;

    private final FlightSingleRouteService singleRouteService;

    /** 每日刷新未来 60 天 O&D 直达承运人/机型覆盖索引并清理过期航线 */
    @XxlJob("flightSingleRouteRefreshHandler")
    @SystemJobMeta(
            name = "O&D单航线直达运力索引刷新",
            description = "每日汇总未来60天物理航段直达承运人与机型覆盖，清理过期索引",
            defaultCron = "0 45 0 * * ?"
    )
    public void refreshSingleRoutes() {
        FlightSsotDtos.SingleRouteRefreshResult res = FlightSystemScope.runAsTenant(
                DEFAULT_TENANT_ID,
                () -> singleRouteService.refreshFromDynamics(LocalDate.now(), LocalDate.now().plusDays(60)));
        XxlJobHelper.log("O&D 单航线索引刷新完成: inserted={}, updated={}, removedExpired={}",
                res.insertedCount(), res.updatedCount(), res.removedExpiredCount());
    }
}
