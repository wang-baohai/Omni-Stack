package com.omni.master.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdSyncInbox;
import com.omni.master.mapper.MdSyncInboxMapper;
import com.omni.master.service.MasterDataService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-MDM-04-S01：主数据事件同步幂等收件箱单测。
 */
@ExtendWith(MockitoExtension.class)
class MasterSourceSyncServiceTest {

    @Mock
    private MdSyncInboxMapper inboxMapper;
    @Mock
    private MasterDataService masterDataService;

    @InjectMocks
    private MasterSourceSyncServiceImpl service;

    @Test
    void firstSyncInsertsInboxInvokesImportAndClearsContext() {
        MasterRequests.SourceRecord record = sampleCustomerRecord();
        when(masterDataService.importSources(any())).thenReturn(
                MasterViews.ImportResultVO.builder().total(1).created(1).mapped(1).replayed(0).reviews(0).items(List.of()).build());

        boolean processed = service.syncSourceEvent(1L, "evt-001", record);

        assertThat(processed).isTrue();
        verify(inboxMapper).insert(any(MdSyncInbox.class));
        verify(masterDataService).importSources(any());
        assertThatThrownBy(ServiceIdentityContext::require).isInstanceOf(BusinessException.class);
    }

    @Test
    void duplicateEventIdSkipsImportIdempotently() {
        MasterRequests.SourceRecord record = sampleCustomerRecord();
        when(inboxMapper.insert(any(MdSyncInbox.class))).thenThrow(new DuplicateKeyException("dup"));

        boolean processed = service.syncSourceEvent(1L, "evt-001", record);

        assertThat(processed).isFalse();
        verify(masterDataService, never()).importSources(any());
        assertThatThrownBy(ServiceIdentityContext::require).isInstanceOf(BusinessException.class);
    }

    private MasterRequests.SourceRecord sampleCustomerRecord() {
        MasterRequests.SourceRecord record = new MasterRequests.SourceRecord();
        record.setSourceDomain("CRM");
        record.setSourceType("CUSTOMER");
        record.setSourceId("101");
        record.setSourceCode("CUS-101");
        record.setSourceName("示例客户");
        record.setPartnerType("COMPANY");
        record.setRoleCode("CUSTOMER");
        return record;
    }
}
