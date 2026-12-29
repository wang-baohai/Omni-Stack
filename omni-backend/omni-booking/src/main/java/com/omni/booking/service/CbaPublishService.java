package com.omni.booking.service;

import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgCbaFlightOperation;
import com.omni.booking.entity.BkgCbaFlightRemarkLog;
import com.omni.common.core.result.PageResult;

import java.time.LocalDate;
import java.util.List;

/**
 * CBA 装机计划全模态（DOM/INT/CHARTER）、双粒度备注日志、操作台账、打印导出与逐航段 FBL/4 发送服务接口。
 *
 * @author Omni-Stack Team
 */
public interface CbaPublishService {

    /** 实时组装并预览航班 CBA 装机计划与预配载状态（无单号仅含 PER/XPS/MLS 或已拆子票入池） */
    BookingDownstreamDtos.CbaPreviewVO previewFlightCba(String carrierCode, String flightNo,
                                                        LocalDate flightDate, String airportCode, String cbaType);

    /** 批量保存订舱航段 CBA 装机优先级 */
    void saveCbaPriorities(List<BookingDownstreamDtos.CbaPriorityItem> items);

    /** 新增或更新 CBA 航班备注（支持 AIRPORT / LEG 双粒度并记录 bkg_cba_flight_remark_log） */
    void saveFlightRemark(BookingDownstreamDtos.CbaFlightRemarkRequest request);

    /** 查询 CBA 备注变更审计日志 */
    List<BkgCbaFlightRemarkLog> listRemarkLogs(String carrierCode, String flightNo, LocalDate flightDate, String origin);

    /** 发布 CBA 装机计划（记录操作台账 PUB + 逐航段生成 FBL/4 跳过无单号 + Outbox 投递） */
    BookingDownstreamDtos.CbaPublishVO publishCba(BookingDownstreamDtos.CbaPublishRequest request);

    /** 重新发送指定 CBA 发布版本的 FBL/4 报文 */
    BookingDownstreamDtos.CbaMsgLogVO resendFbl(Long pubId);

    /** 分页查询 CBA 发布历史 */
    PageResult<BookingDownstreamDtos.CbaPublishVO> pagePublishHistory(int pageNum, int pageSize,
                                                                      String carrierCode, String flightNo,
                                                                      LocalDate flightDate);

    /** 查询指定发布版本的报文发送日志 */
    List<BookingDownstreamDtos.CbaMsgLogVO> listMsgLogs(Long pubId);

    /** 全局分页检索 CBA/FBL 报文发送日志 */
    PageResult<BookingDownstreamDtos.CbaMsgLogVO> pageMsgLogs(int pageNum, int pageSize,
                                                              String carrierCode, String flightNo,
                                                              LocalDate flightDate, String messageType);

    /** 查询 CBA 航班操作台账（PUB/PRT/CRT/SAV/SOR） */
    List<BkgCbaFlightOperation> listOperations(String carrierCode, String flightNo, LocalDate flightDate);

    /** 打印导出 CBA 装机计划 PDF（记录操作台账 PRT） */
    byte[] exportCbaPdf(Long pubId);

    /** 导出 CBA 装机计划明细 CSV（记录操作台账 PRT） */
    byte[] exportCbaCsv(Long pubId);
}
