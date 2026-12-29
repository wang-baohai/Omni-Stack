package com.omni.booking.service.impl;

import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 无转有预检与批量容忍隔离单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingAllocateServiceImplTest {

    @Mock private BkgReservationMapper reservationMapper;
    @Mock private BookingConfigFlagService flagService;
    @Mock private PricingInternalClient pricingClient;
    @Mock private BookingAllocateTxService allocateTxService;

    @InjectMocks
    private BookingAllocateServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void preCheckShouldReturnRowErrorForInvalidMod7WithoutThrowing() {
        BkgReservation parent = new BkgReservation();
        parent.setId(10L);
        parent.setDi("I");
        parent.setOwnParticipantCode("AGT001");
        when(reservationMapper.selectById(10L)).thenReturn(parent);
        when(flagService.isEnabled(BookingSpaceDtos.FLAG_TICKET_SKIP)).thenReturn(true);

        BookingWorkbenchDtos.AllocateItemRequest bad = item("112", "10000011", "100.000", "0.500");
        BookingWorkbenchDtos.AllocateItemRequest ok = item("112", "10000012", "100.000", "0.500");

        BookingWorkbenchDtos.BatchAllocateRequest req = new BookingWorkbenchDtos.BatchAllocateRequest();
        req.setParentResId(10L);
        req.setItems(List.of(bad, ok));

        List<BookingWorkbenchDtos.AllocateRowResult> res = service.preCheck(req);
        assertThat(res).hasSize(2);
        assertThat(res.get(0).success()).isFalse();
        assertThat(res.get(0).errMsg()).contains("Mod7");
        assertThat(res.get(1).success()).isTrue();
    }

    @Test
    void batchAllocateShouldIsolateFailedRowIntoErrorAllocates() {
        BookingWorkbenchDtos.AllocateItemRequest okItem = item("112", "10000012", "100.000", "0.500");
        BookingWorkbenchDtos.AllocateItemRequest failItem = item("112", "10000023", "100.000", "0.500");
        BookingWorkbenchDtos.BatchAllocateRequest req = new BookingWorkbenchDtos.BatchAllocateRequest();
        req.setParentResId(10L);
        req.setItems(List.of(okItem, failItem));

        when(allocateTxService.allocateOneRequiresNew(eq(10L), eq(okItem), eq(false)))
                .thenReturn(new BookingWorkbenchDtos.AllocateRowResult("112", "10000012", true, 201L, "SS", null));
        when(allocateTxService.allocateOneRequiresNew(eq(10L), eq(failItem), eq(false)))
                .thenThrow(new BusinessException(409, "运单号已存在"));

        BookingWorkbenchDtos.BatchAllocateResponse resp = service.batchAllocate(req, false);
        assertThat(resp.successCount()).isEqualTo(1);
        assertThat(resp.failureCount()).isEqualTo(1);
        assertThat(resp.errorAllocates().getFirst().errMsg()).contains("已存在");
    }

    private BookingWorkbenchDtos.AllocateItemRequest item(String prefix, String awbNo, String w, String v) {
        BookingWorkbenchDtos.AllocateItemRequest i = new BookingWorkbenchDtos.AllocateItemRequest();
        i.setAwbPrefix(prefix);
        i.setAwbNo(awbNo);
        i.setPieces(2);
        i.setWeight(new BigDecimal(w));
        i.setChargeWeight(new BigDecimal(w));
        i.setVolume(new BigDecimal(v));
        return i;
    }
}
