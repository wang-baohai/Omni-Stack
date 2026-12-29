package com.omni.booking.validation.strategy;

import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidationStrategy;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.handler.BookingWorkbenchValidationHandlers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 批复 8 步固定校验策略。 */
@Component
@RequiredArgsConstructor
public class ApproveBookingValidationStrategy implements BookingValidationStrategy {

    private final BookingWorkbenchValidationHandlers.ApproveExistenceHandler existenceHandler;
    private final BookingWorkbenchValidationHandlers.ApproveFlightNotDepartedHandler notDepartedHandler;
    private final BookingWorkbenchValidationHandlers.ApproveRoutePermissionHandler routePermissionHandler;
    private final BookingWorkbenchValidationHandlers.ApproveParentConfirmedHandler parentConfirmedHandler;
    private final BookingWorkbenchValidationHandlers.ApproveBupPgaHandler bupPgaHandler;
    private final BookingWorkbenchValidationHandlers.ApproveShanghaiBlnUldHandler shanghaiBlnUldHandler;
    private final BookingWorkbenchValidationHandlers.ApproveSalesPolicyOpenHandler salesPolicyOpenHandler;
    private final BookingWorkbenchValidationHandlers.ApproveRfsAttachmentHandler rfsAttachmentHandler;

    @Override
    public ValidationScenario scenario() {
        return ValidationScenario.APPROVE;
    }

    @Override
    public List<BookingValidationHandler> handlers() {
        return List.of(
                existenceHandler, notDepartedHandler, routePermissionHandler,
                parentConfirmedHandler, bupPgaHandler, shanghaiBlnUldHandler,
                salesPolicyOpenHandler, rfsAttachmentHandler);
    }
}
