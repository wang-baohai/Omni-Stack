package com.omni.crm.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.crm.dto.CrmRequests;
import com.omni.crm.dto.CrmViews;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** CRM 客户信用代码唯一守卫与删除事件单元测试。 */
@ExtendWith(MockitoExtension.class)
class CustomerCreditCodeUniquenessTest {

    /** 初始化 Lambda 查询/更新所需的 MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(CrmCustomer.class);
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

    /** 清理租户请求上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 为字段级权限校验提供更名与税号变更权限。 */
    @BeforeEach
    void authenticateForFieldPermissions() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", "n/a", List.of(new SimpleGrantedAuthority("crm:customer:rename"),
                new SimpleGrantedAuthority("crm:customer:tax-change"))));
    }

    /** 创建客户时必须规范化信用代码并发布携带统一载荷的创建事件。 */
    @Test
    void shouldNormalizeCreditCodeAndPublishCreateEvent() {
        identity();
        when(ownerResolver.resolveForCreate(null, "crm:customer:transfer"))
                .thenReturn(new CrmOwnerResolver.Owner(12L, 8L));
        when(customerMapper.selectCount(any())).thenReturn(0L);
        when(customerMapper.insert(any(CrmCustomer.class))).thenAnswer(invocation -> {
            CrmCustomer customer = invocation.getArgument(0);
            customer.setId(10L);
            return 1;
        });
        when(customerMapper.update(isNull(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CrmRequests.CreateCustomerRequest request = new CrmRequests.CreateCustomerRequest();
        request.setName("北京星晨科技有限公司");
        request.setCreditCode(" 91110000 ma01abcx ");

        CrmViews.CustomerVO result = customerService.create(request);

        ArgumentCaptor<CrmCustomer> captor = ArgumentCaptor.forClass(CrmCustomer.class);
        verify(customerMapper).insert(captor.capture());
        assertThat(captor.getValue().getCreditCode()).isEqualTo("91110000MA01ABCX");
        assertThat(captor.getValue().getCustomerNo()).isEqualTo("C3-10");
        assertThat(result.getCreditCode()).isNotBlank();
        verify(customerEventPublisher).publish(same(captor.getValue()), eq("CRM_CUSTOMER_CREATED"));
    }

    /** 信用代码已存在时必须在写库前返回 409。 */
    @Test
    void shouldRejectDuplicateCreditCodeBeforeInsert() {
        identity();
        when(ownerResolver.resolveForCreate(null, "crm:customer:transfer"))
                .thenReturn(new CrmOwnerResolver.Owner(12L, 8L));
        when(customerMapper.selectCount(any())).thenReturn(1L);
        CrmRequests.CreateCustomerRequest request = new CrmRequests.CreateCustomerRequest();
        request.setName("北京星晨科技有限公司");
        request.setCreditCode("91110000MA01ABCX");

        assertThatThrownBy(() -> customerService.create(request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(customerMapper, never()).insert(any(CrmCustomer.class));
        verify(customerEventPublisher, never()).publish(any(), any());
    }

    /** 并发建档撞上数据库唯一键时必须转换为业务 409。 */
    @Test
    void shouldTranslateConcurrentDuplicateOnInsert() {
        identity();
        when(ownerResolver.resolveForCreate(null, "crm:customer:transfer"))
                .thenReturn(new CrmOwnerResolver.Owner(12L, 8L));
        when(customerMapper.selectCount(any())).thenReturn(0L);
        when(customerMapper.insert(any(CrmCustomer.class)))
                .thenThrow(new DuplicateKeyException("uk_crm_customer_active_credit"));
        CrmRequests.CreateCustomerRequest request = new CrmRequests.CreateCustomerRequest();
        request.setName("北京星晨科技有限公司");
        request.setCreditCode("91110000MA01ABCX");

        assertThatThrownBy(() -> customerService.create(request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(customerEventPublisher, never()).publish(any(), any());
    }

    /** 更新信用代码时同样需要判重，且空值表示清空而非写入空串。 */
    @Test
    void shouldNormalizeCreditCodeOnUpdate() {
        identity();
        CrmCustomer current = new CrmCustomer();
        current.setId(10L);
        current.setTenantId(3L);
        current.setCreditCode("91110000MA01ABCX");
        when(accessGuard.requireCustomer(10L)).thenReturn(current);
        when(customerMapper.selectCount(any())).thenReturn(0L);
        when(customerMapper.update(isNull(), any())).thenReturn(1);
        when(ownerEnricher.enrichOne(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CrmRequests.UpdateCustomerRequest request = new CrmRequests.UpdateCustomerRequest();
        request.setVersion(0);
        request.setCreditCode(" 91310000 ma02defy ");

        customerService.update(10L, request);

        ArgumentCaptor<CrmCustomer> captor = ArgumentCaptor.forClass(CrmCustomer.class);
        verify(customerEventPublisher).publish(captor.capture(), eq("CRM_CUSTOMER_UPDATED"));
        assertThat(captor.getValue().getId()).isEqualTo(10L);
        verify(customerMapper).selectCount(any());
    }

    /** 删除客户必须补发 CRM_CUSTOMER_DELETED 事件驱动主数据收敛停用。 */
    @Test
    void shouldPublishDeletedEventOnCustomerDelete() {
        identity();
        CrmCustomer customer = new CrmCustomer();
        customer.setId(10L);
        customer.setTenantId(3L);
        customer.setCustomerNo("C3-10");
        customer.setName("北京星晨科技有限公司");
        customer.setCreditCode("91110000MA01ABCX");
        customer.setVersion(2);
        customer.setDeleted(0);
        when(accessGuard.requireCustomer(10L)).thenReturn(customer);
        when(opportunityMapper.countAllOpenByCustomer(10L)).thenReturn(0L);
        when(customerMapper.update(isNull(), any())).thenReturn(1);

        customerService.delete(10L, 2);

        ArgumentCaptor<CrmCustomer> captor = ArgumentCaptor.forClass(CrmCustomer.class);
        verify(customerEventPublisher).publish(captor.capture(), eq("CRM_CUSTOMER_DELETED"));
        assertThat(captor.getValue().getDeleted()).isEqualTo(1);
        assertThat(captor.getValue().getCustomerNo()).isEqualTo("C3-10");
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(12L, 3L, "sales"));
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "crm-credit-guard-test");
        assistant.setCurrentNamespace("com.omni.crm.credit." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
