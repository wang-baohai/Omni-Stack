package com.omni.booking.service;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.validation.BookingValidationHandler;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;

/**
 * 批舱作业台、5 面板看板、批量批复、12 开关批量改备注、航班转订与结算差异导出服务接口。
 *
 * @author Omni-Stack Team
 */
public interface BookingApproveService {

    /** 并发拉取航班批舱基础汇总看板（3 秒超时降级） */
    BookingWorkbenchDtos.ApproveFlightQuotaSummaryVO getApproveFlightQuota(
            String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode, String arrAirportCode);

    /** 并发拉取航班批舱 5 面板增强看板（含 4 维度泡重比与 4 口径万元收入/变动成本/边际贡献） */
    BookingWorkbenchDtos.ApproveFivePanelVO getApproveFivePanel(
            String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode, String arrAirportCode);

    /** 查询指定航班下待批复/已批复航段列表 */
    List<BookingCoreDtos.SegmentVO> listFlightSegments(
            String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode, String arrAirportCode);

    /** 页面批量批复（容忍模式：逐条 REQUIRES_NEW，失败回填 skipReason） */
    List<BookingWorkbenchDtos.ApproveItemResult> approveBatchTolerant(List<BookingWorkbenchDtos.ApproveSegmentItem> items);

    /** 审批回调批量批复（原子模式：整批同一事务，任一条失败整体回滚） */
    List<BookingWorkbenchDtos.ApproveItemResult> approveBatchAtomic(
            List<BookingWorkbenchDtos.ApproveSegmentItem> items,
            Predicate<BookingValidationHandler> skipRule);

    /** 按 12 个列标记批量增量修改航段备注、特货、板箱与结算信息（含父→子级联） */
    void saveSegmentsRemarks(List<BookingWorkbenchDtos.SegmentRemarkUpdateItem> items,
                             Predicate<BookingValidationHandler> skipRule);

    /** 航班转订（仅首航段固化 accFlightNo/Date，支持父子双向联动与中转复验） */
    BookingWorkbenchDtos.FlightTransferResult transferFlights(BookingWorkbenchDtos.FlightTransferRequest request,
                                                              Predicate<BookingValidationHandler> skipRule);

    /** 查询同航线后续航班收益看板（含拉货补运费用） */
    List<BookingWorkbenchDtos.FlightRevenueItemVO> getFlightRevenue(
            String depAirportCode, String arrAirportCode, LocalDate startDate, int count);

    /** 实时查询指定航班是否已起飞（受 SPC_BOOKING_FLIGHT_DEP_SS 控制） */
    boolean isDeparted(String carrierCode, String flightNo, LocalDate flightDate,
                       String depAirportCode, String arrAirportCode);

    /** 导出航班申请板箱与结算板箱差异明细 CSV */
    byte[] exportBlnDiffCsv(String carrierCode, String flightNo, LocalDate flightDate,
                            String depAirportCode, String arrAirportCode);
}
