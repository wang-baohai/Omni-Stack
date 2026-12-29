package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcFlightCost;
import com.omni.pricing.mapper.PrcAgreementQuotaMapper;
import com.omni.pricing.mapper.PrcAwbStockRangeMapper;
import com.omni.pricing.mapper.PrcFlightCostMapper;
import com.omni.pricing.mapper.PrcProductMapper;
import com.omni.pricing.mapper.PrcRateTariffMapper;
import com.omni.pricing.mapper.PrcSalesPolicyMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 航班变动成本分页展示字段与运价概览聚合单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PrcFlightCostServiceImplTest {

    @Mock
    private PrcFlightCostMapper flightCostMapper;
    @Mock
    private PrcProductMapper productMapper;
    @Mock
    private PrcSalesPolicyMapper policyMapper;
    @Mock
    private PrcRateTariffMapper tariffMapper;
    @Mock
    private PrcAgreementQuotaMapper quotaMapper;
    @Mock
    private PrcAwbStockRangeMapper awbStockMapper;

    @InjectMocks
    private PrcFlightCostServiceImpl service;

    @Test
    @SuppressWarnings("unchecked")
    void pageCostsShouldFormatDisplayChargeToOneDecimalAndKeepFourDecimalFields() {
        PrcFlightCost entity = new PrcFlightCost();
        entity.setId(5L);
        entity.setCarrierCode("CK");
        entity.setFlightNo("221");
        entity.setFlightDate(LocalDate.of(2026, 6, 15));
        entity.setDepAirportCode("PVG");
        entity.setActype("B77F");
        entity.setQuotaFlightChargeT1(new BigDecimal("18.25"));
        entity.setChargeSubtotal(new BigDecimal("128.4600"));
        entity.setVarCostSubtotal(new BigDecimal("42.125"));
        entity.setProfitSubtotal(new BigDecimal("86.335"));

        Page<PrcFlightCost> mockPage = new Page<>(1, 20, 1);
        mockPage.setRecords(List.of(entity));
        when(flightCostMapper.selectPage(any(Page.class), any())).thenReturn(mockPage);

        PageResult<PricingDtos.FlightCostItemVO> result = service.pageCosts(
                1, 20, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "ck", "221");
        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getRecords()).hasSize(1);
        PricingDtos.FlightCostItemVO item = result.getRecords().getFirst();
        assertThat(item.chargeSubtotalDisplay()).isEqualTo("128.5");
        assertThat(item.chargeSubtotal()).isEqualTo("128.4600");
        assertThat(item.quotaFlightChargeT1()).isEqualTo("18.2500");
        assertThat(item.varCostSubtotal()).isEqualTo("42.1250");
        assertThat(item.profitSubtotal()).isEqualTo("86.3350");
    }

    @Test
    void saveCostShouldRejectDuplicateFlightKeyWith409() {
        when(flightCostMapper.selectCount(any())).thenReturn(1L);
        PricingDtos.FlightCostSaveRequest req = new PricingDtos.FlightCostSaveRequest();
        req.setCarrierCode("CK");
        req.setFlightNo("221");
        req.setFlightDate(LocalDate.of(2026, 6, 15));
        req.setDepAirportCode("PVG");
        req.setChargeSubtotal(new BigDecimal("100.0000"));

        assertThatThrownBy(() -> service.saveCost(null, req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已存在");
    }

    @Test
    void getOverviewShouldAggregateAllCountersAndApplyTypeBreakdown() {
        when(productMapper.selectCount(any())).thenReturn(3L);
        when(policyMapper.selectCount(any())).thenReturn(5L, 3L, 2L);
        when(tariffMapper.selectCount(any())).thenReturn(12L);
        when(quotaMapper.selectCount(any())).thenReturn(4L);
        when(awbStockMapper.selectCount(any())).thenReturn(6L);
        when(flightCostMapper.selectCount(any())).thenReturn(8L);

        PricingDtos.PricingOverviewVO overview = service.getOverview();
        assertThat(overview.onlineProductCount()).isEqualTo(3L);
        assertThat(overview.activePolicyCount()).isEqualTo(5L);
        assertThat(overview.activeTariffCount()).isEqualTo(12L);
        assertThat(overview.activeQuotaCount()).isEqualTo(4L);
        assertThat(overview.activeAwbRangeCount()).isEqualTo(6L);
        assertThat(overview.flightCostCount()).isEqualTo(8L);
        assertThat(overview.policyCountByApplyType()).containsEntry("112", 3L).containsEntry("SPA", 2L);
    }
}
