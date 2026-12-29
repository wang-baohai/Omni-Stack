package com.omni.booking.validation.strategy;

import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidationStrategy;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.handler.BookingWorkbenchValidationHandlers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 航班转订校验策略（中转衔接永不跳过）。 */
@Component
@RequiredArgsConstructor
public class FlightChangeValidationStrategy implements BookingValidationStrategy {

    private final BookingWorkbenchValidationHandlers.ApproveExistenceHandler existenceHandler;
    private final BookingWorkbenchValidationHandlers.FlightChangeTargetExistsHandler targetExistsHandler;
    private final BookingWorkbenchValidationHandlers.FlightChangeNotDepartedHandler notDepartedHandler;
    private final BookingWorkbenchValidationHandlers.ApproveRoutePermissionHandler routePermissionHandler;
    private final BookingWorkbenchValidationHandlers.FlightChangeRouteAndDiffHandler routeAndDiffHandler;
    private final BookingWorkbenchValidationHandlers.FlightChangeTransitHandler transitHandler;

    @Override
    public ValidationScenario scenario() {
        return ValidationScenario.FLIGHT_CHANGE;
    }

    @Override
    public List<BookingValidationHandler> handlers() {
        return List.of(
                existenceHandler, targetExistsHandler, notDepartedHandler,
                routePermissionHandler, routeAndDiffHandler, transitHandler);
    }
}
