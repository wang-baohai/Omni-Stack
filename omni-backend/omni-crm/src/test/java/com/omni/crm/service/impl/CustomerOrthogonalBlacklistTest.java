package com.omni.crm.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.crm.dto.CrmRequests;
import com.omni.crm.entity.CrmCustomer;
import com.omni.crm.mapper.CrmActivityMapper;
import com.omni.crm.mapper.CrmContactMapper;
import com.omni.crm.mapper.CrmCustomerMapper;
import com.omni.crm.mapper.CrmLeadConversionMapper;
import com.omni.crm.mapper.CrmLeadMapper;
import com.omni.crm.mapper.CrmOpportunityMapper;
import com.omni.crm.mapper.CrmOwnerChangeLogMapper;
import com.omni.crm.service.support.CrmCustomerEventPublisher;
import com.omni.crm.service.support.CrmOwnerEnricher;
import com.omni.crm.service.support.CrmOwnerResolver;
import com.omni.crm.service.support.CrmPermissionScopeExecutor;
import com.omni.crm.service.support.CrmRecordAccessGuard;
import com.omni.crm.service.support.MasterReferenceCheckClient;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CRM 客户正交黑名单与字段级权限单元测试。
 */
@ExtendWith(MockitoExtension.class)
class CustomerOrthogonalBlacklistTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "crm-orthogonal-blacklist-test");
        assistant.setCurrentNamespace("com.omni.crm.blacklist.CrmCustomerMapper");
        TableInfoHelper.initTableInfo(assistant, CrmCustomer.class);
    }

    @Mock private CrmCustomerMapper customerMapper;
    @Mock private CrmContactMapper contactMapper;
    @Mock private CrmOpportunityMapper opportunityMapper;
    @Mock private CrmActivityMapper activityMapper;
    @Mock private CrmLeadConversionMapper conversionMapper;
    @Mock private CrmLeadMapper leadMapper;
    @Mock private CrmOwnerChangeLogMapper ownerLogMapper;
    @Mock private CrmRecordAccessGuard accessGuard;
    @Mock private CrmOwnerResolver ownerResolver;
    @Mock private CrmOwnerEnricher ownerEnricher;
    @Mock private CrmPermissionScopeExecutor scopeExecutor;
    @Mock private ReliableMessageRelay reliableMessageRelay;
    @Mock private CrmCustomerEventPublisher customerEventPublisher;
    @Mock private MasterReferenceCheckClient masterReferenceCheck;
    @InjectMocks private CustomerServiceImpl customerService;

    /** 初始化租户上下文。 */
    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(12L, 3L, "sales"));
    }

    /** 清理上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 拉黑记录 pre_blacklist_status 与 blacklisted 标志并发布同步事件。 */
    @Test
    void shouldRecordPreStatusAndBlacklistedFlag() {
        CrmCustomer current = customer("ACTIVE", 0);
        CrmCustomer updated = customer("BLACKLISTED", 1);
        updated.setPreBlacklistStatus("ACTIVE");
        updated.setVersion(1);
        when(accessGuard.requireCustomer(10L)).thenReturn(current, updated);
        when(customerMapper.update(any(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CrmRequests.VersionRequest request = new CrmRequests.VersionRequest();
        request.setVersion(0);

        customerService.blacklist(10L, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<CrmCustomer>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(customerMapper).update(any(), captor.capture());
        assertThat(captor.getValue().getParamNameValuePairs().values())
                .contains("BLACKLISTED", "ACTIVE", 1);
        verify(customerEventPublisher).publish(same(updated), eq("CRM_CUSTOMER_UPDATED"));
    }

    /** 解禁精准恢复拉黑前状态（如 DORMANT）并清空 blacklisted 标志。 */
    @Test
    void shouldRestorePreBlacklistStatus() {
        CrmCustomer current = customer("BLACKLISTED", 1);
        current.setPreBlacklistStatus("DORMANT");
        current.setVersion(1);
        CrmCustomer restored = customer("DORMANT", 0);
        restored.setVersion(2);
        when(accessGuard.requireCustomer(10L)).thenReturn(current, restored);
        when(customerMapper.update(any(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CrmRequests.VersionRequest request = new CrmRequests.VersionRequest();
        request.setVersion(1);

        customerService.restoreFromBlacklist(10L, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<CrmCustomer>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(customerMapper).update(any(), captor.capture());
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains("DORMANT", 0);
        verify(customerEventPublisher).publish(same(restored), eq("CRM_CUSTOMER_UPDATED"));
    }

    /** 未授予 crm:customer:rename 时更名必须被服务层拒绝。 */
    @Test
    void shouldRejectRenameWithoutAuthority() {
        authenticate("crm:customer:list");
        when(accessGuard.requireCustomer(10L)).thenReturn(customer("ACTIVE", 0));
        CrmRequests.UpdateCustomerRequest request = new CrmRequests.UpdateCustomerRequest();
        request.setVersion(0);
        request.setName("新客户名称");

        assertThatThrownBy(() -> customerService.update(10L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
        verify(customerMapper, never()).update(any(), any());
    }

    /** 未授予 crm:customer:tax-change 时信用代码变更必须被拒绝。 */
    @Test
    void shouldRejectCreditCodeChangeWithoutAuthority() {
        authenticate("crm:customer:rename");
        CrmCustomer current = customer("ACTIVE", 0);
        current.setCreditCode("91110000MA01ABCX");
        when(accessGuard.requireCustomer(10L)).thenReturn(current);
        CrmRequests.UpdateCustomerRequest request = new CrmRequests.UpdateCustomerRequest();
        request.setVersion(0);
        request.setCreditCode("91110000MA01ABCDE");

        assertThatThrownBy(() -> customerService.update(10L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
        verify(customerMapper, never()).update(any(), any());
    }

    private CrmCustomer customer(String status, int blacklisted) {
        CrmCustomer customer = new CrmCustomer();
        customer.setId(10L);
        customer.setTenantId(3L);
        customer.setCustomerNo("C3-10");
        customer.setName("示例客户");
        customer.setStatus(status);
        customer.setBlacklisted(blacklisted);
        customer.setVersion(0);
        customer.setDeleted(0);
        return customer;
    }

    private void authenticate(String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", "n/a", java.util.Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new).toList()));
    }
}
