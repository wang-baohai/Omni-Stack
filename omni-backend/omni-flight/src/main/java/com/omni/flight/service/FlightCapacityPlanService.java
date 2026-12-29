package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltAircraftMaintenance;
import com.omni.flight.entity.FltCapacityAircraft;
import com.omni.flight.entity.FltCapacityIncomeVersion;
import com.omni.flight.entity.FltCapacityPlan;
import com.omni.flight.entity.FltCapacityPlanFlight;
import com.omni.flight.entity.FltCapacityPublishFlight;

import java.time.LocalDate;
import java.util.List;

/**
 * 机队、维修、5 模式周/月网络运力编排计划保存、发布与排班包导出服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightCapacityPlanService {

    /** 查询可编排机队列表 */
    List<FltCapacityAircraft> listAircrafts();

    /** 保存机队配置 */
    FltCapacityAircraft saveAircraft(Long id, FlightPlanningDtos.CapacityAircraftSaveRequest request);

    /** 删除机队配置 */
    void deleteAircraft(Long id);

    /** 查询飞机定检维修计划 */
    List<FltAircraftMaintenance> listMaintenances(String acNo);

    /** 保存定检维修计划 */
    FltAircraftMaintenance saveMaintenance(Long id, FlightPlanningDtos.AircraftMaintenanceSaveRequest request);

    /** 删除定检维修计划 */
    void deleteMaintenance(Long id);

    /** 查询年度收益运力预测版本 */
    List<FltCapacityIncomeVersion> listIncomeVersions(Integer planYear);

    /** 执行 5 模式自动网络运力编排 */
    FlightPlanningDtos.CapacityScheduleResultVO runAutoSchedule(FlightPlanningDtos.CapacityScheduleRequest request);

    /** 交互式拖拽单环校验 */
    FlightPlanningDtos.DragValidateResultVO validateDrag(FlightPlanningDtos.DragValidateRequest request);

    /** 分页查询编排计划主表 */
    PageResult<FltCapacityPlan> pagePlans(int pageNum, int pageSize, String planSeason, String planType);

    /** 查询计划下全部航班明细 */
    List<FltCapacityPlanFlight> listPlanFlights(Long planId);

    /** 保存编排计划草稿（校验 3h 过站/站序连续/航段唯一并落维修快照） */
    FltCapacityPlan savePlanDraft(FlightPlanningDtos.CapacityPlanSaveRequest request);

    /** 发布编排计划（版本递增 + diff 生成 TIME/RECOVER/CANCEL + 持久 flight_id_wb + Outbox + 动态同步） */
    FlightPlanningDtos.CapacityPlanPublishResultVO publishPlan(Long planId, boolean syncToDynamics);

    /** 分页查询已发布运力航班明细 */
    PageResult<FltCapacityPublishFlight> pagePublishedFlights(int pageNum, int pageSize,
                                                              LocalDate startDate, LocalDate endDate,
                                                              String flightNo, String adjustType);

    /** 导出排班包 ZIP（包含 BJ 时刻表、UTC 时刻表、飞机衔接明细 3 份文件） */
    byte[] exportPlanZip(Long planId);
}
