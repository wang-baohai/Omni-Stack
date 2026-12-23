package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.client.MasterWorkflowClient;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerChangeLog;
import com.omni.master.entity.MdPartnerChangeRequest;
import com.omni.master.entity.MdPartnerExtCode;
import com.omni.master.entity.MdPartnerLegalEntity;
import com.omni.master.entity.MdPartnerPolicy;
import com.omni.master.entity.MdPartnerRole;
import com.omni.master.entity.MdPartnerTaxProfile;
import com.omni.master.entity.MdSyncInbox;
import com.omni.master.mapper.MdPartnerChangeLogMapper;
import com.omni.master.mapper.MdPartnerChangeRequestMapper;
import com.omni.master.mapper.MdPartnerExtCodeMapper;
import com.omni.master.mapper.MdPartnerLegalEntityMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerRoleMapper;
import com.omni.master.mapper.MdPartnerTaxProfileMapper;
import com.omni.master.mapper.MdSyncInboxMapper;
import com.omni.master.service.PartnerLegalEntityService;
import com.omni.master.service.PartnerPolicyService;
import com.omni.master.service.PartnerProfileService;
import com.omni.master.service.support.MasterDomainEventPublisher;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 客商治理提交/审批/黑名单原态保持单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerGovernanceWorkflowTest {

    /** 初始Lambda 查询元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(MdPartner.class);
        init(MdPartnerChangeRequest.class);
        init(MdPartnerTaxProfile.class);
        init(MdPartnerLegalEntity.class);
        init(MdPartnerExtCode.class);
        init(MdPartnerRole.class);
        init(MdSyncInbox.class);
    }

    @Mock private MdPartnerMapper partnerMapper;
    @Mock private MdPartnerRoleMapper partnerRoleMapper;
    @Mock private MdPartnerChangeRequestMapper changeRequestMapper;
    @Mock private MdPartnerChangeLogMapper changeLogMapper;
    @Mock private MdPartnerTaxProfileMapper taxProfileMapper;
    @Mock private MdPartnerLegalEntityMapper partnerLegalEntityMapper;
    @Mock private MdPartnerExtCodeMapper extCodeMapper;
    @Mock private MdSyncInboxMapper inboxMapper;
    @Mock private PartnerPolicyService policyService;
    @Mock private PartnerLegalEntityService partnerLegalEntityService;
    @Mock private PartnerProfileService partnerProfileService;
    @Mock private MasterWorkflowClient workflowClient;
    @Mock private MasterDomainEventPublisher domainEventPublisher;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private PartnerGovernanceServiceImpl service;

    /** 初始化租户上下文。 */
    @BeforeEach
    void setUpIdentity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    /** 清理线程上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 更名字段缺少 master:partner:rename 权限时必403 拒绝且不触达策略与流程。 */
    @Test
    void shouldRejectRenameWithoutFieldAuthority() {
        authenticate("master:partner:list");
        when(partnerMapper.selectOne(any())).thenReturn(partner("Alpha"));
        when(partnerProfileService.defaultTaxProfile(10L)).thenReturn(null);
        MasterRequests.PartnerChangeSubmitRequest request = new MasterRequests.PartnerChangeSubmitRequest();
        request.setChangeType("ONBOARDING");
        request.setPartnerName("Beta");

        assertThatThrownBy(() -> service.submitChange(10L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        verify(policyService, never()).resolve(any(), any(), any(), any());
        verify(workflowClient, never()).start(any(), any());
    }

    /** 命中免审策略时直接生效并写字段级 Diff，不启动 Workflow。 */
    @Test
    void shouldApplyDirectlyWhenPolicyExempt() {
        authenticate("master:partner:rename", "master:partner:tax-change");
        MdPartner partner = partner("Alpha");
        when(partnerMapper.selectOne(any())).thenReturn(partner);
        when(partnerProfileService.defaultTaxProfile(10L)).thenReturn(null);
        MdPartnerPolicy exempt = policy("EXEMPT", "partner_onboarding", "[]", "[\"partnerName\"]");
        when(policyService.resolve(anyLong(), anyString(), anyString(), anyString())).thenReturn(exempt);
        when(partnerMapper.update(any(), any())).thenReturn(1);
        when(partnerRoleMapper.selectList(any())).thenReturn(List.of(role("CUSTOMER")));
        when(changeLogMapper.insert(any(MdPartnerChangeLog.class))).thenReturn(1);
        MasterRequests.PartnerChangeSubmitRequest request = new MasterRequests.PartnerChangeSubmitRequest();
        request.setChangeType("PROFILE_UPDATE");
        request.setPartnerName("Beta");

        MasterViews.PartnerChangeSubmitVO result = service.submitChange(10L, request);

        assertThat(result.getAction()).isEqualTo("APPLIED_DIRECT");
        assertThat(result.getChangedFields()).contains("partnerName");
        verify(partnerMapper).update(any(), any());
        verify(changeLogMapper).insert(any(MdPartnerChangeLog.class));
        verify(workflowClient, never()).currentModel(any(), any());
        verify(workflowClient, never()).start(any(), any());
    }

    /** 两阶段策略下提交准入变更必须生成变更单并启动 Workflow 审批。 */
    @Test
    void shouldCreateChangeRequestAndStartWorkflowWhenTwoStage() {
        authenticate("master:partner:rename", "master:partner:tax-change");
        MdPartner partner = partner("Alpha");
        when(partnerMapper.selectOne(any())).thenReturn(partner);
        when(partnerProfileService.defaultTaxProfile(10L)).thenReturn(null);
        MdPartnerPolicy twoStage = policy("TWO_STAGE", "partner_onboarding", "[]", "[\"partnerName\"]");
        when(policyService.resolve(anyLong(), anyString(), anyString(), anyString())).thenReturn(twoStage);
        when(workflowClient.currentModel(eq(1L), eq("partner_onboarding"))).thenReturn(R.ok(publishedModel()));
        MasterWorkflowClient.StartResponse startResponse = new MasterWorkflowClient.StartResponse();
        startResponse.setProcessInstanceId("pi-100");
        startResponse.setRequestId("wf-100");
        when(workflowClient.start(eq(1L), any(MasterWorkflowClient.StartRequest.class))).thenReturn(R.ok(startResponse));
        AtomicReference<MdPartnerChangeRequest> saved = new AtomicReference<>();
        when(changeRequestMapper.insert(any(MdPartnerChangeRequest.class))).thenAnswer(invocation -> {
            MdPartnerChangeRequest request = invocation.getArgument(0);
            request.setId(500L);
            saved.set(request);
            return 1;
        });
        when(changeRequestMapper.update(any(), any())).thenReturn(1);
        when(changeRequestMapper.selectOne(any())).thenAnswer(invocation -> saved.get());
        MasterRequests.PartnerChangeSubmitRequest request = new MasterRequests.PartnerChangeSubmitRequest();
        request.setChangeType("ONBOARDING");
        request.setPartnerCategory("AGENT");
        request.setRoleCode("CUSTOMER");
        request.setPartnerName("Beta");

        MasterViews.PartnerChangeSubmitVO result = service.submitChange(10L, request);

        assertThat(result.getAction()).isEqualTo("APPROVAL_SUBMITTED");
        assertThat(result.getChangeRequest()).isNotNull();
        assertThat(result.getChangeRequest().getId()).isEqualTo(500L);
        assertThat(result.getChangeRequest().getChangeType()).isEqualTo("ONBOARDING");
        assertThat(result.getChangedFields()).contains("partnerName");
        verify(changeRequestMapper).insert(any(MdPartnerChangeRequest.class));
        verify(workflowClient).start(eq(1L), any(MasterWorkflowClient.StartRequest.class));
        verify(partnerMapper, never()).update(any(), any());
    }

    /** 财务审补录必须校master:partner:finance-approve 并把补录写入变更单。 */
    @Test
    void shouldRecordFinanceSupplementOnApprovingRequest() {
        authenticate("master:partner:finance-approve");
        MdPartnerChangeRequest changeRequest = new MdPartnerChangeRequest();
        changeRequest.setId(600L);
        changeRequest.setTenantId(1L);
        changeRequest.setStatus("APPROVING");
        changeRequest.setVersion(0);
        changeRequest.setRequestNo("PCR-1-abc");
        when(changeRequestMapper.selectOne(any())).thenReturn(changeRequest);
        when(changeRequestMapper.update(any(), any())).thenReturn(1);
        MasterRequests.PartnerFinanceSupplementRequest request =
                new MasterRequests.PartnerFinanceSupplementRequest();
        request.setLegalEntityCode("LE-PILOT-01");
        request.setRoleCode("CUSTOMER");
        request.setFinanceAccountCode("FIN-001");
        request.setPaymentTermCode("NET30");

        MasterViews.PartnerChangeRequestVO result = service.financeSupplement(600L, request);

        assertThat(result.getId()).isEqualTo(600L);
        verify(changeRequestMapper).update(any(), any());
    }

    /** 拉黑仅切blacklisted 开关，不修改原 business_status；解禁同样保持原业务状态。 */
    @Test
    void shouldPreserveBusinessStatusAcrossBlacklistAndRestore() {
        authenticate("master:partner:blacklist");
        MdPartner before = partner("Alpha");
        before.setBusinessStatus("INACTIVE");
        MdPartner blacklisted = partner("Alpha");
        blacklisted.setBusinessStatus("INACTIVE");
        blacklisted.setBlacklisted(1);
        blacklisted.setVersion(1);
        when(partnerMapper.selectOne(any())).thenReturn(before, blacklisted);
        when(partnerMapper.update(any(), any())).thenReturn(1);
        when(partnerRoleMapper.selectList(any())).thenReturn(List.of(role("CUSTOMER")));
        when(changeLogMapper.insert(any(MdPartnerChangeLog.class))).thenReturn(1);
        MasterRequests.PartnerBlacklistRequest request = new MasterRequests.PartnerBlacklistRequest();
        request.setVersion(0);
        request.setReason("合规风险");

        MasterViews.PartnerVO blacklistResult = service.blacklist(10L, request);

        assertThat(blacklistResult.getBlacklisted()).isEqualTo(1);
        assertThat(blacklistResult.getBusinessStatus()).isEqualTo("INACTIVE");
        assertThat(blacklistResult.getApprovalStatus()).isEqualTo("APPROVED");

        MdPartner restored = partner("Alpha");
        restored.setBusinessStatus("INACTIVE");
        restored.setBlacklisted(0);
        restored.setVersion(3);
        MdPartner currentlyBlacklisted = partner("Alpha");
        currentlyBlacklisted.setBusinessStatus("INACTIVE");
        currentlyBlacklisted.setBlacklisted(1);
        currentlyBlacklisted.setVersion(2);
        when(partnerMapper.selectOne(any())).thenReturn(currentlyBlacklisted, restored);
        MasterRequests.VersionRequest restoreRequest = new MasterRequests.VersionRequest();
        restoreRequest.setVersion(2);

        MasterViews.PartnerVO restoreResult = service.restoreBlacklist(10L, restoreRequest);

        assertThat(restoreResult.getBlacklisted()).isEqualTo(0);
        assertThat(restoreResult.getBusinessStatus()).isEqualTo("INACTIVE");
    }

    /** 内部客商不允许拉黑。 */
    @Test
    void shouldRejectBlacklistingInternalPartner() {
        authenticate("master:partner:blacklist");
        MdPartner internal = partner("INT-PARTNER");
        internal.setIsInternal(1);
        when(partnerMapper.selectOne(any())).thenReturn(internal);
        MasterRequests.PartnerBlacklistRequest request = new MasterRequests.PartnerBlacklistRequest();
        request.setVersion(0);
        request.setReason("测试");

        assertThatThrownBy(() -> service.blacklist(10L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
        verify(partnerMapper, never()).update(any(), any());
    }

    private void authenticate(String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", "n/a", java.util.Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new).toList()));
    }

    private MdPartner partner(String name) {
        MdPartner partner = new MdPartner();
        partner.setId(10L);
        partner.setTenantId(1L);
        partner.setPartnerCode("P-10");
        partner.setPartnerName(name);
        partner.setNormalizedName(name.toLowerCase());
        partner.setPartnerType("COMPANY");
        partner.setPartnerCategory("DIRECT");
        partner.setBusinessSegment("DEFAULT");
        partner.setApprovalStatus("APPROVED");
        partner.setBusinessStatus("ACTIVE");
        partner.setBlacklisted(0);
        partner.setIsInternal(0);
        partner.setStatus(1);
        partner.setVersion(0);
        partner.setDeleted(0);
        return partner;
    }

    private MdPartnerPolicy policy(String mode, String workflowCategory, String requiredJson, String triggerJson) {
        MdPartnerPolicy policy = new MdPartnerPolicy();
        policy.setId(1L);
        policy.setTenantId(1L);
        policy.setBusinessSegment("DEFAULT");
        policy.setRoleCode("ALL");
        policy.setPartnerCategory("ALL");
        policy.setApprovalMode(mode);
        policy.setWorkflowCategory(workflowCategory);
        policy.setRequiredBeforeSubmitJson(requiredJson);
        policy.setReapprovalTriggerFieldsJson(triggerJson);
        policy.setExemptInternalPartner(1);
        policy.setCreditControlEnabled(1);
        policy.setStatus(1);
        return policy;
    }

    private MdPartnerRole role(String roleCode) {
        MdPartnerRole role = new MdPartnerRole();
        role.setRoleCode(roleCode);
        role.setStatus(1);
        return role;
    }

    private MasterWorkflowClient.PublishedModel publishedModel() {
        MasterWorkflowClient.PublishedModel model = new MasterWorkflowClient.PublishedModel();
        model.setId(77L);
        model.setModelKey("partner_onboarding_two_stage");
        model.setCategory("partner_onboarding");
        model.setStatus("PUBLISHED");
        return model;
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "partner-governance-test");
        assistant.setCurrentNamespace("com.omni.master.gov." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
