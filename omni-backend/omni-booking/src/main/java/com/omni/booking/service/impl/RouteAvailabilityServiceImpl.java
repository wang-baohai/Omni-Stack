package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgFlightSpSale;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.RoutingAvailabilityViewMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.RouteAvailabilityService;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 可用每日航班舱位、四层实时视图（v_routing_availability / v_sp_booked）与联程可售销售政策查询服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class RouteAvailabilityServiceImpl implements RouteAvailabilityService {

    private final BkgFlightQuotaMapper quotaMapper;
    private final BkgFlightSpSaleMapper spSaleMapper;
    private final RoutingAvailabilityViewMapper viewMapper;
    private final BookingConfigFlagService configFlagService;
    private final PricingInternalClient pricingInternalClient;

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingSpaceDtos.DailyFlightQuotaVO> pageDailyFlight(int pageNum, int pageSize,
                                                                           LocalDate startDate, LocalDate endDate,
                                                                           String depAirportCode, String arrAirportCode,
                                                                           String carrierCode, String flightNo) {
        LambdaQueryWrapper<BkgFlightQuota> wrapper = new LambdaQueryWrapper<BkgFlightQuota>()
                .eq(BkgFlightQuota::getStatus, "NORMAL")
                .orderByAsc(BkgFlightQuota::getFlightDate, BkgFlightQuota::getPlanDepTimeLc);
        if (startDate != null) {
            wrapper.ge(BkgFlightQuota::getFlightDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(BkgFlightQuota::getFlightDate, endDate);
        }
        if (StringUtils.hasText(depAirportCode)) {
            wrapper.eq(BkgFlightQuota::getDepAirportCode, upper(depAirportCode));
        }
        if (StringUtils.hasText(arrAirportCode)) {
            wrapper.eq(BkgFlightQuota::getArrAirportCode, upper(arrAirportCode));
        }
        if (StringUtils.hasText(carrierCode)) {
            wrapper.eq(BkgFlightQuota::getCarrierCode, upper(carrierCode));
        }
        if (StringUtils.hasText(flightNo)) {
            wrapper.like(BkgFlightQuota::getFlightNo, flightNo.trim());
        }

        Page<BkgFlightQuota> page = quotaMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingSpaceDtos.DailyFlightQuotaVO> rows = new ArrayList<>(page.getRecords().size());
        for (BkgFlightQuota q : page.getRecords()) {
            rows.add(toDailyFlightQuotaVO(q));
        }
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingSpaceEnhanceDtos.RoutingAvailabilityVO> pageRoutingAvailability(
            int pageNum, int pageSize,
            LocalDate startDate, LocalDate endDate,
            String depAirportCode, String arrAirportCode,
            String carrierCode, String flightNo,
            String salesPolicyCode, Boolean onlyOpen) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        int safePage = Math.max(1, pageNum);
        int safeSize = Math.max(1, Math.min(pageSize, 200));
        int offset = (safePage - 1) * safeSize;

        String dep = upperOrNull(depAirportCode);
        String arr = upperOrNull(arrAirportCode);
        String carrier = upperOrNull(carrierCode);
        String flt = StringUtils.hasText(flightNo) ? flightNo.trim() : null;
        String sp = upperOrNull(salesPolicyCode);

        long total = viewMapper.countAvailabilityRows(tenantId, startDate, endDate, dep, arr, carrier, flt, sp, onlyOpen);
        List<BookingSpaceEnhanceDtos.RoutingAvailabilityRow> rows = total > 0
                ? viewMapper.selectAvailabilityRows(tenantId, startDate, endDate, dep, arr, carrier, flt, sp, onlyOpen, offset, safeSize)
                : List.of();

        List<BookingSpaceEnhanceDtos.RoutingAvailabilityVO> vos = rows.stream()
                .map(r -> new BookingSpaceEnhanceDtos.RoutingAvailabilityVO(
                        r.getFlightQuotaId(), r.getDynamicLegId(), r.getCarrierCode(), r.getFlightNo(),
                        r.getFlightDate(), r.getDepAirportCode(), r.getArrAirportCode(),
                        r.getActype(), r.getFlightCategory(), r.getDi(),
                        r.getPlanDepTimeLc(), r.getPlanArrTimeLc(),
                        r.getApplyType(), r.getSalesPolicyCode(), r.getSpSaleStatus(),
                        r.getEffectiveSaleStart(), r.getBookingDeadline(),
                        formatScale3(r.getFlightTotalWeight()), formatScale3(r.getFlightTotalVolume()),
                        formatScale3(r.getFlightReqWeight()), formatScale3(r.getFlightCfmWeight()),
                        formatScale3(r.getFlightRemainWeight()), formatScale3(r.getFlightRemainVolume()),
                        formatScale3(r.getSpReqWeight()), formatScale3(r.getSpCfmWeight()),
                        formatNullableScale4(r.getRealtimeBookedRateWeight()),
                        formatNullableScale4(r.getRealtimeBookedRateVolume())))
                .toList();
        return new PageResult<>(vos, total, safeSize, safePage);
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingSpaceEnhanceDtos.SpBookedSummaryRow> listSpBooked(
            String carrierCode, String flightNo, LocalDate flightDate,
            String depAirportCode, String arrAirportCode) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return viewMapper.selectSpBookedByFlight(
                tenantId, upper(carrierCode), flightNo.trim(), flightDate,
                upper(depAirportCode), upper(arrAirportCode));
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingSpaceDtos.DailyFlightQuotaVO> listActiveFlights(BookingSpaceEnhanceDtos.ActiveFlightQuery query) {
        LocalDateTime now = LocalDateTime.now();
        LambdaQueryWrapper<BkgFlightQuota> w = new LambdaQueryWrapper<BkgFlightQuota>()
                .eq(BkgFlightQuota::getStatus, "NORMAL")
                .gt(BkgFlightQuota::getPlanDepTimeLc, now)
                .orderByAsc(BkgFlightQuota::getFlightDate, BkgFlightQuota::getPlanDepTimeLc)
                .last("LIMIT 200");
        if (query != null) {
            if (query.getStartDate() != null) {
                w.ge(BkgFlightQuota::getFlightDate, query.getStartDate());
            }
            if (query.getEndDate() != null) {
                w.le(BkgFlightQuota::getFlightDate, query.getEndDate());
            }
            if (StringUtils.hasText(query.getDepAirportCode())) {
                w.eq(BkgFlightQuota::getDepAirportCode, upper(query.getDepAirportCode()));
            }
            if (StringUtils.hasText(query.getArrAirportCode())) {
                w.eq(BkgFlightQuota::getArrAirportCode, upper(query.getArrAirportCode()));
            }
            if (StringUtils.hasText(query.getCarrierCode())) {
                w.eq(BkgFlightQuota::getCarrierCode, upper(query.getCarrierCode()));
            }
            if (StringUtils.hasText(query.getFlightNo())) {
                w.like(BkgFlightQuota::getFlightNo, query.getFlightNo().trim());
            }
            if (StringUtils.hasText(query.getDi())) {
                w.eq(BkgFlightQuota::getDi, upper(query.getDi()));
            }
        }
        return quotaMapper.selectList(w).stream().map(this::toDailyFlightQuotaVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<String> selectSalesPolicyCodes(BookingSpaceDtos.RouteSalesPolicyQuery query) {
        if (query.getFlightQuotaIds() == null || query.getFlightQuotaIds().isEmpty()) {
            return List.of();
        }

        // 1. 求所有非 RFS 航段本地开放销售政策的交集
        Set<String> localIntersection = null;
        for (Long quotaId : query.getFlightQuotaIds()) {
            BkgFlightQuota quota = quotaMapper.selectById(quotaId);
            if (quota == null) {
                return List.of();
            }
            if ("RFS".equalsIgnoreCase(quota.getActype())) {
                continue;
            }
            Set<String> legPolicies = spSaleMapper.selectList(new LambdaQueryWrapper<BkgFlightSpSale>()
                            .eq(BkgFlightSpSale::getFlightQuotaId, quotaId)
                            .eq(BkgFlightSpSale::getStatus, "OPEN"))
                    .stream()
                    .map(s -> s.getSalesPolicyCode().toUpperCase(Locale.ROOT))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            if (localIntersection == null) {
                localIntersection = legPolicies;
            } else {
                localIntersection.retainAll(legPolicies);
            }
            if (localIntersection.isEmpty()) {
                return List.of();
            }
        }
        if (localIntersection == null || localIntersection.isEmpty()) {
            return List.of();
        }

        // 2. 若开关 SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION=true，仅返回本地交集
        boolean skipExternal = configFlagService.isEnabled(BookingSpaceDtos.FLAG_SALES_POLICY_EXTERNAL);
        if (skipExternal) {
            return localIntersection.stream().sorted().toList();
        }

        // 3. 否则调用 omni-pricing 求本地 ∩ 外部交集
        Long tenantId = ServiceIdentityContext.requireTenantId();
        InternalServiceContracts.SalesPolicyMatchQuery matchQuery = new InternalServiceContracts.SalesPolicyMatchQuery();
        matchQuery.setTenantId(tenantId);
        matchQuery.setOrigin(upper(query.getOrigin()));
        matchQuery.setDest(upper(query.getDest()));
        matchQuery.setDi(upper(query.getDi()));
        matchQuery.setAgentSixCode(query.getAgentSixCode());
        matchQuery.setVipCode(query.getVipCode());
        matchQuery.setProductCode(query.getProductCode());
        matchQuery.setFlightDate(query.getFlightDate());

        R<List<String>> extResp = pricingInternalClient.matchSalesPolicies(tenantId, matchQuery);
        if (extResp == null || extResp.getCode() != 200 || extResp.getData() == null || extResp.getData().isEmpty()) {
            return List.of();
        }
        Set<String> externalSet = extResp.getData().stream()
                .map(this::upper)
                .collect(Collectors.toSet());
        localIntersection.retainAll(externalSet);
        return localIntersection.stream().sorted().toList();
    }

    private BookingSpaceDtos.DailyFlightQuotaVO toDailyFlightQuotaVO(BkgFlightQuota q) {
        List<String> openPolicies = spSaleMapper.selectList(new LambdaQueryWrapper<BkgFlightSpSale>()
                        .eq(BkgFlightSpSale::getFlightQuotaId, q.getId())
                        .eq(BkgFlightSpSale::getStatus, "OPEN"))
                .stream()
                .map(BkgFlightSpSale::getSalesPolicyCode)
                .distinct()
                .sorted()
                .toList();
        return new BookingSpaceDtos.DailyFlightQuotaVO(
                q.getId(), q.getDynamicLegId(), q.getCarrierCode(), q.getFlightNo(),
                q.getFlightDate(), q.getDepAirportCode(), q.getArrAirportCode(),
                q.getActype(), q.getFlightCategory(), q.getDi(),
                q.getPlanDepTimeLc(), q.getPlanArrTimeLc(),
                formatScale3(q.getMaxWeight()), formatScale3(q.getMaxVolume()),
                openPolicies, q.getStatus());
    }

    private String formatScale3(BigDecimal val) {
        return (val != null ? val : BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private String formatNullableScale4(BigDecimal val) {
        return val != null ? val.setScale(4, RoundingMode.HALF_UP).toPlainString() : null;
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private String upperOrNull(String s) {
        return StringUtils.hasText(s) ? upper(s) : null;
    }
}
