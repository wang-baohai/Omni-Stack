package com.omni.srm.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.srm.dto.DomainEventEnvelope;
import com.omni.srm.dto.SrmRequests;
import com.omni.srm.entity.SrmEvaluation;
import com.omni.srm.entity.SrmSupplier;
import com.omni.srm.mapper.SrmEvaluationMapper;
import com.omni.srm.mapper.SrmRiskAssessmentMapper;
import com.omni.srm.mapper.SrmRiskIndicatorMapper;
import com.omni.srm.mapper.SrmSupplierBankAccountMapper;
import com.omni.srm.mapper.SrmSupplierContactMapper;
import com.omni.srm.mapper.SrmSupplierEnrollmentMapper;
import com.omni.srm.mapper.SrmSupplierMapper;
import com.omni.srm.mapper.SrmSupplierPortalUserMapper;
import com.omni.srm.mapper.SrmSupplierQualificationMapper;
import com.omni.srm.service.RiskService;
import com.omni.srm.service.support.SrmOwnerEnricher;
import com.omni.srm.service.support.SrmOwnerResolver;
import com.omni.srm.service.support.SrmPermissionScopeExecutor;
import com.omni.srm.service.support.SrmRecordAccessGuard;
import com.omni.srm.service.support.SupplierRiskInitializer;
import com.omni.srm.workflow.SupplierWorkflowCoordinator;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SRM 供应商正交黑名单与解禁原态恢复单元测试。
 */
@ExtendWith(MockitoExtension.class)
class SupplierOrthogonalBlacklistTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "srm-orthogonal-blacklist-test");
        assistant.setCurrentNamespace("com.omni.srm.blacklist.SrmSupplierMapper");
        TableInfoHelper.initTableInfo(assistant, SrmSupplier.class);
        MapperBuilderAssistant evaluationAssistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "srm-orthogonal-blacklist-evaluation");
        evaluationAssistant.setCurrentNamespace("com.omni.srm.blacklist.SrmEvaluationMapper");
        TableInfoHelper.initTableInfo(evaluationAssistant, SrmEvaluation.class);
    }

    @Mock private SrmSupplierMapper supplierMapper;
    @Mock private SrmSupplierContactMapper contactMapper;
    @Mock private SrmSupplierQualificationMapper qualificationMapper;
    @Mock private SrmSupplierBankAccountMapper bankAccountMapper;
    @Mock private SrmEvaluationMapper evaluationMapper;
    @Mock private SrmRiskIndicatorMapper riskIndicatorMapper;
    @Mock private SrmRiskAssessmentMapper riskAssessmentMapper;
    @Mock private SrmSupplierEnrollmentMapper enrollmentMapper;
    @Mock private SrmSupplierPortalUserMapper portalUserMapper;
    @Mock private SrmRecordAccessGuard accessGuard;
    @Mock private SrmOwnerResolver ownerResolver;
    @Mock private SrmOwnerEnricher ownerEnricher;
    @Mock private SrmPermissionScopeExecutor scopeExecutor;
    @Mock private SupplierRiskInitializer riskInitializer;
    @Mock private ReliableMessageRelay reliableMessageRelay;
    @Mock private RiskService riskService;
    @Mock private SupplierWorkflowCoordinator workflowCoordinator;
    @InjectMocks private SupplierServiceImpl service;

    /** 清理租户上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 暂停中的供应商被拉黑时必须记录 pre_blacklist_status=SUSPENDED 与 blacklisted=1，并发布事件。 */
    @Test
    void shouldRecordPreStatusWhenBlacklistingSuspendedSupplier() {
        identity();
        SrmSupplier current = supplier("SUSPENDED", 0);
        SrmSupplier updated = supplier("BLACKLISTED", 1);
        updated.setPreBlacklistStatus("SUSPENDED");
        updated.setVersion(1);
        when(accessGuard.requireSupplier(10L)).thenReturn(current, updated);
        when(supplierMapper.update(ArgumentMatchers.isNull(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        SrmRequests.StatusRequest request = new SrmRequests.StatusRequest();
        request.setVersion(0);
        request.setReason("重大合规风险");

        service.blacklist(10L, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<SrmSupplier>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(supplierMapper).update(ArgumentMatchers.isNull(), captor.capture());
        assertThat(captor.getValue().getParamNameValuePairs().values())
                .contains("BLACKLISTED", "SUSPENDED", 1);
        DomainEventEnvelope envelope = captureEvent();
        assertThat(envelope.getEventType()).isEqualTo("srm.supplier.blacklisted.v1");
        assertThat(envelope.getPayload()).containsEntry("blacklisted", 1);
    }

    /** 从黑名单恢复时精准回到拉黑前的 SUSPENDED 状态并同步 blacklisted=0。 */
    @Test
    void shouldRestoreSuspendedStatusFromBlacklist() {
        identity();
        SrmSupplier current = supplier("BLACKLISTED", 1);
        current.setPreBlacklistStatus("SUSPENDED");
        current.setVersion(1);
        SrmSupplier restored = supplier("SUSPENDED", 0);
        restored.setVersion(2);
        when(accessGuard.requireSupplier(10L)).thenReturn(current, restored);
        when(supplierMapper.update(ArgumentMatchers.isNull(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        SrmRequests.StatusRequest request = new SrmRequests.StatusRequest();
        request.setVersion(1);
        request.setReason("解除风险");

        service.restoreFromBlacklist(10L, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<SrmSupplier>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(supplierMapper).update(ArgumentMatchers.isNull(), captor.capture());
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains("SUSPENDED", 0);
        DomainEventEnvelope envelope = captureEvent();
        assertThat(envelope.getEventType()).isEqualTo("srm.supplier.updated.v1");
        assertThat(envelope.getPayload()).containsEntry("blacklisted", 0);
    }

    private DomainEventEnvelope captureEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(reliableMessageRelay).send(eq("srm-domain-out-0"), captor.capture(), eq(3L), anyString());
        assertThat(captor.getValue()).isInstanceOf(DomainEventEnvelope.class);
        return (DomainEventEnvelope) captor.getValue();
    }

    private SrmSupplier supplier(String status, int blacklisted) {
        SrmSupplier supplier = new SrmSupplier();
        supplier.setId(10L);
        supplier.setTenantId(3L);
        supplier.setSupplierNo("S3-10");
        supplier.setName("杭州北辰供应链有限公司");
        supplier.setCreditCode("91330100MA2H0ABC9X");
        supplier.setStatus(status);
        supplier.setBlacklisted(blacklisted);
        supplier.setOwnerUserId(7L);
        supplier.setOwnerUnitId(8L);
        supplier.setVersion(0);
        supplier.setDeleted(0);
        return supplier;
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(7L, 3L, "buyer"));
    }
}
