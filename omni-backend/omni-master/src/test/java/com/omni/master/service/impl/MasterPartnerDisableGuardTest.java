package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerRole;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdMatchReviewMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerRoleMapper;
import com.omni.master.mapper.MdSkuMapper;
import com.omni.master.mapper.MdSourceMappingMapper;
import com.omni.master.mapper.MdUnitConversionMapper;
import com.omni.master.service.support.MasterDomainEventPublisher;
import com.omni.master.service.PartnerLegalEntityService;
import com.omni.master.service.support.MasterPartnerReferenceChecker;
import com.omni.master.service.PartnerPolicyService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-BP-01-S04：伙伴停用前下游引用防线单测。
 */
@ExtendWith(MockitoExtension.class)
class MasterPartnerDisableGuardTest {

    /** 初始Lambda 查询/更新所需MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "master-partner-disable-test");
        assistant.setCurrentNamespace("com.omni.master.mapper.MdPartnerMapper");
        TableInfoHelper.initTableInfo(assistant, MdPartner.class);
        MapperBuilderAssistant roleAssistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "master-partner-disable-role-test");
        roleAssistant.setCurrentNamespace("com.omni.master.mapper.MdPartnerRoleMapper");
        TableInfoHelper.initTableInfo(roleAssistant, MdPartnerRole.class);
    }

    @Mock private MdLegalEntityMapper legalEntityMapper;
    @Mock private MdSkuMapper skuMapper;
    @Mock private MdUnitConversionMapper conversionMapper;
    @Mock private MdPartnerMapper partnerMapper;
    @Mock private MdPartnerRoleMapper partnerRoleMapper;
    @Mock private MdSourceMappingMapper sourceMappingMapper;
    @Mock private MdMatchReviewMapper matchReviewMapper;
    @Mock private MasterDomainEventPublisher domainEventPublisher;
    @Mock private MasterPartnerReferenceChecker referenceChecker;
    
    
    @Mock private PartnerPolicyService policyService;
    @Mock private ObjectMapper objectMapper;
    @Mock private PartnerLegalEntityService partnerLegalEntityService;
    @InjectMocks private PartnerCoreServiceImpl service;

    /** 清理租户上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 存在在途销售单据或未清应收时禁止停用伙伴。 */
    @Test
    void shouldRejectDisableWhenDownstreamReferencesExist() {
        identity();
        MdPartner current = partner();
        when(partnerMapper.selectOne(any())).thenReturn(current);
        when(referenceChecker.countActiveReferences(1L, 10L)).thenReturn(2L);

        assertThatThrownBy(() -> service.updatePartner(10L, disableRequest()))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(partnerMapper, never()).update(any(), any());
    }

    /** 无下游引用时允许停用并返回停用后的伙伴视图。 */
    @Test
    void shouldAllowDisableWhenNoDownstreamReferences() {
        identity();
        MdPartner current = partner();
        when(partnerMapper.selectOne(any())).thenReturn(current);
        when(referenceChecker.countActiveReferences(1L, 10L)).thenReturn(0L);
        when(partnerMapper.update(isNull(), any())).thenReturn(1);
        when(partnerRoleMapper.selectList(any())).thenReturn(List.of());

        MasterViews.PartnerVO result = service.updatePartner(10L, disableRequest());

        assertThat(result.getId()).isEqualTo(10L);
        verify(referenceChecker).countActiveReferences(1L, 10L);
        verify(partnerMapper).update(isNull(), any());
    }

    private MasterRequests.PartnerUpdateRequest disableRequest() {
        MasterRequests.PartnerUpdateRequest request = new MasterRequests.PartnerUpdateRequest();
        request.setPartnerName("杭州北辰供应链有限公");
        request.setPartnerType("COMPANY");
        request.setStatus(0);
        request.setVersion(0);
        return request;
    }

    private MdPartner partner() {
        MdPartner partner = new MdPartner();
        partner.setId(10L);
        partner.setTenantId(1L);
        partner.setPartnerCode("S3-10");
        partner.setPartnerName("杭州北辰供应链有限公");
        partner.setNormalizedName("杭州北辰供应链有限公");
        partner.setPartnerType("COMPANY");
        partner.setStatus(1);
        partner.setVersion(0);
        partner.setDeleted(0);
        return partner;
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, 1L, "mdm-admin"));
    }
}
