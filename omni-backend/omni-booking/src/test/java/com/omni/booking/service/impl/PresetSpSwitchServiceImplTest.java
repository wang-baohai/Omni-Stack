package com.omni.booking.service.impl;

import com.omni.booking.client.WorkflowInternalClient;
import com.omni.booking.entity.BkgPresetSpSwitch;
import com.omni.booking.entity.BkgPresetSpSwitchDetail;
import com.omni.booking.mapper.BkgPresetSpSwitchDetailMapper;
import com.omni.booking.mapper.BkgPresetSpSwitchMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 预设销售开关优先级（航班级 > 航段级、最新审批优先、按政策码去重与班期匹配）单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PresetSpSwitchServiceImplTest {

    @Mock
    private BkgPresetSpSwitchMapper switchMapper;
    @Mock
    private BkgPresetSpSwitchDetailMapper detailMapper;
    @Mock
    private WorkflowInternalClient workflowInternalClient;

    @InjectMocks
    private PresetSpSwitchServiceImpl service;

    @Test
    void findLatestApprovedDetailsShouldPrioritizeFlightLevelAndLatestApprovalAndDeduplicate() {
        // 2026-06-01 是周一（weekday=1）
        LocalDate monday = LocalDate.of(2026, 6, 1);

        BkgPresetSpSwitch legLevel = new BkgPresetSpSwitch();
        legLevel.setId(1L);
        legLevel.setDepAirportCode("PVG");
        legLevel.setArrAirportCode("LAX");
        legLevel.setCarrierCodes("CK,MU");
        legLevel.setFlightNo(null); // 航段级
        legLevel.setWeekdays("1,2,3,4,5");
        legLevel.setApprovedTime(LocalDateTime.of(2026, 5, 20, 10, 0));

        BkgPresetSpSwitch flightLevelOld = new BkgPresetSpSwitch();
        flightLevelOld.setId(2L);
        flightLevelOld.setDepAirportCode("PVG");
        flightLevelOld.setArrAirportCode("LAX");
        flightLevelOld.setCarrierCodes("CK");
        flightLevelOld.setFlightNo("221"); // 航班级（较早审批）
        flightLevelOld.setWeekdays("1,3,5");
        flightLevelOld.setApprovedTime(LocalDateTime.of(2026, 5, 10, 10, 0));

        BkgPresetSpSwitch flightLevelNew = new BkgPresetSpSwitch();
        flightLevelNew.setId(3L);
        flightLevelNew.setDepAirportCode("PVG");
        flightLevelNew.setArrAirportCode("LAX");
        flightLevelNew.setCarrierCodes("CK");
        flightLevelNew.setFlightNo("221"); // 航班级（最新审批）
        flightLevelNew.setWeekdays("1,2,3,4,5,6,7");
        flightLevelNew.setApprovedTime(LocalDateTime.of(2026, 5, 25, 10, 0));

        when(switchMapper.selectList(any())).thenReturn(List.of(legLevel, flightLevelOld, flightLevelNew));

        BkgPresetSpSwitchDetail dNew = detail(30L, 3L, "STD_112", "CLOSED");
        BkgPresetSpSwitchDetail dOld = detail(20L, 2L, "STD_112", "OPEN");
        BkgPresetSpSwitchDetail dLeg = detail(10L, 1L, "CONTRACT", "OPEN");

        // 排序后依次查询 id=3 -> id=2 -> id=1
        when(detailMapper.selectList(any())).thenReturn(List.of(dNew), List.of(dOld), List.of(dLeg));

        List<BkgPresetSpSwitchDetail> result = service.findLatestApprovedDetails("CK", "221", monday, "PVG", "LAX", "112");
        assertThat(result).hasSize(2);
        // STD_112 应取 id=3（航班级最新审批：CLOSED），不被 id=2 覆盖
        assertThat(result).anyMatch(d -> "STD_112".equals(d.getSalesPolicyCode()) && "CLOSED".equals(d.getSaleStatus()));
        // CONTRACT 由航段级补充
        assertThat(result).anyMatch(d -> "CONTRACT".equals(d.getSalesPolicyCode()) && "OPEN".equals(d.getSaleStatus()));
    }

    private BkgPresetSpSwitchDetail detail(Long id, Long pid, String policy, String status) {
        BkgPresetSpSwitchDetail d = new BkgPresetSpSwitchDetail();
        d.setId(id);
        d.setPresetSwitchId(pid);
        d.setSalesPolicyCode(policy);
        d.setSaleStatus(status);
        return d;
    }
}
