package com.omni.sales.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.finance.ApprovedTaxProjection;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.sales.client.CrmInternalClient;
import com.omni.sales.client.MasterInternalClient;
import com.omni.sales.mapper.SalOrderLineMapper;
import com.omni.sales.mapper.SalOrderMapper;
import com.omni.sales.mapper.SalQuoteLineMapper;
import com.omni.sales.mapper.SalQuoteMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * WP-MDM-03-S02：验证 CRM 客户未映射时返回带结构化标识的 409 异常。
 */
@ExtendWith(MockitoExtension.class)
class SalesMasterMappingErrorTest {

    @Mock
    private SalQuoteMapper quoteMapper;
    @Mock
    private SalQuoteLineMapper quoteLineMapper;
    @Mock
    private SalOrderMapper orderMapper;
    @Mock
    private SalOrderLineMapper orderLineMapper;
    @Mock
    private CrmInternalClient crmClient;
    @Mock
    private MasterInternalClient masterClient;
    @Mock
    private ProjectOrderAccess projectAccess;
    @Mock
    private ApprovedTaxProjection taxes;

    @InjectMocks
    private SalesOrderServiceImpl service;

    @Test
    void resolveCustomerPartnerThrowsStructured409WhenMappingMissing() throws Exception {
        when(masterClient.resolve(1L, 1L, "CRM", "CUSTOMER", "42"))
                .thenReturn(R.fail(404, "not found"));

        Method method = SalesOrderServiceImpl.class.getDeclaredMethod("resolveCustomerPartner", Long.class, Long.class);
        method.setAccessible(true);

        assertThatThrownBy(() -> {
            try {
                method.invoke(service, 1L, 42L);
            } catch (InvocationTargetException ex) {
                throw ex.getCause();
            }
        })
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException biz = (BusinessException) ex;
                    assertThat(biz.getCode()).isEqualTo(409);
                    assertThat(biz.getMessage()).contains("MASTER_MAPPING_MISSING:CRM:CUSTOMER:42");
                });
    }
}
