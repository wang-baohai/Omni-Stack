package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcRateTemplateL1;
import com.omni.pricing.entity.PrcRateTemplateL2;
import com.omni.pricing.mapper.PrcRateTemplateL1Mapper;
import com.omni.pricing.mapper.PrcRateTemplateL2Mapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * WP-P03-S02 二级运价元数据模板单元测试。
 */
@ExtendWith(MockitoExtension.class)
class RateTemplateServiceImplTest {

    @Mock
    private PrcRateTemplateL1Mapper l1Mapper;
    @Mock
    private PrcRateTemplateL2Mapper l2Mapper;

    @InjectMocks
    private RateTemplateServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void listTemplateTreeAndDeleteProtectionShouldWork() {
        PrcRateTemplateL1 l1 = new PrcRateTemplateL1();
        l1.setId(1L);
        l1.setTemplateCode("TPL-L1-INT");
        l1.setTemplateName("国际大类");
        l1.setDi("I");
        l1.setStatus("ACTIVE");

        PrcRateTemplateL2 l2 = new PrcRateTemplateL2();
        l2.setId(10L);
        l2.setL1Id(1L);
        l2.setTemplateCode("TPL-L2-MDBL");
        l2.setTemplateName("密度比模板");
        l2.setPricingMeth("MDBL");
        l2.setOptimalFlag(1);
        l2.setStatus("ACTIVE");

        when(l1Mapper.selectList(any())).thenReturn(List.of(l1));
        when(l2Mapper.selectList(any())).thenReturn(List.of(l2));

        List<PricingAgreementDtos.TemplateTreeVO> tree = service.listTemplateTree("I", "ACTIVE");
        assertThat(tree).hasSize(1);
        assertThat(tree.getFirst().children()).hasSize(1);
        assertThat(tree.getFirst().children().getFirst().pricingMeth()).isEqualTo("MDBL");

        when(l1Mapper.selectById(1L)).thenReturn(l1);
        when(l2Mapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.deleteL1(1L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("二级模板");
    }
}
