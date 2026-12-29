package com.omni.booking.change;

import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgChangeDetail;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.validation.BookingValidationHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** 订舱退舱变更策略（FLIGHT_UU）。 */
@Component
@RequiredArgsConstructor
public class FlightUuChangeStrategy implements BookingChangeStrategy {

    private final BookingApproveService approveService;

    @Override
    public String changeType() {
        return BookingChangeDtos.TYPE_FLIGHT_UU;
    }

    @Override
    public List<BkgChangeDetail> buildDetails(Long tenantId, BkgReservation res,
                                              List<BkgSegment> affectedSegs,
                                              BookingChangeDtos.SubmitChangeRequest req) {
        List<BkgChangeDetail> list = new ArrayList<>();
        for (BkgSegment s : affectedSegs) {
            if (!"UU".equals(s.getStatus())) {
                BkgChangeDetail d = new BkgChangeDetail();
                d.setTenantId(tenantId);
                d.setResId(res.getId());
                d.setSegmentId(s.getId());
                d.setFieldName("status");
                d.setOldValue(s.getStatus());
                d.setNewValue("UU");
                list.add(d);
            }
        }
        return list;
    }

    @Override
    public void execute(Long tenantId, BkgReservation res, List<BkgSegment> targetSegs,
                        BookingChangeDtos.SubmitChangeRequest req,
                        Predicate<BookingValidationHandler> skipRule) {
        List<BookingWorkbenchDtos.ApproveSegmentItem> items = targetSegs.stream().map(s -> {
            BookingWorkbenchDtos.ApproveSegmentItem item = new BookingWorkbenchDtos.ApproveSegmentItem();
            item.setSegmentId(s.getId());
            item.setTargetStatus("UU");
            item.setSegRemarks(req.getChangeReason());
            return item;
        }).toList();
        approveService.approveBatchAtomic(items, skipRule);
    }
}
