package com.omni.flight.job;

import com.omni.common.job.SystemJobMeta;
import com.omni.flight.security.FlightSystemScope;
import com.omni.flight.service.FlightSeasonScrService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Month;

/**
 * 航季自动生成与 HDB 历史基准快照 XXL-JOB 处理器。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class FlightSeasonJobHandler {

    private static final Long DEFAULT_TENANT_ID = 1L;

    private final FlightSeasonScrService seasonScrService;

    /** 定期自动生成未来 3 年 IATA 夏秋/冬春航季 */
    @XxlJob("flightSeasonGenerateHandler")
    @SystemJobMeta(
            name = "IATA航季自动生成",
            description = "按3月/10月最后一个周日自动生成未来3年夏秋(S)与冬春(W)航季",
            defaultCron = "0 0 1 1 * ?"
    )
    public void generateSeasons() {
        int created = FlightSystemScope.runAsTenant(DEFAULT_TENANT_ID, () -> seasonScrService.autoGenerateSeasons(3));
        XxlJobHelper.log("IATA 航季自动生成完成: created={}", created);
    }

    /** 按航季节点自动由最新 SAL 确认版本生成 HDB 历史基准库 */
    @XxlJob("flightSeasonHbdAutoGenerateHandler")
    @SystemJobMeta(
            name = "航季HDB历史时刻库自动快照",
            description = "在换季前自动从最新确认SAL版本生成HDB历史基准时刻库",
            defaultCron = "0 0 2 31 1,8 ?"
    )
    public void autoGenerateHbd() {
        LocalDate now = LocalDate.now();
        String session = (now.getMonth().getValue() >= Month.APRIL.getValue()
                && now.getMonth().getValue() <= Month.OCTOBER.getValue() ? "S" : "W")
                + String.format("%02d", now.getYear() % 100);
        int copied = FlightSystemScope.runAsTenant(DEFAULT_TENANT_ID, () -> seasonScrService.autoGenerateHdb(session));
        XxlJobHelper.log("航季 {} HDB 历史基准快照生成完成: count={}", session, copied);
    }
}
