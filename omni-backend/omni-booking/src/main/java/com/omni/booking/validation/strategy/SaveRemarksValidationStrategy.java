package com.omni.booking.validation.strategy;

import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidationStrategy;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.handler.BookingWorkbenchValidationHandlers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 批量改备注 7 步固定校验策略（含特货代码变更重检 BUP 与双层禁运）。 */
@Component
@RequiredArgsConstructor
public class SaveRemarksValidationStrategy implements BookingValidationStrategy {

    private final BookingWorkbenchValidationHandlers.RemarksPermissionHandler permissionHandler;
    private final BookingWorkbenchValidationHandlers.RemarksWithinTwoDaysHandler withinTwoDaysHandler;
    private final BookingWorkbenchValidationHandlers.RemarksPostDepartureDetailHandler postDepartureDetailHandler;
    private final BookingWorkbenchValidationHandlers.RemarksSphcdHandler sphcdHandler;
    private final BookingWorkbenchValidationHandlers.ApproveBupPgaHandler bupPgaHandler;
    private final BookingWorkbenchValidationHandlers.RemarksLimitFlagHandler limitFlagHandler;
    private final BookingWorkbenchValidationHandlers.ApproveShanghaiBlnUldHandler shanghaiBlnUldHandler;

    @Override
    public ValidationScenario scenario() {
        return ValidationScenario.SAVE_REMARKS;
    }

    @Override
    public List<BookingValidationHandler> handlers() {
        return List.of(
                permissionHandler, withinTwoDaysHandler, postDepartureDetailHandler,
                sphcdHandler, bupPgaHandler, limitFlagHandler, shanghaiBlnUldHandler);
    }
}
