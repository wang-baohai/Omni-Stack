package com.omni.booking.service;

import com.omni.booking.dto.BookingDownstreamDtos;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 预配载仿真计算服务接口。
 *
 * @author Omni-Stack Team
 */
public interface PreloadingSimulatorService {

    /** 结合航班业载上限与已规划货重货体计算预配载载重率、体积率、ULD配平建议与超载预警 */
    BookingDownstreamDtos.PreloadingPlanStatusVO evaluate(
            Long tenantId,
            String carrierCode,
            String flightNo,
            LocalDate flightDate,
            String airportCode,
            BigDecimal plannedWeight,
            BigDecimal plannedVolume,
            int uldCount);
}
