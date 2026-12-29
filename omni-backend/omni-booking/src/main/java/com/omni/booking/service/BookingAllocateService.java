package com.omni.booking.service;

import com.omni.booking.dto.BookingWorkbenchDtos;

import java.util.List;

/**
 * 无转有分配服务接口（预加载汇总 + 112 预校验 + 批量子票分配）。
 *
 * @author Omni-Stack Team
 */
public interface BookingAllocateService {

    /** 预加载父无运单订舱的逐段实时 120% 余量、已拆子票清单与算价预览 */
    BookingWorkbenchDtos.AllocateSummaryVO preAllocates(Long parentResId);

    /** 无转有提交前 112 票证与格式预校验（含对向 DI 探测） */
    List<BookingWorkbenchDtos.AllocateRowResult> preCheck(BookingWorkbenchDtos.BatchAllocateRequest request);

    /** 批量执行无转有分配（每行独立 REQUIRES_NEW 事务容忍单行失败） */
    BookingWorkbenchDtos.BatchAllocateResponse batchAllocate(
            BookingWorkbenchDtos.BatchAllocateRequest request, boolean portalMode);
}
