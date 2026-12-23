package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.entity.MdEntityScope;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerLegalEntity;
import com.omni.master.entity.MdPartnerRole;
import com.omni.master.mapper.MdEntityScopeMapper;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdOrgEntityMappingMapper;
import com.omni.master.mapper.MdPartnerLegalEntityMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerRoleMapper;
import com.omni.master.client.AuthInternalClient;
import com.omni.master.service.PartnerLegalEntityService;
import com.omni.master.service.support.MasterDomainEventPublisher;
import com.omni.master.service.support.MasterPartnerReferenceChecker;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 法人变更自动同步内部客商单元测试。
 */
@ExtendWith(MockitoExtension.class)
class InternalPartnerAutoSyncTest {

    /** 初始Lambda 查询所需MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(MdLegalEntity.class);
        init(MdPartner.class);
        init(MdPartnerRole.class);
        init(MdPartnerLegalEntity.class);
        init(MdEntityScope.class);
    }

    @Mock private MdPartnerMapper partnerMapper;
    @Mock private MdPartnerRoleMapper partnerRoleMapper;
    @Mock private MdLegalEntityMapper legalEntityMapper;
    @Mock private MdPartnerLegalEntityMapper partnerLegalEntityMapper;
    @Mock private MdEntityScopeMapper entityScopeMapper;
    @Mock private MdOrgEntityMappingMapper orgMappingMapper;
    @Mock private AuthInternalClient authInternalClient;
    @Mock private MasterDomainEventPublisher domainEventPublisher;
    @Mock private MasterPartnerReferenceChecker referenceChecker;
    @Mock private PartnerLegalEntityService partnerLegalEntityService;
    @Mock private com.omni.master.service.PartnerPolicyService policyService;
    private PartnerCoreServiceImpl partnerCoreService;
    private LegalEntityServiceImpl legalEntityService;

    /** 手动装配，使法人服务调用真实内部客商同步服务。 */
    @BeforeEach
    void setUp() {
        partnerCoreService = new PartnerCoreServiceImpl(partnerMapper, partnerRoleMapper, legalEntityMapper,
                domainEventPublisher, referenceChecker, partnerLegalEntityService, policyService);
        legalEntityService = new LegalEntityServiceImpl(legalEntityMapper, entityScopeMapper,
                orgMappingMapper, authInternalClient, partnerCoreService);
    }

    /** 清理租户上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 新增我方法人时自动生INT-* 双角色内部客商并Outbox 事件。 */
    @Test
    void shouldCreateInternalPartnerWhenLegalEntityCreated() {
        identity();
        when(legalEntityMapper.selectCount(any())).thenReturn(0L);
        when(legalEntityMapper.insert(any(MdLegalEntity.class))).thenAnswer(invocation -> {
            MdLegalEntity entity = invocation.getArgument(0);
            entity.setId(8L);
            return 1;
        });
        when(entityScopeMapper.insert(any(MdEntityScope.class))).thenReturn(1);
        when(partnerMapper.selectOne(any())).thenReturn(null);
        when(partnerMapper.insert(any(MdPartner.class))).thenAnswer(invocation -> {
            MdPartner partner = invocation.getArgument(0);
            partner.setId(50L);
            return 1;
        });
        when(partnerRoleMapper.selectOne(any())).thenReturn(null);
        when(partnerRoleMapper.insert(any(MdPartnerRole.class))).thenReturn(1);
        when(legalEntityMapper.selectList(any())).thenReturn(List.of(otherEntity(7L)));
        when(partnerLegalEntityService.ensureBinding(eq(1L), eq(50L), any(MdLegalEntity.class),
                any(String.class), eq("PREPAID"))).thenReturn(new MdPartnerLegalEntity());
        MasterRequests.LegalEntityCreateRequest request = new MasterRequests.LegalEntityCreateRequest();
        request.setEntityCode("LE-SOUTH-02");
        request.setEntityName("Omni 华南有限公司");
        request.setBaseCurrency("CNY");

        var result = legalEntityService.create(request);

        assertThat(result.getEntityCode()).isEqualTo("LE-SOUTH-02");
        ArgumentCaptor<MdPartner> partnerCaptor = ArgumentCaptor.forClass(MdPartner.class);
        verify(partnerMapper).insert(partnerCaptor.capture());
        MdPartner saved = partnerCaptor.getValue();
        assertThat(saved.getPartnerCode()).isEqualTo("INT-LE-SOUTH-02");
        assertThat(saved.getIsInternal()).isEqualTo(1);
        assertThat(saved.getPartnerCategory()).isEqualTo("INTERNAL");
        assertThat(saved.getLinkedLegalEntityId()).isEqualTo(8L);
        assertThat(saved.getBusinessStatus()).isEqualTo("ACTIVE");
        verify(partnerRoleMapper, times(2)).insert(any(MdPartnerRole.class));
        verify(partnerLegalEntityService, times(2)).ensureBinding(eq(1L), eq(50L),
                any(MdLegalEntity.class), any(String.class), eq("PREPAID"));
        verify(domainEventPublisher).publishInternalPartnerSynced(same(saved),
                eq("LE-SOUTH-02"), eq("Omni 华南有限公司"));
    }

    /** 我方法人改名应同步刷新内部客商名称并写事件。 */
    @Test
    void shouldRenameInternalPartnerWhenLegalEntityRenamed() {
        identity();
        MdLegalEntity current = legalEntity(7L, "LE-PILOT-01", "Omni 商贸（试点）有限公司", 1);
        current.setVersion(0);
        when(legalEntityMapper.selectOne(any())).thenReturn(current);
        when(legalEntityMapper.update(any(), any())).thenReturn(1);
        MdLegalEntity renamed = legalEntity(7L, "LE-PILOT-01", "Omni 商贸集团（新", 1);
        when(legalEntityMapper.selectOne(any())).thenReturn(current, renamed);
        when(entityScopeMapper.selectList(any())).thenReturn(List.of(new MdEntityScope()));
        MdPartner existing = internalPartner(50L, "Omni 商贸（试点）有限公司");
        when(partnerMapper.selectOne(any())).thenReturn(existing);
        when(partnerMapper.update(any(), any())).thenReturn(1);
        MdPartnerRole role = new MdPartnerRole();
        role.setStatus(1);
        when(partnerRoleMapper.selectOne(any())).thenReturn(role);
        when(legalEntityMapper.selectList(any())).thenReturn(List.of());
        MasterRequests.LegalEntityUpdateRequest request = new MasterRequests.LegalEntityUpdateRequest();
        request.setEntityName("Omni 商贸集团（新");
        request.setBaseCurrency("CNY");
        request.setStatus(1);
        request.setVersion(0);

        legalEntityService.update(7L, request);

        verify(domainEventPublisher).publishInternalPartnerSynced(same(existing),
                eq("LE-PILOT-01"), eq("Omni 商贸集团（新"));
        assertThat(existing.getPartnerName()).isEqualTo("Omni 商贸集团（新");
    }

    private MdLegalEntity legalEntity(Long id, String code, String name, int status) {
        MdLegalEntity entity = new MdLegalEntity();
        entity.setId(id);
        entity.setTenantId(1L);
        entity.setEntityCode(code);
        entity.setEntityName(name);
        entity.setBaseCurrency("CNY");
        entity.setStatus(status);
        entity.setVersion(0);
        return entity;
    }

    private MdLegalEntity otherEntity(Long id) {
        return legalEntity(id, "LE-PILOT-01", "Omni 商贸（试点）有限公司", 1);
    }

    private MdPartner internalPartner(Long id, String name) {
        MdPartner partner = new MdPartner();
        partner.setId(id);
        partner.setTenantId(1L);
        partner.setPartnerCode("INT-LE-PILOT-01");
        partner.setPartnerName(name);
        partner.setNormalizedName(name);
        partner.setIsInternal(1);
        partner.setPartnerCategory("INTERNAL");
        partner.setLinkedLegalEntityId(7L);
        partner.setBusinessStatus("ACTIVE");
        partner.setStatus(1);
        partner.setVersion(0);
        return partner;
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "internal-partner-sync-test");
        assistant.setCurrentNamespace("com.omni.master.intsync." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
