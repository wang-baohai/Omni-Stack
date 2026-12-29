package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcFlightCost;

import java.time.LocalDate;
import java.util.List;

/**
 * 航班变动成本与运价概览服务接口。
 *
 * @author Omni-Stack Team
 */
public interface PrcFlightCostService {

    /** 分页查询航班成本列表（含 1 位展示字段与 4 位编辑字段） */
    PageResult<PricingDtos.FlightCostItemVO> pageCosts(int pageNum, int pageSize,
                                                       LocalDate startDate, LocalDate endDate,
                                                       String carrierCode, String flightNo);

    /** 查询航班成本列表 */
    List<PrcFlightCost> listCosts(LocalDate startDate, LocalDate endDate, String carrierCode, String flightNo);

    /** 保存航班成本 */
    PrcFlightCost saveCost(Long id, PricingDtos.FlightCostSaveRequest request);

    /** 删除航班成本 */
    void deleteCost(Long id);

    /** 按自然键查询航班成本（金额四舍五入保留 1 位小数） */
    PricingDtos.FlightCostVO queryCost(String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode);

    /** 获取运价服务概览统计 */
    PricingDtos.PricingOverviewVO getOverview();
}
