package com.omni.flight.service;

import com.omni.flight.dto.FlightSeasonScrDtos;

/**
 * 航季三口径 80% 时刻执行率核算服务接口（DOMESTIC / INTERNATIONAL / TRAFFIC_RIGHT）。
 *
 * @author Omni-Stack Team
 */
public interface FlightExecutionRateService {

    /**
     * 按指定口径核算航季航班总执行率及周一至周日分项执行率（每日至多计 1 次，对照 80% IATA 历史时刻保底红线）。
     *
     * @param request 查询参数
     * @return 执行率核算结果
     */
    FlightSeasonScrDtos.ExecutionRateResultVO queryExecutionRate(FlightSeasonScrDtos.ExecutionRateQueryRequest request);
}
