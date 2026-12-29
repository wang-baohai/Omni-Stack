package com.omni.booking.service;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.common.core.result.PageResult;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 订舱主聚合根 CRUD 与核心生命周期服务接口。
 *
 * @author Omni-Stack Team
 */
public interface BookingService {

    /** 分页查询订舱主表（受 DataScope 数据权限过滤） */
    PageResult<BookingCoreDtos.ReservationVO> pageReservations(int pageNum, int pageSize,
                                                               String keyword, String origin, String dest,
                                                               String awbNo, String ownParticipantCode);

    /** 查询单票订舱聚合详情（含航段与附件） */
    BookingCoreDtos.ReservationVO getDetail(Long resId);

    /** 创建订舱（12 步校验 → 落库 → 自动批复 → 二程 RFS 补订 → RFS 附件强校验 → 历史 + Outbox） */
    BookingCoreDtos.ReservationVO create(BookingCoreDtos.BookingSaveRequest request, boolean portalMode);

    /** 修改订舱（4 步前置锁 + 11 步校验 → 清运价 → 更新 → 自动批复 → 二程补订 → RFS 强校验 → Outbox） */
    BookingCoreDtos.ReservationVO update(Long resId, BookingCoreDtos.BookingSaveRequest request, boolean portalMode);

    /** 删除订舱（2 步校验 → 逻辑删主表/航段/级联删附件 → 历史 + Outbox） */
    void delete(Long resId);

    /** 创建前预检（按起降站自动推断 DI 与默认计量单位） */
    Map<String, Object> preCreate(String origin, String dest);

    /** 查询指定航线航班时刻清单 */
    List<Map<String, Object>> getFlightTimes(String depAirportCode, String arrAirportCode, LocalDate flightDate);

    /** 修改预估拉货重量（父段按比例级联至已确认 SS 子段） */
    void updateEstPullWeight(BookingCoreDtos.EstPullWeightRequest request);

    /** 构造订舱视图（供子服务与门户复用） */
    BookingCoreDtos.ReservationVO toReservationVO(BkgReservation res);
}
