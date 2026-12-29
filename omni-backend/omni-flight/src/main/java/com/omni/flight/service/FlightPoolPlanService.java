package com.omni.flight.service;

import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltLoopRoute;
import com.omni.flight.entity.FltSeasonPool;
import com.omni.flight.entity.FltSeasonPoolPlan;

import java.time.LocalDate;
import java.util.List;

/**
 * 航季闭环航线与运力池计划服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightPoolPlanService {

    /** 查询闭环航线列表 */
    List<FltLoopRoute> listLoopRoutes(String flightSession);

    /** 保存闭环航线（强校验 2~6 段且首尾闭环） */
    FltLoopRoute saveLoopRoute(Long id, FlightPlanningDtos.LoopRouteSaveRequest request);

    /** 删除闭环航线 */
    void deleteLoopRoute(Long id);

    /** 复制闭环航线至下一航季 */
    int copyLoopRoutesToSession(String fromSession, String toSession);

    /** 查询航季运力池计划列表 */
    List<FltSeasonPoolPlan> listPoolPlans(String flightSession, String flightCarrierNo);

    /** 保存运力池计划（自动执行航权与国内/国际 SAL 时刻校验，标记告警并展开每日池） */
    FltSeasonPoolPlan savePoolPlan(Long id, FlightPlanningDtos.PoolPlanSaveRequest request);

    /** 删除运力池计划及其展开的每日航段池 */
    void deletePoolPlan(Long id);

    /** 按日期或周班期拆分运力池计划 */
    List<FltSeasonPoolPlan> splitPoolPlan(FlightPlanningDtos.PoolPlanSplitRequest request);

    /** 展开指定航季或单条计划的每日航段池与周统计 */
    int generatePoolForPlan(Long planId);

    /** 按日期范围查询已展开的每日航段池 */
    List<FltSeasonPool> listPoolsByDateRange(String flightSession, LocalDate startDate, LocalDate endDate);
}
