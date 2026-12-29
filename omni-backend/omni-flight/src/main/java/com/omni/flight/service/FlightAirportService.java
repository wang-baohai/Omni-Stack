package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.entity.FltAirportShareConfig;

import java.util.List;
import java.util.Map;

/**
 * 机场与航站共享配置服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightAirportService {

    /** 分页查询机场主数据 */
    PageResult<FltAirport> pageAirports(int pageNum, int pageSize, String keyword, String di);

    /** 新增或更新机场主数据 */
    FltAirport saveAirport(Long id, FlightDtos.AirportSaveRequest request);

    /** 删除机场主数据 */
    void deleteAirport(Long id);

    /** 按三字码查询机场视图 */
    FlightDtos.AirportVO getByCode(String airportCode);

    /** 批量按三字码查询机场映射 */
    Map<String, FlightDtos.AirportVO> batchGetByCodes(List<String> airportCodes);

    /** 判定起降机场航线是否属于国际航线 */
    boolean isInternational(String originCode, String destCode);

    /** 解析机场最大开售小时数 */
    int resolveMaxSaleHours(String airportCode, boolean isTransfer, boolean isInternational);

    /** 查询共享航站列表 */
    List<FltAirportShareConfig> listShareConfigs();

    /** 保存共享航站配置 */
    FltAirportShareConfig saveShareConfig(Long id, FlightDtos.ShareConfigSaveRequest request);

    /** 删除共享航站配置 */
    void deleteShareConfig(Long id);

    /** 查询指定航站的共享替换航站三字码（未配置返回 null） */
    String resolveReplaceAirport(String airportCode);
}
