package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerLegalEntity;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdPartnerLegalEntityMapper;
import com.omni.master.mapper.MdPartnerMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
 * 客商×我方法人绑定服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PartnerLegalEntityServiceTest {

    /** 初始化 Lambda 查询所需的 MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(MdPartner.class);
        init(MdLegalEntity.class);
        init(MdPartnerLegalEntity.class);
    }

    @Mock private MdPartnerLegalEntityMapper legalEntityBindingMapper;
    @Mock private MdPartnerMapper partnerMapper;
    @Mock private MdLegalEntityMapper legalEntityMapper;
    @InjectMocks private PartnerLegalEntityServiceImpl service;

    /** 清理租户上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 新增绑定应落库为 ACTIVE/CREDIT 且继承我方法人本位币。 */
    @Test
    void shouldBindNewLegalEntityRole() {
        identity();
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        when(legalEntityMapper.selectOne(any())).thenReturn(legalEntity());
        when(legalEntityBindingMapper.selectOne(any())).thenReturn(null);
        MasterRequests.PartnerLegalEntityBindRequest request = new MasterRequests.PartnerLegalEntityBindRequest();
        request.setLegalEntityCode("le-pilot-01");
        request.setRoleCode("CUSTOMER");

        var result = service.bind(10L, request);

        ArgumentCaptor<MdPartnerLegalEntity> captor = ArgumentCaptor.forClass(MdPartnerLegalEntity.class);
        verify(legalEntityBindingMapper).insert(captor.capture());
        MdPartnerLegalEntity saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(1L);
        assertThat(saved.getPartnerId()).isEqualTo(10L);
        assertThat(saved.getLegalEntityId()).isEqualTo(7L);
        assertThat(saved.getLegalEntityCode()).isEqualTo("LE-PILOT-01");
        assertThat(saved.getCooperationStatus()).isEqualTo("ACTIVE");
        assertThat(saved.getSettlementMode()).isEqualTo("CREDIT");
        assertThat(saved.getDefaultCurrency()).isEqualTo("CNY");
        assertThat(saved.getCreditPoolMode()).isEqualTo("ENTITY_SINGLE");
        assertThat(result.getRoleCode()).isEqualTo("CUSTOMER");
    }

    /** 同一法人同一角色重复绑定必须返回 409。 */
    @Test
    void shouldRejectDuplicateBinding() {
        identity();
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        when(legalEntityMapper.selectOne(any())).thenReturn(legalEntity());
        when(legalEntityBindingMapper.selectOne(any())).thenReturn(new MdPartnerLegalEntity());
        MasterRequests.PartnerLegalEntityBindRequest request = new MasterRequests.PartnerLegalEntityBindRequest();
        request.setLegalEntityCode("LE-PILOT-01");
        request.setRoleCode("CUSTOMER");

        assertThatThrownBy(() -> service.bind(10L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(legalEntityBindingMapper, never()).insert(any(MdPartnerLegalEntity.class));
    }

    /** 我方法人不存在时绑定返回 404。 */
    @Test
    void shouldRejectWhenLegalEntityMissing() {
        identity();
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        when(legalEntityMapper.selectOne(any())).thenReturn(null);
        MasterRequests.PartnerLegalEntityBindRequest request = new MasterRequests.PartnerLegalEntityBindRequest();
        request.setLegalEntityCode("LE-MISSING");
        request.setRoleCode("SUPPLIER");

        assertThatThrownBy(() -> service.bind(10L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(404);
    }

    /** ensureBinding 幂等：已有绑定时直接复用且不重复插入。 */
    @Test
    void ensureBindingShouldBeIdempotent() {
        MdPartnerLegalEntity existing = new MdPartnerLegalEntity();
        existing.setId(5L);
        existing.setSettlementMode("PREPAID");
        when(legalEntityBindingMapper.selectOne(any())).thenReturn(existing);

        MdPartnerLegalEntity result = service.ensureBinding(1L, 10L, legalEntity(), "CUSTOMER", "PREPAID");

        assertThat(result.getId()).isEqualTo(5L);
        verify(legalEntityBindingMapper, never()).insert(any(MdPartnerLegalEntity.class));
    }

    private MdLegalEntity legalEntity() {
        MdLegalEntity entity = new MdLegalEntity();
        entity.setId(7L);
        entity.setTenantId(1L);
        entity.setEntityCode("LE-PILOT-01");
        entity.setEntityName("Omni 商贸（试点）有限公司");
        entity.setBaseCurrency("CNY");
        entity.setStatus(1);
        entity.setVersion(0);
        return entity;
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "partner-legal-entity-test");
        assistant.setCurrentNamespace("com.omni.master.ple." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
