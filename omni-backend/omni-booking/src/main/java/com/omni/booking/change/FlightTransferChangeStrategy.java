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
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;

/** 订舱航班转订变更策略（FLIGHT_TRANSFER，拆分 carrierCode/flightNo/flightDate 精细差异明细）。 */
@Component
@RequiredArgsConstructor
public class FlightTransferChangeStrategy implements BookingChangeStrategy {

    private final BookingApproveService approveService;

    @Override
    public String changeType() {
        return BookingChangeDtos.TYPE_FLIGHT_TRANSFER;
    }

    @Override
    public List<BkgChangeDetail> buildDetails(Long tenantId, BkgReservation res,
                                              List<BkgSegment> affectedSegs,
                                              BookingChangeDtos.SubmitChangeRequest req) {
        List<BkgChangeDetail> list = new ArrayList<>();
        String targetCarrier = req.getTargetCarrierCode() != null
                ? req.getTargetCarrierCode().trim().toUpperCase(Locale.ROOT) : "";
        String targetFlt = req.getTargetFlightNo() != null ? req.getTargetFlightNo().trim() : "";
        String targetDate = req.getTargetFlightDate() != null ? req.getTargetFlightDate().toString() : "";

        for (BkgSegment s : affectedSegs) {
            if (!Objects.equals(s.getCarrierCode(), targetCarrier)) {
                list.add(detail(tenantId, res.getId(), s.getId(), "carrierCode", s.getCarrierCode(), targetCarrier));
            }
            if (!Objects.equals(s.getFlightNo(), targetFlt)) {
                list.add(detail(tenantId, res.getId(), s.getId(), "flightNo", s.getFlightNo(), targetFlt));
            }
            String oldDate = s.getFlightDate() != null ? s.getFlightDate().toString() : "";
            if (!Objects.equals(oldDate, targetDate)) {
                list.add(detail(tenantId, res.getId(), s.getId(), "flightDate", oldDate, targetDate));
            }
        }
        return list;
    }

    @Override
    public void execute(Long tenantId, BkgReservation res, List<BkgSegment> targetSegs,
                        BookingChangeDtos.SubmitChangeRequest req,
                        Predicate<BookingValidationHandler> skipRule) {
        BookingWorkbenchDtos.FlightTransferRequest xfer = new BookingWorkbenchDtos.FlightTransferRequest();
        xfer.setSegmentIds(targetSegs.stream().map(BkgSegment::getId).toList());
        xfer.setTargetCarrierCode(req.getTargetCarrierCode());
        xfer.setTargetFlightNo(req.getTargetFlightNo());
        xfer.setTargetFlightDate(req.getTargetFlightDate());
        xfer.setTargetDepAirportCode(req.getTargetDepAirportCode());
        xfer.setTargetArrAirportCode(req.getTargetArrAirportCode());
        xfer.setReason(req.getChangeReason());
        approveService.transferFlights(xfer, skipRule);
    }

    private BkgChangeDetail detail(Long tenantId, Long resId, Long segId, String field, String oldVal, String newVal) {
        BkgChangeDetail d = new BkgChangeDetail();
        d.setTenantId(tenantId);
        d.setResId(resId);
        d.setSegmentId(segId);
        d.setFieldName(field);
        d.setOldValue(oldVal);
        d.setNewValue(newVal);
        return d;
    }
}
