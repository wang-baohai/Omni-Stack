package com.omni.booking.service;

import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.common.core.result.PageResult;

import java.time.LocalDate;

/**
 * 卡车包车调度管理服务接口。
 *
 * @author Omni-Stack Team
 */
public interface TruckService {

    /** 分页查询包车调度单 */
    PageResult<BookingExecutionDtos.TruckVO> pageTrucks(int pageNum, int pageSize,
                                                        String truckNo, String flightNo,
                                                        LocalDate flightDate, String status);

    /** 查询包车调度单详情 */
    BookingExecutionDtos.TruckVO getTruckDetail(Long id);

    /** 保存或更新包车调度单（自动汇总 truckTotal、重建车型明细与关联运单） */
    BookingExecutionDtos.TruckVO saveTruck(Long id, BookingExecutionDtos.TruckSaveRequest req);

    /** 删除包车调度单及明细/运单关联 */
    void deleteTruck(Long id);
}
