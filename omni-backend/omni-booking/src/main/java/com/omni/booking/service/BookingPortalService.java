package com.omni.booking.service;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.common.core.result.PageResult;

import java.util.List;

/**
 * 代理人门户业务服务接口（全链路强身份覆写与租户/代理隔离）。
 *
 * @author Omni-Stack Team
 */
public interface BookingPortalService {

    /** 查询当前代理人门户权威身份 */
    BookingDownstreamDtos.AgentPortalProfileVO getProfile();

    /** 分页查询本人/本代理订舱 */
    PageResult<BookingCoreDtos.ReservationVO> pageMyReservations(int pageNum, int pageSize,
                                                                 String origin, String dest, String awbNo);

    /** 查询本人/本代理订舱详情 */
    BookingCoreDtos.ReservationVO getMyReservation(Long resId);

    /** 门户创建订舱（强制覆写代理人代码与 bookedFrom=PORTAL，不写入内部 owner_user_id） */
    BookingCoreDtos.ReservationVO createMyReservation(BookingCoreDtos.BookingSaveRequest request);

    /** 门户修改订舱 */
    BookingCoreDtos.ReservationVO updateMyReservation(Long resId, BookingCoreDtos.BookingSaveRequest request);

    /** 门户删除订舱 */
    void deleteMyReservation(Long resId);

    /** 门户无转有预校验 */
    List<BookingWorkbenchDtos.AllocateRowResult> preCheckAllocate(BookingWorkbenchDtos.BatchAllocateRequest request);

    /** 门户无转有批量分配 */
    BookingWorkbenchDtos.BatchAllocateResponse batchAllocate(BookingWorkbenchDtos.BatchAllocateRequest request);

    /** 门户提交订舱变更申请 */
    BookingChangeDtos.SubmitChangeResponse submitChange(BookingChangeDtos.SubmitChangeRequest request);

    /** 查询本代理订舱变更记录 */
    PageResult<BookingChangeDtos.ChangeRequestVO> pageMyChanges(int pageNum, int pageSize, String status);

    /** 门户实时运价试算 */
    InternalServiceContracts.RateCalcResult simulateRate(InternalServiceContracts.RateCalcQuery query);

    /** 查询站内订舱通知 */
    PageResult<BookingDownstreamDtos.PortalNotificationVO> pageNotifications(int pageNum, int pageSize, Boolean unreadOnly);

    /** 标记站内通知为已读 */
    void markNotificationRead(Long notificationId);
}
