package com.omni.booking.service;

import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.common.core.result.PageResult;

import java.time.LocalDate;
import java.util.List;

/**
 * 拉货补运服务接口（含跨板一致性校验、ULD 分组 BULK 置底与按板/按运单级联清理）。
 *
 * @author Omni-Stack Team
 */
public interface PullGoodsService {

    /** 分页查询拉货补运明细 */
    PageResult<BookingDownstreamDtos.PullGoodsItemVO> pagePullGoods(
            int pageNum, int pageSize, String repCarrierCode, String repFlightNo,
            LocalDate repFlightDate, String awbNo);

    /** 按 ULD 板箱分组查询拉货补运记录（BULK 始终置底） */
    List<BookingExecutionDtos.PullGoodsUldGroupVO> listGroupedByUld(
            String depAirportCode, String arrAirportCode, String repCarrierCode, String repFlightNo, LocalDate repFlightDate);

    /** 保存拉货补运记录（支持整板批量校验真实航线与跨非 BULK 板同运单一致性校验） */
    List<BookingDownstreamDtos.PullGoodsItemVO> savePullGoods(BookingDownstreamDtos.SavePullGoodsRequest request);

    /** 删除单条拉货补运明细（若板箱空则自动清理板箱头） */
    void deletePullGoodsItem(Long id);

    /** 按板箱号批量删除补运记录并清理板箱头 */
    int deleteByBoardNo(String boardNo);

    /** 按板箱与运单删除补运记录（板箱无剩余明细时自动删空 ULD 头） */
    int deleteByUldAndAwb(Long uldId, String awbPrefix, String awbNo);
}
