package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltDynamicChangeLog;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 航班动态航段与 SSOT 整航班服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightDynamicService {

    /** 分页查询航班动态（兼容原有参数） */
    PageResult<FlightDtos.DynamicLegVO> pageDynamicLegs(int pageNum, int pageSize,
                                                       LocalDate startDate, LocalDate endDate,
                                                       String carrierCode, String flightNo,
                                                       String depAirportCode, String arrAirportCode,
                                                       String flightStatus);

    /** 增强分页查询（支持 EI 进出港视角、物理/逻辑段、宽窄体、运力分类与批量航班号） */
    PageResult<FlightDtos.DynamicLegVO> pageDynamicLegsAdvanced(int pageNum, int pageSize,
                                                               LocalDate startDate, LocalDate endDate,
                                                               String carrierCode, String flightNo,
                                                               String depAirportCode, String arrAirportCode,
                                                               String flightStatus, String ei,
                                                               String legType, String bodyType,
                                                               String flightCategory, List<String> carrierFlightNos);

    /** 按主键查询航班动态 */
    FlightDtos.DynamicLegVO getById(Long legId);

    /** 按自然键查询航班动态 */
    FlightDtos.DynamicLegVO getByKey(String carrierCode, String flightNo, LocalDate flightDate,
                                     String depAirportCode, String arrAirportCode);

    /** 按日期范围查询动态航段列表（供舱位初始化调用） */
    List<FlightDtos.DynamicLegVO> listByDateRange(LocalDate startDate, LocalDate endDate,
                                                  String depAirportCode, String arrAirportCode,
                                                  boolean excludeCancel);

    /** 查询符合时间窗口的有效 RFS 卡班航段列表 */
    List<FlightDtos.DynamicLegVO> listActiveRfsLegs(String depAirportCode, String arrAirportCode,
                                                    LocalDateTime earliestDepTime, LocalDateTime latestDepTime);

    /** 新建单条航班动态航段（同步维护 SSOT 主表与 UTC/LC 转换） */
    FlightDtos.DynamicLegVO createDynamicLeg(FlightDtos.DynamicLegSaveRequest request);

    /** 按整航班保存多段物理航段，并自动按 C(n,2) 展开逻辑经停航段 */
    FlightSsotDtos.DynamicFlightDetailVO upsertFlightWithLegs(FlightSsotDtos.DynamicFlightUpsertRequest request);

    /** 更新航班动态航段并同事务记录字段级变更日志与 Outbox 事件 */
    FlightDtos.DynamicLegVO updateDynamicLeg(Long legId, FlightDtos.DynamicLegSaveRequest request);

    /** 流转航班动态状态（8 态状态机 + 取消恢复 + 字段级变更日志 + Outbox） */
    FlightDtos.DynamicLegVO transitionStatus(Long legId, FlightDtos.DynamicLegStatusRequest request);

    /** 切换人工调度锁定状态 */
    FlightDtos.DynamicLegVO toggleManualLock(Long legId, boolean locked);

    /** 删除航班动态航段 */
    void deleteDynamicLeg(Long legId);

    /** 查询指定航段的字段级变更审计日志 */
    List<FltDynamicChangeLog> listChangeLogs(Long legId);

    /** 获取运力概览统计 */
    FlightDtos.FlightOverviewVO getOverview();
}
