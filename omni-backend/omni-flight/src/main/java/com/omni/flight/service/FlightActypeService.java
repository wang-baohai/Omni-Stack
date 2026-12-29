package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltActype;
import com.omni.flight.entity.FltAirportWorkConfig;

import java.util.List;

/**
 * 机型、货舱、舱门物理约束与机场宵禁时间窗服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightActypeService {

    /** 分页查询机型物理约束 */
    PageResult<FltActype> pageActypes(int pageNum, int pageSize, String keyword, String bodyType);

    /** 查询指定机型的完整物理约束（含货舱、舱门最大宽高与地板承重） */
    FlightSeasonScrDtos.ActypeConstraintVO getConstraintsByCode(String actypeCode);

    /** 新增或更新机型物理约束 */
    FltActype saveActype(Long id, FlightSeasonScrDtos.ActypeSaveRequest request);

    /** 删除机型（级联删除货舱与舱门） */
    void deleteActype(Long id);

    /** 查询指定机型的货舱及舱门列表 */
    List<FlightSeasonScrDtos.ActypeCabinVO> listCabins(Long actypeId);

    /** 保存货舱及舱门（强约束至少 1 个舱门） */
    FlightSeasonScrDtos.ActypeCabinVO saveCabin(Long cabinId, FlightSeasonScrDtos.ActypeCabinSaveRequest request);

    /** 删除货舱（级联删除舱门） */
    void deleteCabin(Long cabinId);

    /** 查询机场宵禁/作业时间窗列表 */
    List<FltAirportWorkConfig> listWorkConfigs(String airportCode);

    /** 保存机场宵禁/作业时间窗 */
    FltAirportWorkConfig saveWorkConfig(Long id, FlightSeasonScrDtos.AirportWorkConfigSaveRequest request);

    /** 删除机场宵禁/作业时间窗 */
    void deleteWorkConfig(Long id);
}
