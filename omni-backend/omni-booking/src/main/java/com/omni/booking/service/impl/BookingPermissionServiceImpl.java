package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.entity.BkgAirRouteControl;
import com.omni.booking.entity.BkgCharterCabin;
import com.omni.booking.entity.BkgCharterCompanyUser;
import com.omni.booking.entity.BkgDataPermission;
import com.omni.booking.entity.BkgMarketingOffice;
import com.omni.booking.entity.BkgUserSetting;
import com.omni.booking.mapper.BkgAirRouteControlMapper;
import com.omni.booking.mapper.BkgCharterCabinMapper;
import com.omni.booking.mapper.BkgCharterCompanyUserMapper;
import com.omni.booking.mapper.BkgDataPermissionMapper;
import com.omni.booking.mapper.BkgMarketingOfficeMapper;
import com.omni.booking.mapper.BkgUserSettingMapper;
import com.omni.booking.service.BookingPermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 航空货运营销域航线与始发站管辖权限服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BookingPermissionServiceImpl implements BookingPermissionService {

    private static final Set<String> AIRPORT_CITY_ALIAS = Set.of("PVG:SHA", "PEK:BJS", "PKX:BJS", "TFU:CTU");

    private final BkgUserSettingMapper userSettingMapper;
    private final BkgMarketingOfficeMapper officeMapper;
    private final BkgDataPermissionMapper dataPermissionMapper;
    private final BkgAirRouteControlMapper routeControlMapper;
    private final BkgCharterCabinMapper charterCabinMapper;
    private final BkgCharterCompanyUserMapper charterCompanyUserMapper;

    /** {@inheritDoc} */
    @Override
    public boolean hasOriginAdminPermission(Long userId, String originAirportOrCity) {
        if (isGlobalAdminOrSystem(userId)) {
            return true;
        }
        if (!StringUtils.hasText(originAirportOrCity)) {
            return false;
        }
        Set<String> allowed = resolveAuthorizedCities(userId, "A");
        if (allowed.contains("*")) {
            return true;
        }
        String target = upper(originAirportOrCity);
        if (allowed.contains(target)) {
            return true;
        }
        String aliasCity = toCityAlias(target);
        return aliasCity != null && allowed.contains(aliasCity);
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasBookingRoutePermission(Long userId, String carrierCode, String flightNo,
                                             String depAirportCode, String arrAirportCode,
                                             String di, LocalDate flightDate) {
        if (isGlobalAdminOrSystem(userId)) {
            return true;
        }
        // 1. 包舱航班归属包舱公司操作员豁免普通航线权限
        if (StringUtils.hasText(carrierCode) && StringUtils.hasText(flightNo)
                && isCharterOperatorForFlight(userId, carrierCode, flightNo, depAirportCode, arrAirportCode, flightDate)) {
            return true;
        }
        // 2. 查航线主控城市（含起飞站本身与城市别名）
        Set<String> allowed = resolveAuthorizedCities(userId, di);
        if (allowed.contains("*")) {
            return true;
        }
        if (allowed.isEmpty()) {
            return false;
        }
        String controlCity = resolveControlCity(depAirportCode, arrAirportCode, di, flightDate);
        if (matchesCity(allowed, controlCity) || matchesCity(allowed, depAirportCode)) {
            return true;
        }
        return false;
    }

    /** {@inheritDoc} */
    @Override
    public boolean isCharterOperatorForFlight(Long userId, String carrierCode, String flightNo,
                                              String depAirportCode, String arrAirportCode, LocalDate flightDate) {
        if (userId == null || !StringUtils.hasText(carrierCode) || !StringUtils.hasText(flightNo)) {
            return false;
        }
        LocalDate date = flightDate != null ? flightDate : LocalDate.now();
        List<BkgCharterCabin> cabins = charterCabinMapper.selectList(new LambdaQueryWrapper<BkgCharterCabin>()
                .eq(BkgCharterCabin::getCarrierCode, upper(carrierCode))
                .eq(BkgCharterCabin::getFlightNo, flightNo.trim())
                .eq(BkgCharterCabin::getDepAirportCode, upper(depAirportCode))
                .eq(BkgCharterCabin::getArrAirportCode, upper(arrAirportCode))
                .eq(BkgCharterCabin::getStatus, "ENABLED")
                .le(BkgCharterCabin::getEffectiveDate, date)
                .and(w -> w.isNull(BkgCharterCabin::getExpireDate).or().ge(BkgCharterCabin::getExpireDate, date)));
        if (cabins.isEmpty()) {
            return false;
        }
        List<Long> companyIds = cabins.stream()
                .map(BkgCharterCabin::getCompanyId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (companyIds.isEmpty()) {
            return false;
        }
        Long matched = charterCompanyUserMapper.selectCount(new LambdaQueryWrapper<BkgCharterCompanyUser>()
                .in(BkgCharterCompanyUser::getCompanyId, companyIds)
                .eq(BkgCharterCompanyUser::getUserId, userId));
        return matched != null && matched > 0;
    }

    /** {@inheritDoc} */
    @Override
    public String resolveControlCity(String depAirportCode, String arrAirportCode, String di, LocalDate flightDate) {
        LocalDate date = flightDate != null ? flightDate : LocalDate.now();
        if (StringUtils.hasText(depAirportCode) && StringUtils.hasText(arrAirportCode)) {
            LambdaQueryWrapper<BkgAirRouteControl> q = new LambdaQueryWrapper<BkgAirRouteControl>()
                    .eq(BkgAirRouteControl::getDepAirportCode, upper(depAirportCode))
                    .eq(BkgAirRouteControl::getArrAirportCode, upper(arrAirportCode))
                    .eq(BkgAirRouteControl::getStatus, "ENABLED")
                    .le(BkgAirRouteControl::getEffectiveDate, date)
                    .and(w -> w.isNull(BkgAirRouteControl::getExpireDate).or().ge(BkgAirRouteControl::getExpireDate, date))
                    .last("LIMIT 1");
            if (StringUtils.hasText(di)) {
                q.eq(BkgAirRouteControl::getDi, upper(di));
            }
            BkgAirRouteControl ctrl = routeControlMapper.selectOne(q);
            if (ctrl != null && StringUtils.hasText(ctrl.getControlCityCode())) {
                return upper(ctrl.getControlCityCode());
            }
        }
        return StringUtils.hasText(depAirportCode) ? upper(depAirportCode) : "";
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> resolveAuthorizedCities(Long userId, String requiredDi) {
        if (isGlobalAdminOrSystem(userId)) {
            return Set.of("*");
        }
        if (userId == null) {
            return Set.of();
        }
        BkgUserSetting setting = userSettingMapper.selectOne(new LambdaQueryWrapper<BkgUserSetting>()
                .eq(BkgUserSetting::getUserId, userId)
                .eq(BkgUserSetting::getStatus, "ENABLED")
                .last("LIMIT 1"));
        if (setting == null) {
            // 未显式绑定营销权限的已授权内部航控角色（SUPER_ADMIN / CARGO_CONTROLLER）兜底放行，其余零信任拒绝
            return hasControllerFallbackRole() ? Set.of("*") : Set.of();
        }

        BkgDataPermission perm = setting.getDataPermissionId() != null
                ? dataPermissionMapper.selectById(setting.getDataPermissionId()) : null;
        if (perm != null && !"ENABLED".equalsIgnoreCase(perm.getStatus())) {
            return Set.of();
        }
        if (perm != null && !matchesDi(perm.getApplyDi(), requiredDi)) {
            return Set.of();
        }
        String scope = perm != null && StringUtils.hasText(perm.getScopeType())
                ? upper(perm.getScopeType()) : "OFFICE";
        if ("ALL".equals(scope)) {
            return Set.of("*");
        }

        Set<String> cities = new LinkedHashSet<>();
        if ("OFFICE".equals(scope) && setting.getMarketingOfficeId() != null) {
            BkgMarketingOffice office = officeMapper.selectById(setting.getMarketingOfficeId());
            if (office != null && "ENABLED".equalsIgnoreCase(office.getStatus())
                    && matchesDi(office.getDi(), requiredDi)) {
                collectOfficeCities(office, cities);
            }
        } else if ("DEPT".equals(scope) && setting.getMarketingOfficeId() != null) {
            BkgMarketingOffice myOffice = officeMapper.selectById(setting.getMarketingOfficeId());
            if (myOffice != null && myOffice.getDeptId() != null) {
                List<BkgMarketingOffice> deptOffices = officeMapper.selectList(
                        new LambdaQueryWrapper<BkgMarketingOffice>()
                                .eq(BkgMarketingOffice::getDeptId, myOffice.getDeptId())
                                .eq(BkgMarketingOffice::getStatus, "ENABLED"));
                for (BkgMarketingOffice o : deptOffices) {
                    if (matchesDi(o.getDi(), requiredDi)) {
                        collectOfficeCities(o, cities);
                    }
                }
            }
        } else if ("CUSTOMIZED".equals(scope) && perm != null) {
            cities.addAll(parseCsv(perm.getCustomizedCities()));
            if (StringUtils.hasText(perm.getCustomizedOffices())) {
                Set<String> codes = parseCsv(perm.getCustomizedOffices());
                List<BkgMarketingOffice> offices = officeMapper.selectList(
                        new LambdaQueryWrapper<BkgMarketingOffice>()
                                .in(BkgMarketingOffice::getOfficeCode, codes)
                                .eq(BkgMarketingOffice::getStatus, "ENABLED"));
                for (BkgMarketingOffice o : offices) {
                    collectOfficeCities(o, cities);
                }
            }
        }
        return cities;
    }

    /** {@inheritDoc} */
    @Override
    public String resolveUserDomain(Long userId) {
        if (userId == null) {
            return "IMI";
        }
        BkgUserSetting setting = userSettingMapper.selectOne(new LambdaQueryWrapper<BkgUserSetting>()
                .eq(BkgUserSetting::getUserId, userId)
                .last("LIMIT 1"));
        return (setting != null && StringUtils.hasText(setting.getDomainCode()))
                ? upper(setting.getDomainCode()) : "IMI";
    }

    private void collectOfficeCities(BkgMarketingOffice office, Set<String> sink) {
        if (StringUtils.hasText(office.getCityCode())) {
            sink.add(upper(office.getCityCode()));
        }
        sink.addAll(parseCsv(office.getAdminCities()));
    }

    private boolean matchesDi(String configuredDi, String requiredDi) {
        if (!StringUtils.hasText(configuredDi) || "A".equalsIgnoreCase(configuredDi)) {
            return true;
        }
        if (!StringUtils.hasText(requiredDi) || "A".equalsIgnoreCase(requiredDi)) {
            return true;
        }
        return configuredDi.equalsIgnoreCase(requiredDi);
    }

    private boolean matchesCity(Set<String> allowed, String code) {
        if (!StringUtils.hasText(code)) {
            return false;
        }
        String u = upper(code);
        if (allowed.contains(u)) {
            return true;
        }
        String alias = toCityAlias(u);
        return alias != null && allowed.contains(alias);
    }

    private String toCityAlias(String airportCode) {
        for (String pair : AIRPORT_CITY_ALIAS) {
            String[] kv = pair.split(":");
            if (kv[0].equals(airportCode)) {
                return kv[1];
            }
        }
        return null;
    }

    private boolean isGlobalAdminOrSystem(Long userId) {
        if (userId != null && userId == 0L) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        for (GrantedAuthority ga : auth.getAuthorities()) {
            String a = ga.getAuthority();
            if ("ROLE_SUPER_ADMIN".equals(a) || "SUPER_ADMIN".equals(a) || "ROLE_ADMIN".equals(a) || "ADMIN".equals(a)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasControllerFallbackRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        for (GrantedAuthority ga : auth.getAuthorities()) {
            String a = ga.getAuthority();
            if ("ROLE_CARGO_CONTROLLER".equals(a) || "CARGO_CONTROLLER".equals(a)
                    || "booking:approve:decide".equals(a)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> parseCsv(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(this::upper)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
