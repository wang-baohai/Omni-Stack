package com.omni.booking.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.entity.BkgEventInbox;
import com.omni.booking.mapper.BkgEventInboxMapper;
import com.omni.booking.service.BookingChangeService;
import com.omni.booking.service.PresetSpSwitchService;
import com.omni.common.core.result.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-07 工作流完成事件消费者单元测试（BOOKING_CHANGE / SPACE_PRESET_SWITCH 路由、收件箱幂等与异常不写收件箱）。
 */
@ExtendWith(MockitoExtension.class)
class WorkflowCompletionConsumerTest {

    @Mock
    private BkgEventInboxMapper inboxMapper;
    @Mock
    private BookingChangeService bookingChangeService;
    @Mock
    private PresetSpSwitchService presetSpSwitchService;

    private WorkflowCompletionConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new WorkflowCompletionConsumer(
                inboxMapper, bookingChangeService, presetSpSwitchService, new ObjectMapper());
    }

    @Test
    void bookingChangeApprovedShouldInvokeServiceAndInsertInbox() {
        when(inboxMapper.selectCount(any())).thenReturn(0L);
        InternalServiceContracts.WorkflowCompletedEvent ev = event("wf-evt-1", "BOOKING_CHANGE", "88:1", "APPROVED");

        boolean processed = consumer.processEvent(ev);

        assertThat(processed).isTrue();
        verify(bookingChangeService).handleWorkflowCompleted(88L, 1, "APPROVED", null);
        verify(inboxMapper).insert(any(BkgEventInbox.class));
    }

    @Test
    void spacePresetSwitchCompletedShouldRouteToPresetService() {
        when(inboxMapper.selectCount(any())).thenReturn(0L);
        InternalServiceContracts.WorkflowCompletedEvent ev =
                event("wf-evt-2", "SPACE_PRESET_SWITCH", "SPACE_PRESET:66", "APPROVED");

        boolean processed = consumer.processEvent(ev);

        assertThat(processed).isTrue();
        verify(presetSpSwitchService).handleWorkflowCompleted(66L, "APPROVED");
        verify(inboxMapper).insert(any(BkgEventInbox.class));
    }

    @Test
    void duplicateEventIdShouldSkipIdempotently() {
        when(inboxMapper.selectCount(any())).thenReturn(1L);
        InternalServiceContracts.WorkflowCompletedEvent ev = event("wf-evt-dup", "BOOKING_CHANGE", "88:1", "APPROVED");

        boolean processed = consumer.processEvent(ev);

        assertThat(processed).isFalse();
        verify(bookingChangeService, never()).handleWorkflowCompleted(any(), eq(1), any(), any());
        verify(inboxMapper, never()).insert(any(BkgEventInbox.class));
    }

    @Test
    void failureDuringExecutionShouldNotInsertInboxSoRetryCanSucceed() {
        when(inboxMapper.selectCount(any())).thenReturn(0L);
        doThrow(new BusinessException(400, "转订目标已满"))
                .when(bookingChangeService).handleWorkflowCompleted(88L, 1, "APPROVED", null);

        InternalServiceContracts.WorkflowCompletedEvent ev = event("wf-evt-err", "BOOKING_CHANGE", "88:1", "APPROVED");

        assertThatThrownBy(() -> consumer.processEvent(ev))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("转订目标已满");
        verify(inboxMapper, never()).insert(any(BkgEventInbox.class));
    }

    @Test
    void unrelatedBusinessTypeOrInvalidTenantShouldBeIgnored() {
        InternalServiceContracts.WorkflowCompletedEvent other = event("wf-evt-3", "ASSET_TRANSFER", "1:1", "APPROVED");
        assertThat(consumer.processEvent(other)).isFalse();

        InternalServiceContracts.WorkflowCompletedEvent badTenant = event("wf-evt-4", "BOOKING_CHANGE", "88:1", "APPROVED");
        badTenant.setTenantId(0L);
        assertThat(consumer.processEvent(badTenant)).isFalse();
    }

    private InternalServiceContracts.WorkflowCompletedEvent event(String id, String bizType, String bizKey, String res) {
        InternalServiceContracts.WorkflowCompletedEvent ev = new InternalServiceContracts.WorkflowCompletedEvent();
        ev.setEventId(id);
        ev.setEventType(WorkflowCompletionConsumer.EVENT_WORKFLOW_COMPLETED);
        ev.setTenantId(1L);
        ev.setBusinessType(bizType);
        ev.setBusinessKey(bizKey);
        ev.setResult(res);
        return ev;
    }
}
