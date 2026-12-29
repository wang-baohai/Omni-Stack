package com.omni.booking.validation.strategy;

import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidationStrategy;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.handler.BookingCrudValidationHandlers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 订舱删除 2 步校验策略。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class DeleteBookingValidationStrategy implements BookingValidationStrategy {

    private final BookingCrudValidationHandlers.DeleteDataPresenceHandler deleteDataPresenceHandler;
    private final BookingCrudValidationHandlers.DeleteConfirmedSegmentHandler deleteConfirmedSegmentHandler;

    @Override
    public ValidationScenario scenario() {
        return ValidationScenario.DELETE;
    }

    @Override
    public List<BookingValidationHandler> handlers() {
        return List.of(deleteDataPresenceHandler, deleteConfirmedSegmentHandler);
    }
}
