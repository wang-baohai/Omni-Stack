package com.omni.booking.validation.strategy;

import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidationStrategy;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.handler.BookingCrudValidationHandlers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 订舱创建 13 步固定顺序校验策略（含代理人-VIP大客户授权校验）。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class CreateBookingValidationStrategy implements BookingValidationStrategy {

    private final BookingCrudValidationHandlers.CreateExistBookingHandler createExistBookingHandler;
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
        return ValidationScenario.CREATE;
    }

    @Override
    public List<BookingValidationHandler> handlers() {
        return List.of(
                createExistBookingHandler,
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
