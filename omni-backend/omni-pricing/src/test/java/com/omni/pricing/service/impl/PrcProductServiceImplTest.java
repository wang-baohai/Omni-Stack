package com.omni.pricing.service.impl;

import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcProduct;
import com.omni.pricing.mapper.PrcProductMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 货运在线产品准入校验单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PrcProductServiceImplTest {

    @Mock
    private PrcProductMapper productMapper;

    @InjectMocks
    private PrcProductServiceImpl service;

    @Test
    void emptySphcdShouldDefaultToGenAndValidateOfflineAndVoyageFlights() {
        PrcProduct offline = new PrcProduct();
        offline.setProductCode("OLD");
        offline.setStatus("OFFLINE");
        when(productMapper.selectOne(any())).thenReturn(offline);

        PricingDtos.ProductValidateRequest reqOffline = new PricingDtos.ProductValidateRequest();
        reqOffline.setProductCode("OLD");
        assertThat(service.validateProduct(reqOffline).valid()).isFalse();

        PrcProduct online = new PrcProduct();
        online.setProductCode("FRESH");
        online.setStatus("ONLINE");
        online.setAllowedSplCodes("GEN,PER,COL");
        online.setAllowedCommodities("0008,0010");
        online.setAllowedVoyageFlightsJson("{\"PVG-LAX\":[\"CK221\",\"MU583\"]}");
        when(productMapper.selectOne(any())).thenReturn(online);

        // 空特货默认按 GEN 校验 => 放行
        PricingDtos.ProductValidateRequest ok = new PricingDtos.ProductValidateRequest();
        ok.setProductCode("FRESH");
        ok.setCommodityCode("0008");
        ok.setVoyageFlights(List.of("CK221"));
        assertThat(service.validateProduct(ok).valid()).isTrue();

        // 航段不在允许清单内 => 拦截
        PricingDtos.ProductValidateRequest badFlight = new PricingDtos.ProductValidateRequest();
        badFlight.setProductCode("FRESH");
        badFlight.setVoyageFlights(List.of("MU9999"));
        PricingDtos.ProductValidateResult flightRes = service.validateProduct(badFlight);
        assertThat(flightRes.valid()).isFalse();
        assertThat(flightRes.message()).contains("MU9999");

        // 不允许的特货代码 => 拦截
        PricingDtos.ProductValidateRequest badSpl = new PricingDtos.ProductValidateRequest();
        badSpl.setProductCode("FRESH");
        badSpl.setSphcd("DGR");
        assertThat(service.validateProduct(badSpl).valid()).isFalse();
    }
}
