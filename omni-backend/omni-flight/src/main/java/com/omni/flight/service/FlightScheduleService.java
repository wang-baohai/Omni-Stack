package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltScheduleLog;

import java.util.List;

/**
 * 数据驱动班期计划服务接口（支持 OWN / SPA / RFS 班期维护、冲突检测与批量展开生成动态航班）。
 *
 * @author Omni-Stack Team
 */
public interface FlightScheduleService {

    /** 分页查询班期计划 */
    PageResult<FlightSsotDtos.ScheduleVO> pageSchedules(int pageNum, int pageSize,
                                                        String schType, String carrierCode,
                                                        String flightNo, Integer valid);

    /** 查询班期详情（含航段明细） */
    FlightSsotDtos.ScheduleVO getSchedule(Long id);

    /** 新增或更新班期计划（含日期×周班期冲突校验与航程连续性校验） */
    FlightSsotDtos.ScheduleVO saveSchedule(Long id, FlightSsotDtos.ScheduleSaveRequest request);

    /** 启停班期计划 */
    FlightSsotDtos.ScheduleVO toggleValid(Long id, boolean valid);

    /** 删除班期计划 */
    void deleteSchedule(Long id);

    /** 查询班期操作审计日志 */
    List<FltScheduleLog> listLogs(Long scheduleId);

    /** 按条件批量执行班期展开生成日航班（支持 reconstruct 与人工锁跳过保护） */
    FlightSsotDtos.ScheduleExecuteResult executeSchedules(FlightSsotDtos.ScheduleExecuteRequest request);
}
