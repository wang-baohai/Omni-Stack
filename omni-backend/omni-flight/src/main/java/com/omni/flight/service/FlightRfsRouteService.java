package com.omni.flight.service;

import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltRfsRoute;

import java.time.LocalDate;
import java.util.List;

/**
 * 卡班二程航线配置服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightRfsRouteService {

    /** 查询 RFS 航线列表 */
    List<FltRfsRoute> listRoutes(String depAirportCode, String arrAirportCode);

    /** 新增或更新 RFS 航线 */
    FltRfsRoute saveRoute(Long id, FlightDtos.RfsRouteSaveRequest request);

    /** 删除 RFS 航线 */
    void deleteRoute(Long id);

    /** 按起降站与日期匹配生效的 RFS 二程航线（未命中返回 null） */
    FlightDtos.RfsRouteVO matchRfsRoute(String depAirportCode, String arrAirportCode, LocalDate flightDate);
}
