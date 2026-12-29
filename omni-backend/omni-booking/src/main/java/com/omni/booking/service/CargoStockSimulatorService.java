package com.omni.booking.service;

import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.common.core.result.PageResult;

/**
 * 内化货站拉货库存池仿真服务接口。
 *
 * @author Omni-Stack Team
 */
public interface CargoStockSimulatorService {

    /** 分页查询货站拉货库存板箱及其运单明细 */
    PageResult<BookingDownstreamDtos.CargoStockUldVO> pageStockUlds(int pageNum, int pageSize,
                                                                    String depAirportCode, String arrAirportCode,
                                                                    String boardNo);

    /** 手工/仿真录入货站拉货库存板箱与运单明细 */
    BookingDownstreamDtos.CargoStockUldVO createManualStock(BookingDownstreamDtos.CreateCargoStockRequest request);

    /** 从已确认 SS 订舱一键模拟拉货入库 */
    BookingDownstreamDtos.CargoStockUldVO simulatePullFromBooking(
            BookingDownstreamDtos.SimulatePullFromBookingRequest request);
}
