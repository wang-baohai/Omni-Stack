package com.omni.booking.service;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.entity.BkgFlightInitLog;
import com.omni.booking.entity.BkgFlightQuotaLog;
import com.omni.common.core.result.PageResult;

import java.time.LocalDate;
import java.util.List;

/**
 * 航班舱位与销售开关初始化服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightQuotaInitService {

    /** 自动初始化未来 N 天（默认 14 天）航班舱位与销售开关 */
    BookingSpaceDtos.FlightInitResult runAutoInit(LocalDate startDate, int days);

    /** 人工重建指定航班舱位与销售开关 */
    BookingSpaceDtos.FlightInitResult rebuildFlight(BookingSpaceDtos.ManualRebuildFlightRequest request);

    /** 人工重建指定航站日期范围舱位与销售开关 */
    BookingSpaceDtos.FlightInitResult rebuildAirport(BookingSpaceDtos.ManualRebuildAirportRequest request);

    /** 实时消费 omni-flight 航班动态变更事件（CANCEL / ACTYPE_CHANGE / TIME_CHANGE / CREATE） */
    void handleDynamicChangedEvent(BookingSpaceEnhanceDtos.FlightDynamicChangedEvent event);

    /** 查询初始化任务主日志 */
    List<BkgFlightInitLog> listInitLogs(int limit);

    /** 分页查询航段级初始化明细日志（bkg_flight_quota_log） */
    PageResult<BkgFlightQuotaLog> pageQuotaLogs(int pageNum, int pageSize, String batchNo,
                                                String status, LocalDate flightDate);
}
