package com.omni.srm.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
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

/** 供应商更新与状态事件载荷契约单元测试。 */
@ExtendWith(MockitoExtension.class)
class SupplierUpdateSyncEventTest {

    /** 初始化 Lambda 查询/更新所需的 MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "srm-supplier-sync-test");
        assistant.setCurrentNamespace("com.omni.srm.mapper.SrmSupplierMapper");
        TableInfoHelper.initTableInfo(assistant, SrmSupplier.class);
        MapperBuilderAssistant evaluationAssistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "srm-supplier-sync-evaluation");
        evaluationAssistant.setCurrentNamespace("com.omni.srm.mapper.SrmEvaluationMapper");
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

    /** 清理租户请求上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 普通更新成功后必须在同事务内发布 srm.supplier.updated.v1 供主数据同步。 */
    @Test
    void shouldPublishUpdatedEventCarryingIdentityFields() {
        identity();
        SrmSupplier current = supplier("APPROVED");
        when(accessGuard.requireSupplier(10L)).thenReturn(current);
        when(supplierMapper.update(ArgumentMatchers.isNull(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        SrmRequests.UpdateSupplierRequest request = new SrmRequests.UpdateSupplierRequest();
        request.setVersion(0);
        request.setName("杭州北辰供应链有限公司");
        request.setCreditCode("91330100ma2h0abc9x");

        service.update(10L, request);

        DomainEventEnvelope envelope = captureEvent();
        assertThat(envelope.getEventType()).isEqualTo("srm.supplier.updated.v1");
        assertThat(envelope.getTenantId()).isEqualTo(3L);
        assertThat(envelope.getPayload())
                .containsEntry("supplierId", 10L)
                .containsEntry("supplierNo", "S3-10")
                .containsEntry("name", "杭州北辰供应链有限公司")
                .containsEntry("taxNo", "91330100MA2H0ABC9X")
                .containsEntry("status", "APPROVED")
                .containsEntry("deleted", 0)
                .containsEntry("blacklisted", 0);
    }

    /** 暂停事件必须携带名称与税号，避免下游无法定位伙伴。 */
    @Test
    void shouldCarryIdentityFieldsOnSuspendedEvent() {
        assertStatusEvent("srm.supplier.suspended.v1", "SUSPENDED", "暂停合作");
    }

    /** 拉黑事件必须携带名称与税号。 */
    @Test
    void shouldCarryIdentityFieldsOnBlacklistedEvent() {
        assertStatusEvent("srm.supplier.blacklisted.v1", "BLACKLISTED", "重大合规风险");
    }

    /** 淘汰事件必须携带名称与税号。 */
    @Test
    void shouldCarryIdentityFieldsOnEliminatedEvent() {
        assertStatusEvent("srm.supplier.eliminated.v1", "ELIMINATED", "长期不合格");
    }

    /** 暂停恢复（SUSPENDED -> APPROVED）必须发布 srm.supplier.updated.v1 以便主数据恢复活跃状态。 */
    @Test
    void shouldPublishUpdatedEventOnResumeFromSuspended() {
        identity();
        SrmSupplier current = supplier("SUSPENDED");
        when(accessGuard.requireSupplier(10L)).thenReturn(current);
        when(supplierMapper.update(ArgumentMatchers.isNull(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        SrmRequests.StatusRequest request = new SrmRequests.StatusRequest();
        request.setVersion(0);
        request.setReason("恢复合作");

        service.resume(10L, request);

        DomainEventEnvelope envelope = captureEvent();
        assertThat(envelope.getEventType()).isEqualTo("srm.supplier.updated.v1");
        assertThat(envelope.getPayload())
                .containsEntry("supplierId", 10L)
                .containsEntry("status", "APPROVED")
                .containsEntry("blacklisted", 0);
    }

    private void assertStatusEvent(String eventType, String targetStatus, String reason) {
        identity();
        SrmSupplier current = supplier("APPROVED");
        when(accessGuard.requireSupplier(10L)).thenReturn(current);
        when(supplierMapper.update(ArgumentMatchers.isNull(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        SrmRequests.StatusRequest request = new SrmRequests.StatusRequest();
        request.setVersion(0);
        request.setReason(reason);

        switch (targetStatus) {
            case "SUSPENDED" -> service.suspend(10L, request);
            case "BLACKLISTED" -> service.blacklist(10L, request);
            case "ELIMINATED" -> service.eliminate(10L, request);
            default -> throw new IllegalArgumentException("未覆盖的状态：" + targetStatus);
        }

        DomainEventEnvelope envelope = captureEvent();
        assertThat(envelope.getEventType()).isEqualTo(eventType);
        int expectedBlacklisted = "BLACKLISTED".equals(targetStatus) ? 1 : 0;
        assertThat(envelope.getPayload())
                .containsEntry("supplierId", 10L)
                .containsEntry("supplierNo", "S3-10")
                .containsEntry("name", "杭州北辰供应链有限公司")
                .containsEntry("taxNo", "91330100MA2H0ABC9X")
                .containsEntry("status", targetStatus)
                .containsEntry("blacklisted", expectedBlacklisted)
                .containsEntry("reason", reason);
    }

    private DomainEventEnvelope captureEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(reliableMessageRelay).send(eq("srm-domain-out-0"), captor.capture(), eq(3L), anyString());
        assertThat(captor.getValue()).isInstanceOf(DomainEventEnvelope.class);
        return (DomainEventEnvelope) captor.getValue();
    }

    private SrmSupplier supplier(String status) {
        SrmSupplier supplier = new SrmSupplier();
        supplier.setId(10L);
        supplier.setTenantId(3L);
        supplier.setSupplierNo("S3-10");
        supplier.setName("杭州北辰供应链有限公司");
        supplier.setCreditCode("91330100MA2H0ABC9X");
        supplier.setStatus(status);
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
