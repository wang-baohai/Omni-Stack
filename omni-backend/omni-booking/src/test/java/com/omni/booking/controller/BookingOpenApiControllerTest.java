package com.omni.booking.controller;

import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.service.BookingAllocateService;
import com.omni.booking.service.BookingService;
import com.omni.booking.service.RouteAvailabilityService;
import com.omni.common.core.result.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WP-08 Step 8.4 开放平台 OpenAPI 控制器参数校验单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingOpenApiControllerTest {

    @Mock private BkgReservationMapper reservationMapper;
    @Mock private BookingService bookingService;
    @Mock private BookingAllocateService allocateService;
    @Mock private RouteAvailabilityService routeAvailabilityService;

    private BookingOpenApiController controller;

    @BeforeEach
    void setUp() {
        controller = new BookingOpenApiController(
                reservationMapper, bookingService, allocateService, routeAvailabilityService);
    }

    @Test
    void listWithDateSpanOver30DaysShouldThrow400() {
        BookingDownstreamDtos.OpenApiListRequest req = new BookingDownstreamDtos.OpenApiListRequest();
        req.setStartDate(LocalDate.of(2026, 9, 1));
        req.setEndDate(LocalDate.of(2026, 10, 5));

        assertThatThrownBy(() -> controller.list(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不得超过 30 天");
    }

    @Test
    void listWithEndDateBeforeStartDateShouldThrow400() {
        BookingDownstreamDtos.OpenApiListRequest req = new BookingDownstreamDtos.OpenApiListRequest();
        req.setStartDate(LocalDate.of(2026, 9, 10));
        req.setEndDate(LocalDate.of(2026, 9, 1));

        assertThatThrownBy(() -> controller.list(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("结束日期不可早于开始日期");
    }
}
