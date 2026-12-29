package com.omni.booking.validation;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 校验引擎精准跳过与起飞守卫单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingValidatorAndGuardTest {

    @Mock
    private BookingConfigFlagService flagService;
    @Mock
    private FlightInternalClient flightClient;

    @Test
    void validatorShouldSkipOnlyMarkedHandlersAndFailFast() {
        List<String> executed = new ArrayList<>();
        BookingValidationHandler permHandler = new TestPermHandler(executed);
        BookingValidationHandler timeHandler = new TestTimeHandler(executed);
        BookingValidationHandler hardHandler = ctx -> executed.add("HARD");

        BookingValidationStrategy strategy = new BookingValidationStrategy() {
            @Override
            public ValidationScenario scenario() {
                return ValidationScenario.APPROVE;
            }

            @Override
            public List<BookingValidationHandler> handlers() {
                return List.of(permHandler, timeHandler, hardHandler);
            }
        };

        BookingValidator validator = new BookingValidator(List.of(strategy));
        BookingValidationContext ctx = BookingValidationContext.builder().tenantId(1L).build();

        // 跳过 TIME 和 PERMISSION，但 HARD 永不跳过
        validator.validate(ValidationScenario.APPROVE, ctx, ValidationSkips.TIME_AND_PERMISSION);
        assertThat(executed).containsExactly("HARD");

        // 不跳过时全部按序执行
        executed.clear();
        validator.validate(ValidationScenario.APPROVE, ctx);
        assertThat(executed).containsExactly("PERM", "TIME", "HARD");
    }

    @Test
    void flightDepartureGuardShouldRespectConfigFlagAndPostDepartureWindows() {
        FlightDepartureGuard guard = new FlightDepartureGuard(flagService, flightClient);
        LocalDate today = LocalDate.now();

        // 开关开启时直接放行，不查动态航班
        when(flagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)).thenReturn(true);
        assertThat(guard.isFlightDeparted(1L, "CK", "221", today, "PVG", "LAX")).isFalse();
        assertThat(guard.isDepartedOverHours(1L, "CK", "221", today, "PVG", "LAX", 24)).isFalse();
        assertThatCode(() -> guard.validatePostDepartureModification(
                1L, "CK", "221", today, "PVG", "LAX", true, true, null)).doesNotThrowAnyException();
        verify(flightClient, never()).getDynamicByKey(any(), any(), any(), any(), any(), any(), any());

        // 开关关闭时按实际起飞时刻严格校验
        when(flagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)).thenReturn(false);
        InternalServiceContracts.DynamicLegDTO dep10hAgo = new InternalServiceContracts.DynamicLegDTO();
        dep10hAgo.setFlightStatus("DEPARTED");
        dep10hAgo.setRealDepTimeLc(LocalDateTime.now().minusHours(10));
        when(flightClient.getDynamicByKey(1L, 1L, "CK", "221", today, "PVG", "LAX")).thenReturn(R.ok(dep10hAgo));

        assertThat(guard.isFlightDeparted(1L, "CK", "221", today, "PVG", "LAX")).isTrue();
        assertThat(guard.isWithinUpdateDays(1L, "CK", "221", today, "PVG", "LAX", 2)).isTrue();
        // 起飞即禁改结算航班
        assertThatThrownBy(() -> guard.validatePostDepartureModification(
                1L, "CK", "221", today, "PVG", "LAX", true, false, "reason"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("结算航班");
        // 起飞 48h 内改板箱必填原因
        assertThatThrownBy(() -> guard.validatePostDepartureModification(
                1L, "CK", "221", today, "PVG", "LAX", false, true, ""))
                .isInstanceOf(BusinessException.class).hasMessageContaining("editSegReason");
        // 填了原因放行
        assertThatCode(() -> guard.validatePostDepartureModification(
                1L, "CK", "221", today, "PVG", "LAX", false, true, "客户临时调板"))
                .doesNotThrowAnyException();
    }

    private static class TestPermHandler implements BookingValidationHandler, PermissionRelatedValidation {
        private final List<String> log;
        TestPermHandler(List<String> log) { this.log = log; }
        @Override public void validate(BookingValidationContext ctx) { log.add("PERM"); }
    }

    private static class TestTimeHandler implements BookingValidationHandler, TimeRelatedValidation {
        private final List<String> log;
        TestTimeHandler(List<String> log) { this.log = log; }
        @Override public void validate(BookingValidationContext ctx) { log.add("TIME"); }
    }
}
