package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.cache.PricingGroupCacheManager;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcGroup;
import com.omni.pricing.entity.PrcGroupMember;
import com.omni.pricing.mapper.PrcGroupMapper;
import com.omni.pricing.mapper.PrcGroupMemberMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-P02-S02 分组 INCLUDE/EXCLUDE 匹配、引用禁止编辑锁与事务提交后三级缓存失效单元测试。
 */
@ExtendWith(MockitoExtension.class)
class GroupCacheEvictServiceTest {

    @Mock
    private PrcGroupMapper groupMapper;
    @Mock
    private PrcGroupMemberMapper memberMapper;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private PricingGroupCacheManager cacheManager;
    private PricingGroupServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        cacheManager = PricingGroupCacheManager.withRedisTemplate(redisTemplate);
        service = new PricingGroupServiceImpl(groupMapper, memberMapper, cacheManager);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        ServiceIdentityContext.clear();
    }

    @Test
    void matchesGroupShouldRespectIncludeAndExcludeSemantics() {
        PrcGroup includeGroup = new PrcGroup();
        includeGroup.setId(10L);
        includeGroup.setTenantId(1L);
        includeGroup.setGroupType("AIRPORT");
        includeGroup.setGroupCode("GRP-US");
        includeGroup.setGroupName("US West");
        includeGroup.setMatchMode("INCLUDE");
        includeGroup.setStatus("ACTIVE");

        PrcGroupMember mLax = member(10L, "LAX", "INCLUDE");
        PrcGroupMember mAnc = member(10L, "ANC", "EXCLUDE");
        when(groupMapper.selectById(10L)).thenReturn(includeGroup);
        when(memberMapper.selectList(any())).thenReturn(List.of(mLax, mAnc));

        assertThat(service.matchesGroup(10L, "LAX")).isTrue();
        assertThat(service.matchesGroup(10L, "ANC")).isFalse();
        assertThat(service.matchesGroup(10L, "SFO")).isFalse();
        assertThat(cacheManager.isInL1(1L, 10L)).isTrue();

        // 模拟跨节点收到 Redis Pub/Sub 失效广播
        cacheManager.onBroadcastEvictMessage("GROUP:1:10");
        assertThat(cacheManager.isInL1(1L, 10L)).isFalse();

        // EXCLUDE 排除组：不在列表中的候选值命中
        PrcGroup excludeGroup = new PrcGroup();
        excludeGroup.setId(11L);
        excludeGroup.setTenantId(1L);
        excludeGroup.setGroupType("AIRPORT");
        excludeGroup.setGroupCode("GRP-NO-REMOTE");
        excludeGroup.setGroupName("No Remote");
        excludeGroup.setMatchMode("EXCLUDE");
        excludeGroup.setStatus("ACTIVE");
        when(groupMapper.selectById(11L)).thenReturn(excludeGroup);
        when(memberMapper.selectList(any())).thenReturn(List.of(member(11L, "ANC", "INCLUDE")));

        assertThat(service.matchesGroup(11L, "LAX")).isTrue();
        assertThat(service.matchesGroup(11L, "ANC")).isFalse();
    }

    @Test
    void saveAndDeleteShouldBlockReferencedGroupAndEvictThreeLevelsAfterCommit() {
        PrcGroup referenced = new PrcGroup();
        referenced.setId(20L);
        referenced.setTenantId(1L);
        referenced.setGroupType("AIRPORT");
        referenced.setGroupCode("GRP-LOCKED");
        referenced.setGroupName("Locked");
        referenced.setMatchMode("INCLUDE");
        referenced.setRefCount(2);
        referenced.setStatus("ACTIVE");
        when(groupMapper.selectById(20L)).thenReturn(referenced);
        when(groupMapper.selectCount(any())).thenReturn(0L);

        PricingMasterDataDtos.GroupSaveRequest structuralChange = new PricingMasterDataDtos.GroupSaveRequest();
        structuralChange.setGroupType("AIRPORT");
        structuralChange.setGroupCode("GRP-LOCKED");
        structuralChange.setGroupName("Locked");
        structuralChange.setMatchMode("EXCLUDE");

        assertThatThrownBy(() -> service.saveGroup(20L, structuralChange))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("引用");
        assertThatThrownBy(() -> service.deleteGroup(20L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("引用");

        // 释放引用后，在事务内修改名称并验证 afterCommit 触发 L1 + L2 + PubSub 三级失效
        referenced.setRefCount(0);
        when(memberMapper.selectList(any())).thenReturn(List.of());
        service.getGroupDetail(20L);
        assertThat(cacheManager.isInL1(1L, 20L)).isTrue();

        TransactionSynchronizationManager.initSynchronization();
        PricingMasterDataDtos.GroupSaveRequest renameReq = new PricingMasterDataDtos.GroupSaveRequest();
        renameReq.setGroupType("AIRPORT");
        renameReq.setGroupCode("GRP-LOCKED");
        renameReq.setGroupName("Unlocked Renamed");
        renameReq.setMatchMode("INCLUDE");
        service.saveGroup(20L, renameReq);

        // 提交前 L1 仍存在（严格延迟到 afterCommit）
        assertThat(cacheManager.isInL1(1L, 20L)).isTrue();
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        assertThat(cacheManager.isInL1(1L, 20L)).isFalse();
        verify(redisTemplate).delete("prc:group:1:20");
        verify(redisTemplate).convertAndSend(eq(PricingGroupCacheManager.EVICT_CHANNEL), eq("GROUP:1:20"));
    }

    private PrcGroupMember member(Long groupId, String code, String mode) {
        PrcGroupMember m = new PrcGroupMember();
        m.setGroupId(groupId);
        m.setMemberCode(code);
        m.setMemberMode(mode);
        m.setSortOrder(1);
        return m;
    }
}
