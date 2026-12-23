package com.omni.sales.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.erp.OrderOpeningStore;
import com.omni.common.service.finance.ApprovedTaxProjection;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.sales.client.CrmInternalClient;
import com.omni.sales.client.FinanceInternalClient;
import com.omni.sales.client.MasterInternalClient;
import com.omni.sales.dto.SalesDtos;
import com.omni.sales.entity.SalOrder;
import com.omni.sales.entity.SalOrderLine;
import com.omni.sales.entity.SalQuote;
import com.omni.sales.entity.SalQuoteLine;
import com.omni.sales.mapper.SalOrderLineMapper;
import com.omni.sales.mapper.SalOrderMapper;
import com.omni.sales.mapper.SalQuoteLineMapper;
import com.omni.sales.mapper.SalQuoteMapper;
import feign.FeignException;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 销售下单信控冻结集成单元测试（经由公开 confirmQuote 入口验证确定性幂等键、内部客商豁免与拦截语义）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SalesCreditFreezeIntegrationTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        for (Class<?> entity : List.of(SalQuote.class, SalQuoteLine.class, SalOrder.class, SalOrderLine.class)) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                    new MybatisConfiguration(), "sales-credit-test");
            assistant.setCurrentNamespace("com.omni.sales.credit." + entity.getSimpleName());
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Mock private SalQuoteMapper quoteMapper;
    @Mock private SalQuoteLineMapper quoteLineMapper;
    @Mock private SalOrderMapper orderMapper;
    @Mock private SalOrderLineMapper orderLineMapper;
    @Mock private CrmInternalClient crmClient;
    @Mock private MasterInternalClient masterClient;
    @Mock private FinanceInternalClient financeInternalClient;
    @Mock private ProjectOrderAccess projectAccess;
    @Mock private ApprovedTaxProjection taxes;
    @Mock private OrderOpeningStore openingStore;
    @InjectMocks private SalesOrderServiceImpl service;

    /** 准备标准已审批外部客户的报价确认上下文。 */
    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(10L, 1L, "sales-user"));
        SalQuote quote = new SalQuote();
        quote.setId(50L);
        quote.setTenantId(1L);
        quote.setLegalEntityCode("LE-PILOT-01");
        quote.setOpportunityId(7L);
        quote.setPartnerId(2L);
        quote.setStatus("DRAFT");
        quote.setCurrencyCode("CNY");
        quote.setTotalAmount(new BigDecimal("100.00"));
        quote.setVersion(0);
        when(quoteMapper.selectForUpdate(1L, 50L)).thenReturn(quote);
        when(orderMapper.selectOne(any())).thenReturn(null);
        when(masterClient.legalEntityAccess(1L, 1L, 10L, "LE-PILOT-01")).thenReturn(R.ok(true));

        CrmInternalClient.OpportunitySummary opp = new CrmInternalClient.OpportunitySummary();
        opp.setId(7L);
        opp.setStatus("OPEN");
        when(crmClient.opportunity(1L, 1L, 7L)).thenReturn(R.ok(opp));

        SalQuoteLine qLine = new SalQuoteLine();
        qLine.setId(60L);
        qLine.setLineNo(1);
        qLine.setSkuId(1L);
        qLine.setSkuCode("SKU-1");
        qLine.setSkuName("商品1");
        qLine.setUnit("PCS");
        qLine.setQuantity(BigDecimal.ONE);
        qLine.setUnitPrice(new BigDecimal("100.00"));
        qLine.setDiscountRate(BigDecimal.ZERO);
        qLine.setTotalAmount(new BigDecimal("100.00"));
        when(quoteLineMapper.selectList(any())).thenReturn(List.of(qLine));

        when(masterClient.partner(1L, 1L, 2L)).thenReturn(R.ok(partner(0)));
        when(masterClient.partnerLegalEntityBinding(1L, 1L, 2L, "LE-PILOT-01", "CUSTOMER"))
                .thenReturn(R.ok(binding(0)));

        FinanceInternalClient.OverdueSummary overdue = new FinanceInternalClient.OverdueSummary();
        overdue.setBlockTriggered(false);
        when(financeInternalClient.overdueSummary(1L, 1L, "LE-PILOT-01", 2L)).thenReturn(R.ok(overdue));

        when(orderMapper.insert(any(SalOrder.class))).thenAnswer(inv -> {
            SalOrder ord = inv.getArgument(0);
            ord.setId(9L);
            return 1;
        });
        when(orderMapper.update(eq(null), any())).thenReturn(1);
        when(orderLineMapper.selectList(any())).thenReturn(List.of());
    }

    /** 清理线程上下文。 */
    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    /** 确认报价时信控冻结必须携带基于 quoteId 的确定性幂等键 SO_FREEZE:Q{quoteId}:{confirmRequestId}。 */
    @Test
    void confirmQuoteShouldFreezeWithQuoteScopedIdempotencyKey() {
        FinanceInternalClient.CreditFreezeResult result = new FinanceInternalClient.CreditFreezeResult();
        result.setAllowed(true);
        result.setManaged(true);
        when(financeInternalClient.precheckAndFreeze(eq(1L), any())).thenReturn(R.ok(result));

        SalesDtos.OrderView view = service.confirmQuote(1L, 50L, confirmRequest("req-1"));

        assertThat(view.getId()).isEqualTo(9L);
        ArgumentCaptor<FinanceInternalClient.CreditFreezeRequest> captor =
                ArgumentCaptor.forClass(FinanceInternalClient.CreditFreezeRequest.class);
        verify(financeInternalClient).precheckAndFreeze(eq(1L), captor.capture());
        assertThat(captor.getValue().getActionId()).isEqualTo("SO_FREEZE:Q50:req-1");
        assertThat(captor.getValue().getSourceType()).isEqualTo("SALES_ORDER");
        assertThat(captor.getValue().getSourceId()).isEqualTo(9L);
        assertThat(captor.getValue().getOrderId()).isEqualTo(9L);
        assertThat(captor.getValue().getAmount()).isEqualByComparingTo("100.00");
    }

    /** 内部客商（isInternal=1）确认下单必须豁免信控冻结。 */
    @Test
    void confirmQuoteShouldSkipCreditFreezeForInternalPartner() {
        when(masterClient.partner(1L, 1L, 2L)).thenReturn(R.ok(partner(1)));
        when(masterClient.partnerLegalEntityBinding(1L, 1L, 2L, "LE-PILOT-01", "CUSTOMER"))
                .thenReturn(R.ok(binding(1)));

        SalesDtos.OrderView view = service.confirmQuote(1L, 50L, confirmRequest("req-internal"));

        assertThat(view.getId()).isEqualTo(9L);
        verify(financeInternalClient, never()).precheckAndFreeze(any(), any());
    }

    /** 未授权法人确认报价必须返回 403。 */
    @Test
    void confirmQuoteShouldRejectUnauthorizedLegalEntity() {
        when(masterClient.legalEntityAccess(1L, 1L, 10L, "LE-PILOT-01")).thenReturn(R.ok(false));

        assertThatThrownBy(() -> service.confirmQuote(1L, 50L, confirmRequest("req-unauth")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
    }

    /** 预检拒绝时必须阻断成单并返回 409 CREDIT_INSUFFICIENT。 */
    @Test
    void confirmQuoteShouldBlockOrderWhenCreditInsufficient() {
        FinanceInternalClient.CreditFreezeResult result = new FinanceInternalClient.CreditFreezeResult();
        result.setAllowed(false);
        result.setManaged(true);
        result.setReason("CREDIT_INSUFFICIENT");
        when(financeInternalClient.precheckAndFreeze(eq(1L), any())).thenReturn(R.ok(result));

        assertThatThrownBy(() -> service.confirmQuote(1L, 50L, confirmRequest("req-1")))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getCode()).isEqualTo(409);
                    assertThat(business.getMessage()).contains("CREDIT_INSUFFICIENT");
                });
    }

    /** 信控服务不可用时按 503 失败关闭。 */
    @Test
    void confirmQuoteShouldFailClosedWhenFinanceUnavailable() {
        when(financeInternalClient.precheckAndFreeze(eq(1L), any()))
                .thenThrow(mock(FeignException.class));

        assertThatThrownBy(() -> service.confirmQuote(1L, 50L, confirmRequest("req-1")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);
    }

    private SalesDtos.ConfirmRequest confirmRequest(String requestId) {
        SalesDtos.ConfirmRequest req = new SalesDtos.ConfirmRequest();
        req.setConfirmRequestId(requestId);
        return req;
    }

    private MasterInternalClient.PartnerSummary partner(int internal) {
        MasterInternalClient.PartnerSummary p = new MasterInternalClient.PartnerSummary();
        p.setId(2L);
        p.setStatus(1);
        p.setApprovalStatus("APPROVED");
        p.setBusinessStatus("ACTIVE");
        p.setBlacklisted(0);
        p.setIsInternal(internal);
        p.setRoles(List.of("CUSTOMER"));
        return p;
    }

    private MasterInternalClient.PartnerLegalEntityBinding binding(int internal) {
        MasterInternalClient.PartnerLegalEntityBinding b = new MasterInternalClient.PartnerLegalEntityBinding();
        b.setPartnerId(2L);
        b.setBound(true);
        b.setCooperationStatus("ACTIVE");
        b.setSettlementMode("CREDIT");
        b.setIsInternal(internal);
        return b;
    }
}
