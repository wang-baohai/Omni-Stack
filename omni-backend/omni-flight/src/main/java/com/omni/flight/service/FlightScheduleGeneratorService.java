package com.omni.flight.service;

import com.omni.flight.dto.FlightDtos;

import java.time.LocalDate;

/**
 * 未来多日仿真排班生成服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightScheduleGeneratorService {

    /**
     * 幂等生成指定起止日期的仿真客货机与 RFS 卡班航段，并同步初始化业载。
     *
     * @param startDate 起始日期（空时默认当天）
     * @param days      生成天数（默认 14 天）
     * @return 生成统计结果
     */
    FlightDtos.GenerateScheduleResult generateSchedule(LocalDate startDate, int days);
}
