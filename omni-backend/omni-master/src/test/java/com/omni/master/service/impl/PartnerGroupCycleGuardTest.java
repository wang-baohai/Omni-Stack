package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerGroup;
import com.omni.master.entity.MdPartnerGroupMember;
import com.omni.master.mapper.MdPartnerGroupMapper;
import com.omni.master.mapper.MdPartnerGroupMemberMapper;
import com.omni.master.mapper.MdPartnerMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 客商集团群组防环与信用共享唯一归属单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PartnerGroupCycleGuardTest {

    /** 初始化 Lambda 查询所需的 MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(MdPartner.class);
        init(MdPartnerGroup.class);
        init(MdPartnerGroupMember.class);
    }

    @Mock private MdPartnerGroupMapper groupMapper;
    @Mock private MdPartnerGroupMemberMapper memberMapper;
    @Mock private MdPartnerMapper partnerMapper;
    @InjectMocks private PartnerGroupServiceImpl service;

    /** 清理租户上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 上级伙伴不能加入自身群组。 */
    @Test
    void shouldRejectParentPartnerAsOwnMember() {
        identity();
        MdPartnerGroup group = group(20L, "CREDIT_SHARING", 5L);
        when(groupMapper.selectOne(any())).thenReturn(group);
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        MasterRequests.PartnerGroupMemberRequest request = new MasterRequests.PartnerGroupMemberRequest();
        request.setPartnerId(5L);

        assertThatThrownBy(() -> service.addMember(20L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(memberMapper, never()).insert(any(MdPartnerGroupMember.class));
    }

    /** 已归属其他信用共享群组的伙伴不能再加入新的信用共享群组。 */
    @Test
    void shouldRejectPartnerAlreadyInAnotherCreditGroup() {
        identity();
        MdPartnerGroup group = group(20L, "CREDIT_SHARING", null);
        when(groupMapper.selectOne(any())).thenReturn(group);
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        when(memberMapper.selectCount(any())).thenReturn(1L);
        MasterRequests.PartnerGroupMemberRequest request = new MasterRequests.PartnerGroupMemberRequest();
        request.setPartnerId(6L);

        assertThatThrownBy(() -> service.addMember(20L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(memberMapper, never()).insert(any(MdPartnerGroupMember.class));
    }

    /** 信用共享群组沿上级伙伴上溯解析根群组。 */
    @Test
    void shouldResolveCreditGroupRootThroughParentPartner() {
        identity();
        MdPartnerGroupMember child = member(20L, 6L);
        MdPartnerGroupMember parent = member(30L, 5L);
        MdPartnerGroup childGroup = group(20L, "CREDIT_SHARING", 5L);
        MdPartnerGroup rootGroup = group(30L, "CREDIT_SHARING", null);
        when(memberMapper.selectOne(any())).thenReturn(child, parent);
        when(groupMapper.selectOne(any())).thenReturn(childGroup, rootGroup);

        Long root = service.resolveCreditGroupRoot(6L);

        assertThat(root).isEqualTo(30L);
    }

    /** 信用共享群组层级成环必须报 409。 */
    @Test
    void shouldRejectCyclicCreditGroupHierarchy() {
        identity();
        MdPartnerGroupMember memberA = member(20L, 6L);
        MdPartnerGroupMember memberB = member(30L, 5L);
        MdPartnerGroup groupA = group(20L, "CREDIT_SHARING", 5L);
        MdPartnerGroup groupB = group(30L, "CREDIT_SHARING", 6L);
        when(memberMapper.selectOne(any())).thenReturn(memberA, memberB, memberA);
        when(groupMapper.selectOne(any())).thenReturn(groupA, groupB, groupA);

        assertThatThrownBy(() -> service.resolveCreditGroupRoot(6L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    private MdPartnerGroup group(Long id, String type, Long parentPartnerId) {
        MdPartnerGroup group = new MdPartnerGroup();
        group.setId(id);
        group.setTenantId(1L);
        group.setGroupCode("G" + id);
        group.setGroupName("群组" + id);
        group.setGroupType(type);
        group.setParentPartnerId(parentPartnerId);
        group.setStatus(1);
        group.setVersion(0);
        group.setDeleted(0);
        return group;
    }

    private MdPartnerGroupMember member(Long groupId, Long partnerId) {
        MdPartnerGroupMember member = new MdPartnerGroupMember();
        member.setId(groupId * 100 + partnerId);
        member.setTenantId(1L);
        member.setGroupId(groupId);
        member.setPartnerId(partnerId);
        member.setGroupType("CREDIT_SHARING");
        member.setVersion(0);
        member.setDeleted(0);
        return member;
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "partner-group-test");
        assistant.setCurrentNamespace("com.omni.master.group." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
