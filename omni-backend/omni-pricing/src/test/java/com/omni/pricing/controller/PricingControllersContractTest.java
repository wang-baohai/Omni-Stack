package com.omni.pricing.controller;

import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcAwbStockRange;
import com.omni.pricing.service.AgreementQuotaService;
import com.omni.pricing.service.AwbStockService;
import com.omni.pricing.service.PrcFlightCostService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * WP-P01-S01 控制器分页与概览响应契约单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PricingControllersContractTest {

    @Mock
    private AgreementQuotaService agreementQuotaService;
    @Mock
    private AwbStockService awbStockService;
    @Mock
    private PrcFlightCostService flightCostService;

    @Test
    void controllersShouldReturnUnifiedPageResultAndOverviewContract() {
        AgreementQuotaController quotaController = new AgreementQuotaController(agreementQuotaService);
        AwbStockController awbController = new AwbStockController(awbStockService);
        FlightCostController flightCostController = new FlightCostController(flightCostService);
        PricingOverviewController overviewController = new PricingOverviewController(flightCostService);

        PrcAgreementQuota quota = new PrcAgreementQuota();
        quota.setAgreementNo("AGM-01");
        when(agreementQuotaService.pageQuotas(1, 20, "AGT001", "CONTRACT", "ACTIVE"))
                .thenReturn(new PageResult<>(List.of(quota), 1L, 20, 1));

        R<PageResult<PrcAgreementQuota>> quotaResp = quotaController.page(1, 20, "AGT001", "CONTRACT", "ACTIVE");
        assertThat(quotaResp.getCode()).isEqualTo(200);
        assertThat(quotaResp.getData().getTotal()).isEqualTo(1L);
        assertThat(quotaResp.getData().getRecords()).hasSize(1);

        PrcAwbStockRange range = new PrcAwbStockRange();
        range.setAwbPrefix("112");
        range.setTicketFrom(1000000);
        range.setTicketTo(1000999);
        when(awbStockService.pageRanges(1, 20, "AGT001", "I", "ACTIVE"))
                .thenReturn(new PageResult<>(List.of(range), 1L, 20, 1));

        R<PageResult<PrcAwbStockRange>> awbResp = awbController.page(1, 20, "AGT001", "I", "ACTIVE");
        assertThat(awbResp.getCode()).isEqualTo(200);
        assertThat(awbResp.getData().getRecords().getFirst().getTicketTo()).isEqualTo(1000999);

        PricingDtos.FlightCostItemVO costItem = new PricingDtos.FlightCostItemVO(
                1L, "CK", "221", LocalDate.of(2026, 6, 15), "PVG", "B77F",
                "18.0000", "128.4600", "128.5", "40.0000", "88.4600");
        when(flightCostService.pageCosts(1, 20, null, null, "CK", "221"))
                .thenReturn(new PageResult<>(List.of(costItem), 1L, 20, 1));

        R<PageResult<PricingDtos.FlightCostItemVO>> costResp = flightCostController.page(1, 20, null, null, "CK", "221");
        assertThat(costResp.getCode()).isEqualTo(200);
        assertThat(costResp.getData().getRecords().getFirst().chargeSubtotalDisplay()).isEqualTo("128.5");

        PricingDtos.PricingOverviewVO overview = new PricingDtos.PricingOverviewVO(
                3L, 4L, 10L, 2L, 5L, 7L, Map.of("112", 3L, "SPA", 1L));
        when(flightCostService.getOverview()).thenReturn(overview);

        R<PricingDtos.PricingOverviewVO> overviewResp = overviewController.overview();
        assertThat(overviewResp.getCode()).isEqualTo(200);
        assertThat(overviewResp.getData().onlineProductCount()).isEqualTo(3L);
        assertThat(overviewResp.getData().flightCostCount()).isEqualTo(7L);
    }
}
