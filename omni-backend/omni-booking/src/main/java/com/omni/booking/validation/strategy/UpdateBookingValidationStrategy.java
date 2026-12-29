package com.omni.booking.validation.strategy;

import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidationStrategy;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.handler.BookingCrudValidationHandlers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 订舱修改 4 步前置锁 + 12 步公共校验策略。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class UpdateBookingValidationStrategy implements BookingValidationStrategy {

    private final BookingCrudValidationHandlers.UpdateDataPresenceHandler updateDataPresenceHandler;
    private final BookingCrudValidationHandlers.UpdateAwbConsistencyHandler updateAwbConsistencyHandler;
    private final BookingCrudValidationHandlers.UpdateSegmentContainmentHandler updateSegmentContainmentHandler;
    private final BookingCrudValidationHandlers.UpdateConfirmedSegmentLockHandler updateConfirmedSegmentLockHandler;
    private final BookingCrudValidationHandlers.OriginPermissionHandler originPermissionHandler;
    private final BookingCrudValidationHandlers.AwbTicketValidationHandler awbTicketValidationHandler;
    private final BookingCrudValidationHandlers.ParticipantVipHandler participantVipHandler;
    private final BookingCrudValidationHandlers.BupAuthorizationHandler bupAuthorizationHandler;
    private final BookingCrudValidationHandlers.InternationalCargoDescHandler internationalCargoDescHandler;
    private final BookingCrudValidationHandlers.SegmentDuplicateHandler segmentDuplicateHandler;
    private final BookingCrudValidationHandlers.CapacitySumHandler capacitySumHandler;
    private final BookingCrudValidationHandlers.InternationalTransitDimsHandler internationalTransitDimsHandler;
    private final BookingCrudValidationHandlers.FlightSegmentAndEmbargoHandler flightSegmentAndEmbargoHandler;
    private final BookingCrudValidationHandlers.TruckOnlyRejectHandler truckOnlyRejectHandler;
    private final BookingCrudValidationHandlers.SalesPolicyAvailabilityHandler salesPolicyAvailabilityHandler;
    private final BookingCrudValidationHandlers.TransitConnectionHandler transitConnectionHandler;

    @Override
    public ValidationScenario scenario() {
        return ValidationScenario.UPDATE;
    }

    @Override
    public List<BookingValidationHandler> handlers() {
        return List.of(
                updateDataPresenceHandler,
                updateAwbConsistencyHandler,
                updateSegmentContainmentHandler,
                updateConfirmedSegmentLockHandler,
                originPermissionHandler,
                awbTicketValidationHandler,
                participantVipHandler,
                bupAuthorizationHandler,
                internationalCargoDescHandler,
                segmentDuplicateHandler,
                capacitySumHandler,
                internationalTransitDimsHandler,
                flightSegmentAndEmbargoHandler,
                truckOnlyRejectHandler,
                salesPolicyAvailabilityHandler,
                transitConnectionHandler
        );
    }
}
