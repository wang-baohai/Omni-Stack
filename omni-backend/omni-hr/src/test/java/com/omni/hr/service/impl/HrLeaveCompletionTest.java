package com.omni.hr.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.HrLeaveApprovalIntent;
import com.omni.hr.client.AuthInternalClient;
import com.omni.hr.client.HrWorkflowClient;
import com.omni.hr.consumer.HrWorkflowConsumer;
import com.omni.hr.entity.HrLeaveBalance;
import com.omni.hr.entity.HrLeaveRequest;
import com.omni.hr.mapper.HrAccountMappingMapper;
import com.omni.hr.mapper.HrAttendanceMapper;
import com.omni.hr.mapper.HrEmployeeMapper;
import com.omni.hr.mapper.HrEmploymentMapper;
import com.omni.hr.mapper.HrLeaveBalanceMapper;
import com.omni.hr.mapper.HrLeaveRequestMapper;
import com.omni.hr.mapper.HrPayrollBatchMapper;
import com.omni.hr.service.HrPayrollHandoffService;
import com.omni.hr.service.PayrollInputService;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 验证原流程回执与休假扣减的边界。 */
class HrLeaveCompletionTest {

    private final HrLeaveRequestMapper requests = mock(HrLeaveRequestMapper.class);
    private final HrLeaveBalanceMapper balances = mock(HrLeaveBalanceMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private final HrServiceImpl hr = new HrServiceImpl(mock(HrEmployeeMapper.class), mock(HrEmploymentMapper.class),
            mock(HrAccountMappingMapper.class), mock(HrAttendanceMapper.class), requests, balances,
            mock(HrPayrollBatchMapper.class), mock(AuthInternalClient.class), mock(HrWorkflowClient.class),
            mock(HrPayrollHandoffService.class), mock(PayrollInputService.class), json, mock(PlatformTransactionManager.class));
    private final HrWorkflowConsumer consumer = new HrWorkflowConsumer(hr, json);

    @Test
    void existingApprovalCanBeReplayedWithoutDeductingAgain() {
        HrLeaveRequest leave = submittedLeave();
        HrLeaveBalance balance = new HrLeaveBalance();
        balance.setTotalDays(new BigDecimal("10.00"));
        balance.setUsedDays(new BigDecimal("0.00"));
        when(balances.selectOne(any())).thenReturn(balance);
        when(balances.updateById(balance)).thenReturn(1);
        when(requests.updateById(leave)).thenReturn(1);

        Message<Map<String, Object>> event = approval("omni-workflow", "old-procurement-instance");
        consumer.hrWorkflowFunction().accept(event);
        consumer.hrWorkflowFunction().accept(event);

        verify(balances).updateById(balance);
        verify(requests).updateById(leave);
        assertEquals(new BigDecimal("2.00"), balance.getUsedDays());
        assertEquals("APPROVED", leave.getStatus());
    }

    @Test
    void anotherInstanceCannotApproveTheOriginalLeave() {
        HrLeaveRequest leave = submittedLeave();

        assertThrows(BusinessException.class, () -> consumer.hrWorkflowFunction()
                .accept(approval("omni-workflow", "unrelated-instance")));

        verifyNoInteractions(balances);
        assertEquals("SUBMITTED", leave.getStatus());
    }

    @Test
    void foreignProducerCannotReachThePersistentState() {
        assertThrows(IllegalArgumentException.class, () -> consumer.hrWorkflowFunction()
                .accept(approval("other-service", "old-procurement-instance")));

        verifyNoInteractions(requests, balances);
    }

    @Test
    void dedicatedReceiptCanRecoverAnUnacknowledgedStartWithTheOriginalSnapshot() {
        HrLeaveRequest leave = submittedLeave();
        leave.setApprovalRef(null);
        leave.setApprovalModelVersionId(7L);
        leave.setApprovalApplicantUserId(14L);
        leave.setApprovalOrganizationId(100L);
        leave.setApprovalEmployeeUserId(14L);
        leave.setApprovalLegalEntityCode("LE-PILOT-01");
        HrLeaveBalance balance = new HrLeaveBalance();
        balance.setTotalDays(new BigDecimal("10.00"));
        balance.setUsedDays(BigDecimal.ZERO);
        when(balances.selectOne(any())).thenReturn(balance);
        when(balances.updateById(balance)).thenReturn(1);
        when(requests.updateById(leave)).thenReturn(1);

        Map<String, Object> event = new HashMap<>(approval("omni-workflow", "dedicated-instance").getPayload());
        String hash = new HrLeaveApprovalIntent(100L, 14L, null, "LE-PILOT-01").checkedHash("HR_LEAVE", "101");
        event.put("leaveApproval", new HrLeaveApprovalIntent.Receipt("HR-LEAVE-101", 8L, 14L, 15L, hash));
        assertThrows(BusinessException.class, () -> consumer.hrWorkflowFunction().accept(MessageBuilder.withPayload(event).build()));
        verifyNoInteractions(balances);

        event.put("leaveApproval", new HrLeaveApprovalIntent.Receipt("HR-LEAVE-101", 7L, 14L, 15L, hash));
        consumer.hrWorkflowFunction().accept(MessageBuilder.withPayload(event).build());
        assertEquals("dedicated-instance", leave.getApprovalRef());
        assertEquals(15L, leave.getApprovalDecisionUserId());
        assertEquals(new BigDecimal("2.00"), balance.getUsedDays());
    }

    private HrLeaveRequest submittedLeave() {
        HrLeaveRequest leave = new HrLeaveRequest();
        leave.setId(101L);
        leave.setTenantId(1L);
        leave.setEmployeeId(102L);
        leave.setStatus("SUBMITTED");
        leave.setLeaveType("ANNUAL");
        leave.setApprovalRef("old-procurement-instance");
        leave.setStartDate(LocalDate.of(2026, 11, 21));
        leave.setDays(new BigDecimal("2.00"));
        when(requests.selectOne(any())).thenReturn(leave);
        return leave;
    }

    private static Message<Map<String, Object>> approval(String producer, String processId) {
        return MessageBuilder.withPayload(Map.<String, Object>of(
                "eventId", "leave-approval-event", "eventType", "workflow.process.completed.v1", "tenantId", "1",
                "producer", producer, "businessType", "HR_LEAVE", "businessKey", "101",
                "processInstanceId", processId, "result", "APPROVED")).build();
    }
}
