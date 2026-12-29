package com.omni.booking.service.impl;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.WorkflowInternalClient;
import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * WP-07 订舱变更工作流协调器单元测试（启动成功、模型缺失 FAILED、超时保留 PENDING 原键重试、任务资格 403）。
 */
@ExtendWith(MockitoExtension.class)
class BookingWorkflowCoordinatorTest {

    @Mock
    private WorkflowInternalClient workflowInternalClient;
    @Mock
    private BkgChangeRequestMapper changeRequestMapper;

    private BookingWorkflowCoordinator coordinator;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(22L, 1L, "approver"));
        coordinator = new BookingWorkflowCoordinator(workflowInternalClient, changeRequestMapper);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void startWorkflowSuccessShouldTransitionToApprovingAndStarted() {
        BkgChangeRequest change = sampleChange();
        InternalServiceContracts.WorkflowModelVersionDTO model = new InternalServiceContracts.WorkflowModelVersionDTO();
        model.setId(301L);
        when(workflowInternalClient.getCurrentPublishedModelVersion(1L, "BOOKING_CHANGE"))
                .thenReturn(R.ok(model));

        InternalServiceContracts.WorkflowStartResponse started = new InternalServiceContracts.WorkflowStartResponse();
        started.setProcessInstanceId("PI-12345");
        when(workflowInternalClient.start(eq(1L), any())).thenReturn(R.ok(started));

        BkgChangeRequest result = coordinator.startWorkflow(change);

        assertThat(result.getStatus()).isEqualTo("APPROVING");
        assertThat(result.getWorkflowStartStatus()).isEqualTo("STARTED");
        assertThat(result.getProcessInstanceId()).isEqualTo("PI-12345");
        assertThat(result.getWorkflowRequestId()).isEqualTo("bkg-chg-77-a1");
        assertThat(result.getWorkflowBusinessKey()).isEqualTo("77:1");
    }

    @Test
    void missingPublishedModelShouldMarkFailedAndThrow409() {
        BkgChangeRequest change = sampleChange();
        when(workflowInternalClient.getCurrentPublishedModelVersion(1L, "BOOKING_CHANGE"))
                .thenReturn(R.fail(404, "not found"));

        assertThatThrownBy(() -> coordinator.startWorkflow(change))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(409);

        assertThat(change.getWorkflowStartStatus()).isEqualTo("FAILED");
    }

    @Test
    void networkTimeoutShouldKeepPendingAndReuseSameRequestIdOnRetry() {
        BkgChangeRequest change = sampleChange();
        InternalServiceContracts.WorkflowModelVersionDTO model = new InternalServiceContracts.WorkflowModelVersionDTO();
        model.setId(301L);
        when(workflowInternalClient.getCurrentPublishedModelVersion(1L, "BOOKING_CHANGE"))
                .thenReturn(R.ok(model));

        when(workflowInternalClient.start(eq(1L), any())).thenThrow(new RuntimeException("Read timed out"));

        assertThatThrownBy(() -> coordinator.startWorkflow(change))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(503);

        assertThat(change.getWorkflowStartStatus()).isEqualTo("PENDING");
        String firstRequestId = change.getWorkflowRequestId();

        // 重试时必须复用同一个 requestId
        ArgumentCaptor<InternalServiceContracts.WorkflowStartRequest> captor =
                ArgumentCaptor.forClass(InternalServiceContracts.WorkflowStartRequest.class);
        InternalServiceContracts.WorkflowStartResponse okResp = new InternalServiceContracts.WorkflowStartResponse();
        okResp.setProcessInstanceId("PI-RETRY-1");
        when(workflowInternalClient.start(eq(1L), captor.capture())).thenReturn(R.ok(okResp));

        BkgChangeRequest retried = coordinator.startWorkflow(change);
        assertThat(retried.getWorkflowStartStatus()).isEqualTo("STARTED");
        assertThat(captor.getValue().getRequestId()).isEqualTo(firstRequestId);
    }

    @Test
    void validateTaskAssignmentShouldThrow403WhenUnauthorized() {
        BkgChangeRequest change = sampleChange();
        change.setWorkflowBusinessKey("77:1");
        InternalServiceContracts.WorkflowAssignmentResponse resp = new InternalServiceContracts.WorkflowAssignmentResponse();
        resp.setValid(false);
        when(workflowInternalClient.validateAssignment(eq(1L), any())).thenReturn(R.ok(resp));

        assertThatThrownBy(() -> coordinator.validateTaskAssignment(change, "task-1"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(403);
    }

    private BkgChangeRequest sampleChange() {
        BkgChangeRequest c = new BkgChangeRequest();
        c.setId(77L);
        c.setChangeNo("CHG-0077");
        c.setResId(100L);
        c.setChangeType("FLIGHT_EDIT");
        c.setStatus("APPLYING");
        c.setApprovalAttempt(1);
        return c;
    }
}
