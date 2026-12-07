package com.omni.master.service.impl;

import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.client.AuthInternalClient;
import com.omni.master.entity.MdEntityScope;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdOrgEntityMapping;
import com.omni.master.mapper.MdEntityScopeMapper;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdOrgEntityMappingMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 法人授权范围单元测试。
 *
 * @author Omni-Stack Team
 */
@ExtendWith(MockitoExtension.class)
class LegalEntityServiceImplTest {

    @Mock
    private MdLegalEntityMapper legalEntityMapper;

    @Mock
    private MdEntityScopeMapper entityScopeMapper;

    @Mock
    private MdOrgEntityMappingMapper orgMappingMapper;

    @Mock
    private AuthInternalClient authInternalClient;

    @InjectMocks
    private LegalEntityServiceImpl service;

    @AfterEach
    void clearContext() {
        ServiceIdentityContext.clear();
    }

    /** 有组织映射的普通用户只能看到映射法人。 */
    @Test
    void should_return_only_mapped_entity_for_scoped_user() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(100L, 1L, "zhangsan"));
        when(authInternalClient.primaryOrg(100L, 1L)).thenReturn(R.ok(org(100L, 1L, null)));
        when(authInternalClient.parentOrg(100L, 1L)).thenReturn(R.ok(org(1L, 1L, null)));
        when(authInternalClient.parentOrg(1L, 1L)).thenReturn(R.<InternalOrgDTO>ok(null));
        when(orgMappingMapper.selectList(any())).thenReturn(List.of(mapping(7L, 100L)));
        when(legalEntityMapper.selectList(any())).thenReturn(List.of(entity(7L)));
        when(entityScopeMapper.selectList(any())).thenReturn(List.of(scope(7L)));

        var result = service.authorized();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getEntityCode()).isEqualTo("LE-PILOT-01");
        assertThat(result.get(0).getOrgUnitIds()).containsExactly(100L);
    }

    /** 无映射且非管理员的用户看不到法人。 */
    @Test
    void should_return_empty_for_unmapped_non_admin_user() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(107L, 1L, "qianqi"));
        when(authInternalClient.primaryOrg(107L, 1L)).thenReturn(R.ok(org(200L, 1L, null)));
        when(authInternalClient.parentOrg(200L, 1L)).thenReturn(R.<InternalOrgDTO>ok(null));
        when(orgMappingMapper.selectList(any())).thenReturn(List.of());
        when(authInternalClient.userRoles(107L, 1L)).thenReturn(R.ok(List.of("EMPLOYEE")));

        var result = service.authorized();

        assertThat(result).isEmpty();
    }

    private InternalOrgDTO org(Long id, Long tenantId, Long parentId) {
        InternalOrgDTO org = new InternalOrgDTO();
        org.setId(id);
        org.setTenantId(tenantId);
        org.setParentId(parentId);
        org.setStatus(1);
        return org;
    }

    private MdOrgEntityMapping mapping(Long entityId, Long unitId) {
        MdOrgEntityMapping mapping = new MdOrgEntityMapping();
        mapping.setTenantId(1L);
        mapping.setLegalEntityId(entityId);
        mapping.setOrgUnitId(unitId);
        mapping.setStatus(1);
        return mapping;
    }

    private MdLegalEntity entity(Long id) {
        MdLegalEntity entity = new MdLegalEntity();
        entity.setId(id);
        entity.setTenantId(1L);
        entity.setEntityCode("LE-PILOT-01");
        entity.setEntityName("Omni 商贸（试点）有限公司");
        entity.setBaseCurrency("CNY");
        entity.setStatus(1);
        return entity;
    }

    private MdEntityScope scope(Long entityId) {
        MdEntityScope scope = new MdEntityScope();
        scope.setTenantId(1L);
        scope.setLegalEntityId(entityId);
        scope.setScopeCode("DEFAULT");
        scope.setScopeName("默认业务范围");
        scope.setStatus(1);
        return scope;
    }
}
