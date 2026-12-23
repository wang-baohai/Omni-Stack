package com.omni.crm.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.crm.dto.CrmRequests;
import com.omni.crm.entity.CrmCustomer;
import com.omni.crm.entity.CrmLead;
import com.omni.crm.mapper.CrmActivityMapper;
import com.omni.crm.mapper.CrmContactMapper;
import com.omni.crm.mapper.CrmCustomerMapper;
import com.omni.crm.mapper.CrmLeadConversionMapper;
import com.omni.crm.mapper.CrmLeadMapper;
import com.omni.crm.mapper.CrmOpportunityMapper;
import com.omni.crm.mapper.CrmOpportunityStageHistoryMapper;
import com.omni.crm.mapper.CrmOwnerChangeLogMapper;
import com.omni.crm.mapper.CrmPipelineStageMapper;
import com.omni.crm.service.CrmTenantInitializer;
import com.omni.crm.service.support.CrmCustomerEventPublisher;
import com.omni.crm.service.support.CrmOwnerEnricher;
import com.omni.crm.service.support.CrmOwnerResolver;
import com.omni.crm.service.support.CrmRecordAccessGuard;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 线索转客户同步事件单元测试。 */
@ExtendWith(MockitoExtension.class)
class LeadConversionSyncEventTest {

    /** 初始化 Lambda 查询/更新所需的 MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(CrmCustomer.class);
        init(CrmLead.class);
    }

    @Mock private CrmLeadMapper leadMapper;
    @Mock private CrmLeadConversionMapper conversionMapper;
    @Mock private CrmCustomerMapper customerMapper;
    @Mock private CrmContactMapper contactMapper;
    @Mock private CrmOpportunityMapper opportunityMapper;
    @Mock private CrmOpportunityStageHistoryMapper opportunityHistoryMapper;
    @Mock private CrmPipelineStageMapper stageMapper;
    @Mock private CrmActivityMapper activityMapper;
    @Mock private CrmOwnerChangeLogMapper ownerLogMapper;
    @Mock private CrmRecordAccessGuard accessGuard;
    @Mock private CrmOwnerResolver ownerResolver;
    @Mock private CrmOwnerEnricher ownerEnricher;
    @Mock private CrmTenantInitializer tenantInitializer;
    @Mock private ReliableMessageRelay reliableMessageRelay;
    @Mock private CrmCustomerEventPublisher customerEventPublisher;
    @InjectMocks private LeadServiceImpl leadService;

    /** 清理租户请求上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** CREATE 模式新建客户必须在同事务内发布客户创建事件供 omni-master 收敛。 */
    @Test
    void shouldPublishCustomerCreatedEventWhenConvertingWithCreateMode() {
        identity();
        CrmLead lead = new CrmLead();
        lead.setId(100L);
        lead.setTenantId(3L);
        lead.setCompanyName("杭州北辰供应链有限公司");
        lead.setPhone("0571-88001100");
        lead.setOwnerUserId(12L);
        lead.setOwnerUnitId(8L);
        when(customerMapper.insert(any(CrmCustomer.class))).thenAnswer(invocation -> {
            CrmCustomer customer = invocation.getArgument(0);
            customer.setId(300L);
            return 1;
        });
        when(customerMapper.update(isNull(), any())).thenReturn(1);
        CrmRequests.ConvertLeadRequest request = new CrmRequests.ConvertLeadRequest();
        request.setCustomerMode("CREATE");

        CrmCustomer customer = ReflectionTestUtils.invokeMethod(
                leadService, "resolveCustomer", lead, request);

        assertThat(customer).isNotNull();
        assertThat(customer.getId()).isEqualTo(300L);
        assertThat(customer.getCustomerNo()).isEqualTo("C3-300");
        verify(customerEventPublisher).publish(same(customer), eq("CRM_CUSTOMER_CREATED"));
    }

    /** LINK 模式复用既有客户时不得重复发布客户创建事件。 */
    @Test
    void shouldNotPublishCustomerCreatedEventWhenLinkingExistingCustomer() {
        identity();
        CrmLead lead = new CrmLead();
        lead.setId(100L);
        lead.setTenantId(3L);
        CrmCustomer existing = new CrmCustomer();
        existing.setId(300L);
        when(customerMapper.selectVisibleForUpdate(300L)).thenReturn(existing);
        CrmRequests.ConvertLeadRequest request = new CrmRequests.ConvertLeadRequest();
        request.setCustomerMode("LINK");
        request.setCustomerId(300L);

        CrmCustomer customer = ReflectionTestUtils.invokeMethod(
                leadService, "resolveCustomer", lead, request);

        assertThat(customer).isSameAs(existing);
        verifyNoInteractions(customerEventPublisher);
        verify(customerMapper, never()).insert(any(CrmCustomer.class));
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(12L, 3L, "sales"));
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "crm-lead-sync-test");
        assistant.setCurrentNamespace("com.omni.crm.lead.sync." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
