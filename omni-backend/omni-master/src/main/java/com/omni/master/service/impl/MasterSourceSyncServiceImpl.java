package com.omni.master.service.impl;

import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdSyncInbox;
import com.omni.master.mapper.MdSyncInboxMapper;
import com.omni.master.service.MasterDataService;
import com.omni.master.service.MasterSourceSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 主数据来源事件幂等同步服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MasterSourceSyncServiceImpl implements MasterSourceSyncService {

    private final MdSyncInboxMapper inboxMapper;
    private final MasterDataService masterDataService;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean syncSourceEvent(Long tenantId, String eventId, MasterRequests.SourceRecord record) {
        if (tenantId == null || tenantId <= 0 || !StringUtils.hasText(eventId) || record == null) {
            log.warn("忽略非法主数据同步事件参数: tenantId={}, eventId={}", tenantId, eventId);
            return false;
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "mdm-sync"));
        try {
            MdSyncInbox inbox = new MdSyncInbox();
            inbox.setTenantId(tenantId);
            inbox.setEventId(eventId.trim());
            inbox.setSourceDomain(record.getSourceDomain());
            inbox.setSourceType(record.getSourceType());
            inbox.setSourceId(record.getSourceId());
            inbox.setStatus("PROCESSED");
            inbox.setCreateTime(LocalDateTime.now());
            try {
                inboxMapper.insert(inbox);
            } catch (DuplicateKeyException duplicate) {
                log.info("主数据同步事件已消费，幂等跳过: tenantId={}, eventId={}", tenantId, eventId);
                return false;
            }
            MasterRequests.SourceImportRequest request = new MasterRequests.SourceImportRequest();
            request.setRecords(List.of(record));
            MasterViews.ImportResultVO result = masterDataService.importSources(request);
            log.info("主数据事件同步完成: tenantId={}, eventId={}, domain={}, type={}, sourceId={}, created={}, mapped={}, updated={}, reviews={}",
                    tenantId, eventId, record.getSourceDomain(), record.getSourceType(), record.getSourceId(),
                    result == null ? 0 : result.getCreated(),
                    result == null ? 0 : result.getMapped(),
                    result == null ? 0 : result.getUpdated(),
                    result == null ? 0 : result.getReviews());
            return true;
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
