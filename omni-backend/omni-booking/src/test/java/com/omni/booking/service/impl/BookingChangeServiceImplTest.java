package com.omni.booking.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgChangeDetail;
import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgChangeDetailMapper;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-07 订舱变更策略、混合拆分、在审互斥与开关路由单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingChangeServiceImplTest {

    @Mock
    private BkgReservationMapper reservationMapper;
    @Mock
    private BkgSegmentMapper segmentMapper;
    @Mock
    private BkgChangeRequestMapper changeRequestMapper;
    @Mock
    private BkgChangeDetailMapper changeDetailMapper;
    @Mock
    private BookingConfigFlagService configFlagService;
    @Mock
    private BookingApproveService approveService;
    @Mock
    private BookingWorkflowCoordinator workflowCoordinator;
    @Mock
    private BookingChangeFailureRecorder failureRecorder;

    private BookingChangeServiceImpl service;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(10L, 1L, "ops"));
        service = new BookingChangeServiceImpl(
                reservationMapper, segmentMapper, changeRequestMapper, changeDetailMapper,
                configFlagService, approveService, workflowCoordinator, failureRecorder,
                new BookingChangeTxRunner(), objectMapper);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void flightEditPureQuantityShouldCreateOnlyDirectAgreedWithoutWorkflow() {
        BkgReservation res = sampleRes();
        BkgSegment seg = sampleSeg(101L, res.getId(), "SS");
        seg.setCfmPieces(10);
        seg.setAutoConfirm("Y");
        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));
        stubInsertIds();
        when(changeDetailMapper.selectList(any())).thenReturn(List.of());

        BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
        req.setResId(100L);
        req.setChangeType(BookingChangeDtos.TYPE_FLIGHT_EDIT);
        req.setNewPieces(20);
        req.setNewWeight(new BigDecimal("180.500"));

        BookingChangeDtos.SubmitChangeResponse resp = service.submitChange(req);

        assertThat(resp.directAgreedChange()).isNotNull();
        assertThat(resp.directAgreedChange().status()).isEqualTo("AGREED");
        assertThat(resp.approvalChange()).isNull();
        assertThat(res.getPieces()).isEqualTo(20);
        // 关键业务约束：FLIGHT_EDIT 直通改量仅改 req* 并置 autoConfirm=M，严禁覆写已确认 cfm*！
        assertThat(seg.getReqPieces()).isEqualTo(20);
        assertThat(seg.getCfmPieces()).isEqualTo(10);
        assertThat(seg.getAutoConfirm()).isEqualTo("M");
        verify(workflowCoordinator, never()).startWorkflow(any());
    }

    @Test
    void flightEditMixedQuantityAndRemarkShouldSplitDirectAndApproval() {
        BkgReservation res = sampleRes();
        BkgSegment seg = sampleSeg(101L, res.getId(), "SS");
        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));
        when(changeRequestMapper.selectList(any())).thenReturn(List.of());
        when(changeDetailMapper.selectList(any())).thenReturn(List.of());
        stubInsertIds();
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_CHANGE_DIRECT_APPROVE)).thenReturn(false);
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_CHANGE_SKIP_WORKFLOW)).thenReturn(false);
        when(workflowCoordinator.startWorkflow(any())).thenAnswer(inv -> {
            BkgChangeRequest r = inv.getArgument(0);
            r.setStatus("APPROVING");
            r.setWorkflowStartStatus("STARTED");
            r.setProcessInstanceId("PI-9001");
            return r;
        });

        BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
        req.setResId(100L);
        req.setChangeType(BookingChangeDtos.TYPE_FLIGHT_EDIT);
        req.setNewPieces(15);
        req.setNewRemarks("新增温控装机说明");

        BookingChangeDtos.SubmitChangeResponse resp = service.submitChange(req);

        assertThat(resp.directAgreedChange()).isNotNull();
        assertThat(resp.directAgreedChange().status()).isEqualTo("AGREED");
        assertThat(resp.approvalChange()).isNotNull();
        assertThat(resp.approvalChange().status()).isEqualTo("APPROVING");
        assertThat(resp.approvalChange().processInstanceId()).isEqualTo("PI-9001");
        verify(workflowCoordinator).startWorkflow(any());
    }

    @Test
    void flightEditWhitespaceAndReorderedSphcdShouldBeRejectedAsNoOp() {
        BkgReservation res = sampleRes();
        res.setRemarks("NORMAL");
        res.setSphcd("PER,COL");
        BkgSegment seg = sampleSeg(101L, res.getId(), "SS");
        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));

        BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
        req.setResId(100L);
        req.setChangeType(BookingChangeDtos.TYPE_FLIGHT_EDIT);
        req.setNewRemarks("  NORMAL  ");
        req.setNewSphcd("col, per");

        assertThatThrownBy(() -> service.submitChange(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未检测到实际字段变更");
    }

    @Test
    void crossReservationSegmentShouldBeRejected() {
        BkgReservation res = sampleRes();
        BkgSegment seg = sampleSeg(101L, res.getId(), "SS");
        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));

        BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
        req.setResId(100L);
        req.setSegmentIds(List.of(999L));
        req.setChangeType(BookingChangeDtos.TYPE_FLIGHT_UU);

        assertThatThrownBy(() -> service.submitChange(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("禁止跨票变更");
    }

    @Test
    void inFlightConflictShouldThrow409() {
        BkgReservation res = sampleRes();
        BkgSegment seg = sampleSeg(101L, res.getId(), "SS");
        BkgChangeRequest existing = new BkgChangeRequest();
        existing.setId(55L);
        existing.setChangeNo("CHG-EXIST");
        existing.setSegmentId(101L);
        existing.setStatus("APPROVING");

        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));
        when(changeRequestMapper.selectList(any())).thenReturn(List.of(existing));
        when(changeDetailMapper.selectList(any())).thenReturn(List.of());

        BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
        req.setResId(100L);
        req.setChangeType(BookingChangeDtos.TYPE_FLIGHT_UU);

        assertThatThrownBy(() -> service.submitChange(req))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(409);
    }

    @Test
    void directApproveSwitchShouldExecuteImmediatelyAndSkipWorkflow() {
        BkgReservation res = sampleRes();
        BkgSegment seg = sampleSeg(101L, res.getId(), "SS");
        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));
        when(changeRequestMapper.selectList(any())).thenReturn(List.of());
        when(changeDetailMapper.selectList(any())).thenReturn(List.of());
        stubInsertIds();
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_CHANGE_DIRECT_APPROVE)).thenReturn(true);

        BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
        req.setResId(100L);
        req.setChangeType(BookingChangeDtos.TYPE_FLIGHT_UU);
        req.setChangeReason("直连取消");

        BookingChangeDtos.SubmitChangeResponse resp = service.submitChange(req);

        assertThat(resp.directAgreedChange()).isNotNull();
        assertThat(resp.directAgreedChange().status()).isEqualTo("AGREED");
        assertThat(resp.approvalChange()).isNull();
        verify(approveService).approveBatchAtomic(any(), any());
        verify(workflowCoordinator, never()).startWorkflow(any());
    }

    @Test
    void skipWorkflowSwitchShouldStayInApplyingWithoutCallingCoordinator() {
        BkgReservation res = sampleRes();
        BkgSegment seg = sampleSeg(101L, res.getId(), "SS");
        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));
        when(changeRequestMapper.selectList(any())).thenReturn(List.of());
        when(changeDetailMapper.selectList(any())).thenReturn(List.of());
        stubInsertIds();
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_CHANGE_DIRECT_APPROVE)).thenReturn(false);
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_CHANGE_SKIP_WORKFLOW)).thenReturn(true);

        BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
        req.setResId(100L);
        req.setChangeType(BookingChangeDtos.TYPE_SALES_POLICY);
        req.setNewSalesPolicyCode("SP-VIP");

        BookingChangeDtos.SubmitChangeResponse resp = service.submitChange(req);

        assertThat(resp.approvalChange()).isNotNull();
        assertThat(resp.approvalChange().status()).isEqualTo("APPLYING");
        assertThat(resp.approvalChange().segmentId()).isNull();
        verify(workflowCoordinator, never()).startWorkflow(any());
    }

    @Test
    void handleWorkflowCompletedShouldRecordFailureViaRequiresNewWhenExecutionThrows() throws Exception {
        BookingChangeDtos.SubmitChangeRequest snap = new BookingChangeDtos.SubmitChangeRequest();
        snap.setResId(100L);
        snap.setChangeType(BookingChangeDtos.TYPE_FLIGHT_TRANSFER);
        snap.setTargetCarrierCode("CK");
        snap.setTargetFlightNo("221");
        snap.setTargetFlightDate(LocalDate.of(2026, 9, 2));
        snap.setTargetDepAirportCode("PVG");
        snap.setTargetArrAirportCode("LAX");

        BkgChangeRequest change = new BkgChangeRequest();
        change.setId(88L);
        change.setResId(100L);
        change.setStatus("APPROVING");
        change.setWorkflowStartStatus("STARTED");
        change.setRequestSnapshotJson(objectMapper.writeValueAsString(snap));

        BkgReservation res = sampleRes();
        BkgSegment seg = sampleSeg(101L, 100L, "SS");
        when(changeRequestMapper.selectById(88L)).thenReturn(change);
        when(reservationMapper.selectById(100L)).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));
        doThrow(new BusinessException(400, "中转衔接时间不足")).when(approveService).transferFlights(any(), any());

        assertThatThrownBy(() -> service.handleWorkflowCompleted(88L, 1, "APPROVED", "同意"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("中转衔接时间不足");

        verify(failureRecorder).recordFailure(eq(88L), eq("中转衔接时间不足"));
        verify(changeRequestMapper, never()).updateById(any(BkgChangeRequest.class));
    }

    private void stubInsertIds() {
        AtomicLong seq = new AtomicLong(500L);
        doAnswer(inv -> {
            BkgChangeRequest r = inv.getArgument(0);
            r.setId(seq.incrementAndGet());
            return 1;
        }).when(changeRequestMapper).insert(any(BkgChangeRequest.class));
        doAnswer(inv -> {
            BkgChangeDetail d = inv.getArgument(0);
            d.setId(seq.incrementAndGet());
            return 1;
        }).when(changeDetailMapper).insert(any(BkgChangeDetail.class));
    }

    private BkgReservation sampleRes() {
        BkgReservation r = new BkgReservation();
        r.setId(100L);
        r.setTenantId(1L);
        r.setAwbPrefix("112");
        r.setAwbNo("10000012");
        r.setOwnParticipantCode("AGT001");
        r.setSalesPolicyCode("SP-GEN");
        r.setPieces(10);
        r.setWeight(new BigDecimal("100.000"));
        r.setChargeWeight(new BigDecimal("100.000"));
        r.setVolume(new BigDecimal("0.600"));
        r.setDensity("167");
        return r;
    }

    private BkgSegment sampleSeg(Long id, Long resId, String status) {
        BkgSegment s = new BkgSegment();
        s.setId(id);
        s.setTenantId(1L);
        s.setResId(resId);
        s.setCarrierCode("MU");
        s.setFlightNo("587");
        s.setFlightDate(LocalDate.of(2026, 9, 1));
        s.setDepAirportCode("PVG");
        s.setArrAirportCode("LAX");
        s.setSalesPolicyCode("SP-GEN");
        s.setStatus(status);
        return s;
    }
}
