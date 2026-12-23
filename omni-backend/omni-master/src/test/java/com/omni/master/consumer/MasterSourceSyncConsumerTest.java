package com.omni.master.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.master.dto.MasterRequests;
import com.omni.master.metrics.MasterPartnerMetrics;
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

    @Mock
    private MasterPartnerMetrics metrics;

    private MasterSourceSyncConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new MasterSourceSyncConsumer(syncService, new ObjectMapper(), metrics);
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

    @Test
    void parsesCrmDeletedEventAsDeletedUpstream() {
        String json = """
                {"eventId":"evt-crm-del","eventType":"CRM_CUSTOMER_DELETED","tenantId":1,
                 "payload":{"customerId":55,"customerNo":"CUS-055","name":"星海科技",
                            "taxNo":"91330100ma2h0abc9x","status":"ACTIVE","deleted":1}}
                """;
        consumer.handleCustomerEvent(json);

        ArgumentCaptor<MasterRequests.SourceRecord> captor = ArgumentCaptor.forClass(MasterRequests.SourceRecord.class);
        verify(syncService).syncSourceEvent(eq(1L), eq("evt-crm-del"), captor.capture());
        assertThat(captor.getValue().getTaxNo()).isEqualTo("91330100ma2h0abc9x");
        assertThat(captor.getValue().getStatus()).isEqualTo("ACTIVE");
        assertThat(captor.getValue().getDeleted()).isEqualTo(1);
    }

    @Test
    void parsesSrmBlacklistedEventIdentityFields() {
        String json = """
                {"eventId":"evt-srm-bl","eventType":"srm.supplier.blacklisted.v1","tenantId":1,
                 "payload":{"supplierId":66,"supplierNo":"S1-66","name":"北辰供应链",
                            "taxNo":"91330100MA2H0ABC9X","status":"BLACKLISTED","deleted":0}}
                """;
        consumer.handleSupplierEvent(json);

        ArgumentCaptor<MasterRequests.SourceRecord> captor = ArgumentCaptor.forClass(MasterRequests.SourceRecord.class);
        verify(syncService).syncSourceEvent(eq(1L), eq("evt-srm-bl"), captor.capture());
        assertThat(captor.getValue().getRoleCode()).isEqualTo("SUPPLIER");
        assertThat(captor.getValue().getTaxNo()).isEqualTo("91330100MA2H0ABC9X");
        assertThat(captor.getValue().getStatus()).isEqualTo("BLACKLISTED");
        assertThat(captor.getValue().getDeleted()).isZero();
    }
}
