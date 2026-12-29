package com.omni.booking.service.impl;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgEmbargoAirport;
import com.omni.booking.entity.BkgEmbargoRule;
import com.omni.booking.mapper.BkgApproveRuleMapper;
import com.omni.booking.mapper.BkgAutoConfirmRuleMapper;
import com.omni.booking.mapper.BkgCharterCabinMapper;
import com.omni.booking.mapper.BkgEmbargoAirportMapper;
import com.omni.booking.mapper.BkgEmbargoRuleMapper;
import com.omni.booking.service.BookingMasterConfigService;
import com.omni.common.core.result.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 双层禁运（航站+航段+特货组展开）与包舱判定单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingRuleServiceImplTest {

    @Mock
    private BkgEmbargoRuleMapper embargoRuleMapper;
    @Mock
    private BkgEmbargoAirportMapper embargoAirportMapper;
    @Mock
    private BookingMasterConfigService masterConfigService;
    @Mock
    private BkgCharterCabinMapper charterCabinMapper;
    @Mock
    private BkgApproveRuleMapper approveRuleMapper;
    @Mock
    private BkgAutoConfirmRuleMapper autoConfirmRuleMapper;

    @InjectMocks
    private BookingRuleServiceImpl service;

    @Test
    void doMatchEmbargoShouldBlockMatchedAndAllowUnmatched() {
        when(embargoAirportMapper.selectList(any())).thenReturn(List.of());
        BkgEmbargoRule rule = new BkgEmbargoRule();
        rule.setRuleName("浦东禁运锂电池");
        rule.setAirportCodes("PVG,SHA");
        rule.setSphcd("ELI,REX");
        rule.setReason("安保升级禁运");
        rule.setEffectiveDate(LocalDate.of(2026, 1, 1));
        rule.setStatus("ENABLED");
        when(embargoRuleMapper.selectList(any())).thenReturn(List.of(rule));

        BookingSpaceDtos.EmbargoMatchQuery hit = new BookingSpaceDtos.EmbargoMatchQuery();
        hit.setAirportCodes(List.of("PEK", "PVG", "LAX"));
        hit.setSphcd("GEN,REX");
        hit.setFlightDate(LocalDate.of(2026, 6, 1));
        assertThatThrownBy(() -> service.doMatchEmbargo(hit))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("安保升级禁运");

        BookingSpaceDtos.EmbargoMatchQuery safe = new BookingSpaceDtos.EmbargoMatchQuery();
        safe.setAirportCodes(List.of("PEK", "PVG", "LAX"));
        safe.setSphcd("GEN,PER");
        safe.setFlightDate(LocalDate.of(2026, 6, 1));
        assertThatCode(() -> service.doMatchEmbargo(safe)).doesNotThrowAnyException();
    }

    @Test
    void doMatchEmbargoShouldCheckAirportEmbargoWithSplGroupExpansionFirst() {
        BkgEmbargoAirport apRule = new BkgEmbargoAirport();
        apRule.setEmbargoAirportCode("FRA");
        apRule.setApplySplGroupCode("DGR_ALL");
        apRule.setEmbargoMessage("法兰克福航站禁运全类危险品");
        apRule.setEffectiveDate(LocalDate.of(2026, 1, 1));
        apRule.setStatus("ENABLED");
        when(embargoAirportMapper.selectList(any())).thenReturn(List.of(apRule));
        when(masterConfigService.expandSplGroupCodes("DGR_ALL")).thenReturn(Set.of("DGR", "RLI", "ELM"));

        BookingSpaceDtos.EmbargoMatchQuery q = new BookingSpaceDtos.EmbargoMatchQuery();
        q.setAirportCodes(List.of("PVG", "FRA"));
        q.setSphcd("ELM");
        q.setFlightDate(LocalDate.of(2026, 6, 1));
        assertThatThrownBy(() -> service.doMatchEmbargo(q))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("法兰克福航站禁运全类危险品");
    }

    @Test
    void isCharterFlightShouldReturnTrueWhenEnabledRecordExists() {
        when(charterCabinMapper.selectCount(any())).thenReturn(1L);
        assertThat(service.isCharterFlight("CK", "221", "PVG", "FRA", LocalDate.of(2026, 6, 1))).isTrue();
    }
}
