package com.omni.booking.validation.strategy;

import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidationStrategy;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.handler.BookingWorkbenchValidationHandlers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 无转有分配 8 步校验策略。 */
@Component
@RequiredArgsConstructor
public class AllocateBookingValidationStrategy implements BookingValidationStrategy {

    private final BookingWorkbenchValidationHandlers.AllocateCoreValidationHandler allocateCoreValidationHandler;

    @Override
    public ValidationScenario scenario() {
        return ValidationScenario.ALLOCATE;
    }

    @Override
    public List<BookingValidationHandler> handlers() {
        return List.of(allocateCoreValidationHandler);
    }
}
