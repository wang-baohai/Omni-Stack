package com.omni.master.service;

import com.omni.master.dto.MasterRequests;

/**
 * 主数据来源事件幂等同步服务。
 *
 * @author Omni-Stack Team
 */
public interface MasterSourceSyncService {

    /**
     * 按租户与事件 ID 幂等消费一条上游来源事件，自动建档、建立映射或落入冲突复核队列。
     *
     * @param tenantId 显式租户 ID
     * @param eventId  上游事件唯一 ID
     * @param record   标准化来源记录
     * @return true 表示首次消费并同步；false 表示重复事件已幂等跳过
     */
    boolean syncSourceEvent(Long tenantId, String eventId, MasterRequests.SourceRecord record);
}
