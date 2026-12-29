package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAwbStockRange;
import com.omni.pricing.mapper.PrcAwbStockRangeMapper;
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
 * 112 运单票证池号段重叠与归属校验单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AwbStockServiceImplTest {

    @Mock
    private PrcAwbStockRangeMapper stockRangeMapper;

    @InjectMocks
    private AwbStockServiceImpl service;

    @Test
    void saveRangeShouldRejectOverlapWith409() {
        when(stockRangeMapper.selectCount(any())).thenReturn(1L);
        PricingDtos.AwbStockRangeSaveRequest req = new PricingDtos.AwbStockRangeSaveRequest();
        req.setAwbPrefix("112");
        req.setTicketFrom(1000000);
        req.setTicketTo(1000500);
        req.setAgentSixCode("AGT001");
        req.setDi("I");

        assertThatThrownBy(() -> service.saveRange(null, req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("重叠");
    }

    @Test
    void validateAwbShouldCheckAgentDiAndFrozenStatus() {
        PrcAwbStockRange active = new PrcAwbStockRange();
        active.setAwbPrefix("112");
        active.setTicketFrom(1000000);
        active.setTicketTo(1099999);
        active.setAgentSixCode("AGT001");
        active.setDi("I");
        active.setStatus("ACTIVE");
        when(stockRangeMapper.selectOne(any())).thenReturn(active);

        PricingDtos.AwbValidateRequest ok = new PricingDtos.AwbValidateRequest();
        ok.setAwbPrefix("112");
        ok.setAwbNo("10000012");
        ok.setAgentSixCode("AGT001");
        ok.setDi("I");
        assertThat(service.validateAwb(ok).valid()).isTrue();

        PricingDtos.AwbValidateRequest wrongAgent = new PricingDtos.AwbValidateRequest();
        wrongAgent.setAwbPrefix("112");
        wrongAgent.setAwbNo("10000012");
        wrongAgent.setAgentSixCode("AGT999");
        wrongAgent.setDi("I");
        assertThatThrownBy(() -> service.validateAwb(wrongAgent))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("归属代理不匹配");

        PricingDtos.AwbValidateRequest wrongDi = new PricingDtos.AwbValidateRequest();
        wrongDi.setAwbPrefix("112");
        wrongDi.setAwbNo("10000012");
        wrongDi.setAgentSixCode("AGT001");
        wrongDi.setDi("D");
        assertThatThrownBy(() -> service.validateAwb(wrongDi))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("DI");

        active.setStatus("FROZEN");
        assertThatThrownBy(() -> service.validateAwb(ok))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("冻结");
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageRangesShouldReturnPageResultWithNormalizedPaging() {
        PrcAwbStockRange range = new PrcAwbStockRange();
        range.setId(2L);
        range.setAwbPrefix("112");
        range.setTicketFrom(1000000);
        range.setTicketTo(1099999);
        range.setAgentSixCode("AGT001");
        range.setDi("I");
        range.setStatus("ACTIVE");

        Page<PrcAwbStockRange> mockPage = new Page<>(1, 20, 1);
        mockPage.setRecords(List.of(range));
        when(stockRangeMapper.selectPage(any(Page.class), any())).thenReturn(mockPage);

        PageResult<PrcAwbStockRange> result = service.pageRanges(-1, 20, "agt001", "i", "active");
        assertThat(result.getCurrent()).isEqualTo(1L);
        assertThat(result.getSize()).isEqualTo(20L);
        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().getFirst().getTicketFrom()).isEqualTo(1000000);
    }
}
