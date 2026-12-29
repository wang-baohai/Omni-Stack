package com.omni.booking.service.impl;

import com.omni.booking.entity.BkgAirRouteControl;
import com.omni.booking.entity.BkgCharterCabin;
import com.omni.booking.entity.BkgDataPermission;
import com.omni.booking.entity.BkgMarketingOffice;
import com.omni.booking.entity.BkgUserSetting;
import com.omni.booking.mapper.BkgAirRouteControlMapper;
import com.omni.booking.mapper.BkgCharterCabinMapper;
import com.omni.booking.mapper.BkgCharterCompanyUserMapper;
import com.omni.booking.mapper.BkgDataPermissionMapper;
import com.omni.booking.mapper.BkgMarketingOfficeMapper;
import com.omni.booking.mapper.BkgUserSettingMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 营销域航线权限与包舱豁免服务单元测试。
 *
 * @author Omni-Stack Team
 */
@ExtendWith(MockitoExtension.class)
class BookingPermissionServiceImplTest {

    @Mock private BkgUserSettingMapper userSettingMapper;
    @Mock private BkgMarketingOfficeMapper officeMapper;
    @Mock private BkgDataPermissionMapper dataPermissionMapper;
    @Mock private BkgAirRouteControlMapper routeControlMapper;
    @Mock private BkgCharterCabinMapper charterCabinMapper;
    @Mock private BkgCharterCompanyUserMapper charterCompanyUserMapper;

    @InjectMocks
    private BookingPermissionServiceImpl service;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void officeScopeShouldAllowShaPvgAndDenyCan() {
        BkgUserSetting setting = new BkgUserSetting();
        setting.setUserId(10L);
        setting.setMarketingOfficeId(2L);
        setting.setDataPermissionId(2L);
        setting.setStatus("ENABLED");
        when(userSettingMapper.selectOne(any())).thenReturn(setting);

        BkgDataPermission perm = new BkgDataPermission();
        perm.setId(2L);
        perm.setScopeType("OFFICE");
        perm.setApplyDi("A");
        perm.setStatus("ENABLED");
        when(dataPermissionMapper.selectById(2L)).thenReturn(perm);

        BkgMarketingOffice office = new BkgMarketingOffice();
        office.setId(2L);
        office.setCityCode("SHA");
        office.setAdminCities("SHA,PVG");
        office.setDi("A");
        office.setStatus("ENABLED");
        when(officeMapper.selectById(2L)).thenReturn(office);

        BkgAirRouteControl ctrl = new BkgAirRouteControl();
        ctrl.setControlCityCode("SHA");
        when(routeControlMapper.selectOne(any())).thenReturn(ctrl, (BkgAirRouteControl) null);
        when(charterCabinMapper.selectList(any())).thenReturn(List.of());

        assertThat(service.hasBookingRoutePermission(10L, "CK", "221", "PVG", "LAX", "I", LocalDate.of(2026, 6, 1)))
                .isTrue();
        assertThat(service.hasBookingRoutePermission(10L, "MU", "5301", "CAN", "LAX", "I", LocalDate.of(2026, 6, 1)))
                .isFalse();
    }

    @Test
    void charterOperatorShouldBypassOrdinaryRoutePermission() {
        BkgCharterCabin cabin = new BkgCharterCabin();
        cabin.setCompanyId(99L);
        when(charterCabinMapper.selectList(any())).thenReturn(List.of(cabin));
        when(charterCompanyUserMapper.selectCount(any())).thenReturn(1L);

        assertThat(service.hasBookingRoutePermission(20L, "CK", "299", "CAN", "FRA", "I", LocalDate.of(2026, 6, 1)))
                .isTrue();
    }
}
