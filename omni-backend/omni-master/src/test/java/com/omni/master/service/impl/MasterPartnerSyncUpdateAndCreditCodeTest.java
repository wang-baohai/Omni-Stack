package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdMatchReview;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerRole;
import com.omni.master.entity.MdSourceMapping;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdMatchReviewMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerRoleMapper;
import com.omni.master.mapper.MdSkuMapper;
import com.omni.master.mapper.MdSourceMappingMapper;
import com.omni.master.mapper.MdUnitConversionMapper;
import com.omni.master.service.support.MasterDomainEventPublisher;
import com.omni.master.service.PartnerCoreService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-BP-01-S03：主数据同步内核升级单测（更名传导、信用代码优先归并、冲突复核、拉黑角色停用）。
 */
@ExtendWith(MockitoExtension.class)
class MasterPartnerSyncUpdateAndCreditCodeTest {

    /** 初始Lambda 查询/更新所需MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(MdPartner.class);
        init(MdPartnerRole.class);
        init(MdSourceMapping.class);
        init(MdMatchReview.class);
    }

    @Mock private MdLegalEntityMapper legalEntityMapper;
    @Mock private MdSkuMapper skuMapper;
    @Mock private MdUnitConversionMapper conversionMapper;
    @Mock private MdPartnerMapper partnerMapper;
    @Mock private MdPartnerRoleMapper partnerRoleMapper;
    @Mock private MdSourceMappingMapper sourceMappingMapper;
    @Mock private MdMatchReviewMapper matchReviewMapper;
    @Mock private MasterDomainEventPublisher domainEventPublisher;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    
    @InjectMocks private MasterDataServiceImpl service;
    @Mock private com.omni.master.service.PartnerCoreService partnerCoreService;

    /** 建立主数据内部同步身份上下文。 */
    @BeforeEach
    void setUpIdentity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, 1L, "mdm-sync"));
    }

    /** 清理身份上下文。 */
    @AfterEach
    void clearIdentity() {
        ServiceIdentityContext.clear();
    }

    /** 已映射来源更名后必须更新 md_partner 并写master.partner.updated.v1 Outbox 事件。 */
    @Test
    void shouldUpdateMappedPartnerWhenSourceRenamed() {
        MasterRequests.SourceRecord record = supplierRecord("杭州北辰供应链有限公", "91330100MA2H0ABC9X", "APPROVED", 0);
        MdPartner partner = partner(10L, "杭州北辰供应", "91330100MA2H0ABC9X");
        when(sourceMappingMapper.selectOne(any())).thenReturn(mapping(10L));
        when(partnerMapper.selectOne(any())).thenReturn(partner);
        MdPartnerRole role = role(10L, "SUPPLIER", 1);
        when(partnerRoleMapper.selectOne(any())).thenReturn(role);
        when(partnerRoleMapper.selectList(any())).thenReturn(List.of(role));
        when(partnerMapper.update(isNull(), any())).thenReturn(1);

        MasterViews.ImportResultVO result = service.importSources(request(record));

        assertThat(result.getUpdated()).isEqualTo(1);
        assertThat(result.getReplayed()).isZero();
        assertThat(result.getReviews()).isZero();
        assertThat(partner.getPartnerName()).isEqualTo("杭州北辰供应链有限公");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<MdPartner>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(partnerMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getParamNameValuePairs().values())
                .contains("杭州北辰供应链有限公", normalize("杭州北辰供应链有限公"));
        verify(domainEventPublisher).publishPartnerUpdated(same(partner), eq(List.of("SUPPLIER")));
    }

    /** 信用代码命中时必须优先按信用代码归并，不能因来源显示简称不同而重复建档。 */
    @Test
    void shouldMergeByCreditCodeBeforeName() {
        MasterRequests.SourceRecord record = supplierRecord("北辰供应链（简称）", "91330100MA2H0ABC9X", "APPROVED", 0);
        MdPartner partner = partner(10L, "杭州北辰供应链有限公", "91330100MA2H0ABC9X");
        when(sourceMappingMapper.selectOne(any())).thenReturn(null);
        when(partnerMapper.selectList(any())).thenReturn(List.of(), List.of(partner));
        when(partnerRoleMapper.selectOne(any())).thenReturn(null);

        MasterViews.ImportResultVO result = service.importSources(request(record));

        assertThat(result.getMapped()).isEqualTo(1);
        assertThat(result.getCreated()).isZero();
        assertThat(result.getReviews()).isZero();
        verify(partnerMapper, never()).insert(any(MdPartner.class));
        ArgumentCaptor<MdSourceMapping> mappingCaptor = ArgumentCaptor.forClass(MdSourceMapping.class);
        verify(sourceMappingMapper).insert(mappingCaptor.capture());
        assertThat(mappingCaptor.getValue().getTargetId()).isEqualTo(10L);
        assertThat(mappingCaptor.getValue().getTargetType()).isEqualTo("PARTNER");
    }

    /** 来源信用代码与已映射伙伴冲突时必须转入人工复核，绝不静默覆盖。 */
    @Test
    void shouldRecordReviewWhenMappedPartnerCreditCodeConflicts() {
        MasterRequests.SourceRecord record = supplierRecord("杭州北辰供应链有限公", "91330100MA2H0ABC9Y", "APPROVED", 0);
        MdPartner partner = partner(10L, "杭州北辰供应链有限公", "91330100MA2H0ABC9X");
        when(sourceMappingMapper.selectOne(any())).thenReturn(mapping(10L));
        when(partnerMapper.selectOne(any())).thenReturn(partner);
        when(matchReviewMapper.selectOne(any())).thenReturn(null);

        MasterViews.ImportResultVO result = service.importSources(request(record));

        assertThat(result.getReviews()).isEqualTo(1);
        assertThat(result.getUpdated()).isZero();
        verify(partnerMapper, never()).update(any(), any());
        verify(domainEventPublisher, never()).publishPartnerUpdated(any(), any());
        verify(matchReviewMapper).insert(any(MdMatchReview.class));
    }

    /** 上游拉黑后必须停用对应角色并发布伙伴更新事件。 */
    @Test
    void shouldDisableRoleWhenUpstreamBlacklisted() {
        MasterRequests.SourceRecord record = supplierRecord("杭州北辰供应链有限公", "91330100MA2H0ABC9X", "BLACKLISTED", 0);
        MdPartner partner = partner(10L, "杭州北辰供应链有限公", "91330100MA2H0ABC9X");
        MdPartnerRole role = role(10L, "SUPPLIER", 1);
        when(sourceMappingMapper.selectOne(any())).thenReturn(mapping(10L));
        when(partnerMapper.selectOne(any())).thenReturn(partner);
        when(partnerRoleMapper.selectOne(any())).thenReturn(role);
        when(partnerRoleMapper.update(isNull(), any())).thenReturn(1);
        when(partnerRoleMapper.selectList(any())).thenReturn(List.of());

        MasterViews.ImportResultVO result = service.importSources(request(record));

        assertThat(result.getUpdated()).isEqualTo(1);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<MdPartnerRole>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(partnerRoleMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(0);
        verify(partnerMapper, never()).update(any(), any());
        verify(domainEventPublisher).publishPartnerUpdated(same(partner), eq(List.of()));
    }

    /** 新来源建档必须写入规范化信用代码与境内外默认标识。 */
    @Test
    void shouldCreatePartnerWithNormalizedCreditCode() {
        MasterRequests.SourceRecord record = supplierRecord("杭州北辰供应链有限公", " 91330100 ma2h0abc9x ", "APPROVED", 0);
        when(sourceMappingMapper.selectOne(any())).thenReturn(null);
        when(partnerMapper.selectList(any())).thenReturn(List.of(), List.of());
        when(partnerMapper.selectOne(any())).thenReturn(null);
        when(partnerRoleMapper.selectOne(any())).thenReturn(null);
        when(partnerMapper.insert(any(MdPartner.class))).thenAnswer(invocation -> {
            MdPartner saved = invocation.getArgument(0);
            saved.setId(20L);
            return 1;
        });

        MasterViews.ImportResultVO result = service.importSources(request(record));

        assertThat(result.getCreated()).isEqualTo(1);
        ArgumentCaptor<MdPartner> captor = ArgumentCaptor.forClass(MdPartner.class);
        verify(partnerMapper).insert(captor.capture());
        assertThat(captor.getValue().getCreditCode()).isEqualTo("91330100MA2H0ABC9X");
        assertThat(captor.getValue().getDomicileType()).isEqualTo("DOMESTIC");
        assertThat(captor.getValue().getPartnerCode()).isEqualTo("S3-10");
        verify(partnerRoleMapper).insert(any(MdPartnerRole.class));
        verify(sourceMappingMapper).insert(any(MdSourceMapping.class));
    }

    private MasterRequests.SourceImportRequest request(MasterRequests.SourceRecord record) {
        MasterRequests.SourceImportRequest request = new MasterRequests.SourceImportRequest();
        request.setRecords(List.of(record));
        return request;
    }

    private MasterRequests.SourceRecord supplierRecord(String name, String taxNo, String status, int deleted) {
        MasterRequests.SourceRecord record = new MasterRequests.SourceRecord();
        record.setSourceDomain("SRM");
        record.setSourceType("SUPPLIER");
        record.setSourceId("10");
        record.setSourceCode("S3-10");
        record.setSourceName(name);
        record.setPartnerType("COMPANY");
        record.setRoleCode("SUPPLIER");
        record.setTaxNo(taxNo);
        record.setStatus(status);
        record.setDeleted(deleted);
        return record;
    }

    private MdSourceMapping mapping(Long targetId) {
        MdSourceMapping mapping = new MdSourceMapping();
        mapping.setId(100L);
        mapping.setTenantId(1L);
        mapping.setSourceDomain("SRM");
        mapping.setSourceType("SUPPLIER");
        mapping.setSourceId("10");
        mapping.setTargetType("PARTNER");
        mapping.setTargetId(targetId);
        mapping.setStatus("ACTIVE");
        mapping.setVersion(0);
        mapping.setDeleted(0);
        return mapping;
    }

    private MdPartner partner(Long id, String name, String creditCode) {
        MdPartner partner = new MdPartner();
        partner.setId(id);
        partner.setTenantId(1L);
        partner.setPartnerCode("S3-10");
        partner.setPartnerName(name);
        partner.setNormalizedName(normalize(name));
        partner.setPartnerType("COMPANY");
        partner.setCreditCode(creditCode);
        partner.setDomicileType("DOMESTIC");
        partner.setStatus(1);
        partner.setVersion(0);
        partner.setDeleted(0);
        return partner;
    }

    private MdPartnerRole role(Long partnerId, String roleCode, int status) {
        MdPartnerRole role = new MdPartnerRole();
        role.setId(200L);
        role.setTenantId(1L);
        role.setPartnerId(partnerId);
        role.setRoleCode(roleCode);
        role.setStatus(status);
        role.setVersion(0);
        role.setDeleted(0);
        return role;
    }

    private static String normalize(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "master-partner-sync-test");
        assistant.setCurrentNamespace("com.omni.master.partner.sync." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
