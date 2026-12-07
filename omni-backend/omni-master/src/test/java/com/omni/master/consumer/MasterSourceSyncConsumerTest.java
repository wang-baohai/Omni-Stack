package com.omni.master.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.master.dto.MasterRequests;
import com.omni.master.service.MasterSourceSyncService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * WP-MDM-04-S03：主数据 RocketMQ 事件消费者单测。
 */
@ExtendWith(MockitoExtension.class)
class MasterSourceSyncConsumerTest {

    @Mock
    private MasterSourceSyncService syncService;

    private MasterSourceSyncConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new MasterSourceSyncConsumer(syncService, new ObjectMapper());
    }

    @Test
    void handlesCrmCustomerCreatedEvent() {
        String json = """
                {"eventId":"evt-crm-1","eventType":"CRM_CUSTOMER_CREATED","tenantId":1,
                 "payload":{"customerId":55,"customerNo":"CUS-055","name":"星海科技"}}
                """;
        consumer.handleCustomerEvent(json);

        ArgumentCaptor<MasterRequests.SourceRecord> captor = ArgumentCaptor.forClass(MasterRequests.SourceRecord.class);
        verify(syncService).syncSourceEvent(eq(1L), eq("evt-crm-1"), captor.capture());
        assertThat(captor.getValue().getSourceDomain()).isEqualTo("CRM");
        assertThat(captor.getValue().getSourceType()).isEqualTo("CUSTOMER");
        assertThat(captor.getValue().getSourceId()).isEqualTo("55");
        assertThat(captor.getValue().getSourceCode()).isEqualTo("CUS-055");
    }

    @Test
    void handlesProcurementMaterialUpsertedEvent() {
        String json = """
                {"eventId":"evt-mat-1","eventType":"PROC_MATERIAL_UPSERTED","tenantId":1,
                 "payload":{"materialId":88,"materialCode":"MAT-088","materialName":"不锈钢板","unit":"kg"}}
                """;
        consumer.handleMaterialEvent(json);

        ArgumentCaptor<MasterRequests.SourceRecord> captor = ArgumentCaptor.forClass(MasterRequests.SourceRecord.class);
        verify(syncService).syncSourceEvent(eq(1L), eq("evt-mat-1"), captor.capture());
        assertThat(captor.getValue().getSourceDomain()).isEqualTo("PROCUREMENT");
        assertThat(captor.getValue().getSourceType()).isEqualTo("MATERIAL");
        assertThat(captor.getValue().getUnit()).isEqualTo("KG");
    }

    @Test
    void ignoresUnrelatedEventAndInvalidTenant() {
        consumer.handleCustomerEvent("{\"eventId\":\"e2\",\"eventType\":\"crm.customer.owner-changed.v1\",\"tenantId\":1}");
        consumer.handleSupplierEvent("{\"eventId\":\"e3\",\"eventType\":\"SRM_SUPPLIER_APPROVED\",\"tenantId\":0,\"payload\":{\"supplierId\":1,\"name\":\"A\"}}");
        verify(syncService, never()).syncSourceEvent(any(), any(), any());
    }
}
