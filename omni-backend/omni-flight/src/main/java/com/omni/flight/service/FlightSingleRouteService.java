package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltSingleRoute;

import java.time.LocalDate;

/**
 * O&amp;D 单航线直达运力覆盖索引服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightSingleRouteService {

    /** 分页查询 O&amp;D 单航线覆盖索引 */
    PageResult<FltSingleRoute> pageRoutes(int pageNum, int pageSize, String depAirportCode,
                                          String arrAirportCode, String di);

    /** 从未来有效物理航段增量刷新 O&amp;D 单航线覆盖索引并清理过期记录 */
    FlightSsotDtos.SingleRouteRefreshResult refreshFromDynamics(LocalDate fromDate, LocalDate toDate);
}
