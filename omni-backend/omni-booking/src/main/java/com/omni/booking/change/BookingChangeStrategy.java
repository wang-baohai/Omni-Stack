package com.omni.booking.change;

import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.entity.BkgChangeDetail;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.validation.BookingValidationHandler;

import java.util.List;
import java.util.function.Predicate;

/**
 * 订舱变更四策略统一契约（FLIGHT_UU / FLIGHT_EDIT / FLIGHT_TRANSFER / SALES_POLICY）。
 *
 * @author Omni-Stack Team
 */
public interface BookingChangeStrategy {

    /** 支持的变更类型编码 */
    String changeType();

    /** 是否将变更主单 segment_id 置为 NULL（例如 SALES_POLICY 异构多段变更） */
    default boolean forceNullHeaderSegmentId() {
        return false;
    }

    /** 构建变更字段差异明细列表 */
    List<BkgChangeDetail> buildDetails(Long tenantId, BkgReservation res,
                                       List<BkgSegment> affectedSegs,
                                       BookingChangeDtos.SubmitChangeRequest req);

    /** 执行变更生效动作（直连或审批回调复用） */
    void execute(Long tenantId, BkgReservation res, List<BkgSegment> targetSegs,
                 BookingChangeDtos.SubmitChangeRequest req,
                 Predicate<BookingValidationHandler> skipRule);
}
