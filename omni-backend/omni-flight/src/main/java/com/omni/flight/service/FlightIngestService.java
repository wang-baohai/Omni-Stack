package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltIngestLog;

import java.util.List;

/**
 * 外部多源航班报文接入清洗服务接口（FOC / AOC / OTH / PLAN 统一入站幂等管道）。
 *
 * @author Omni-Stack Team
 */
public interface FlightIngestService {

    /** 接收单条外部标准航段并幂等清洗落库 */
    FlightSsotDtos.IngestResultVO ingestSegment(FlightSsotDtos.StandardFlightSegmentDTO segment);

    /** 批量接收外部标准航段 */
    List<FlightSsotDtos.IngestResultVO> ingestBatch(List<FlightSsotDtos.StandardFlightSegmentDTO> segments);

    /** 分页查询外部接入清洗日志 */
    PageResult<FltIngestLog> pageIngestLogs(int pageNum, int pageSize, String sourceSystem, String processStatus);
}
