package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltSingleRoute;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltSingleRouteMapper;
import com.omni.flight.service.FlightSingleRouteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * O&amp;D 单航线直达运力覆盖索引服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightSingleRouteServiceImpl implements FlightSingleRouteService {

    private final FltSingleRouteMapper singleRouteMapper;
    private final FltDynamicLegMapper dynamicLegMapper;
    private final FltAirportMapper airportMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<FltSingleRoute> pageRoutes(int pageNum, int pageSize, String depAirportCode,
                                                 String arrAirportCode, String di) {
        LambdaQueryWrapper<FltSingleRoute> wrapper = new LambdaQueryWrapper<FltSingleRoute>()
                .orderByAsc(FltSingleRoute::getDepAirportCode, FltSingleRoute::getArrAirportCode);
        if (StringUtils.hasText(depAirportCode)) {
            wrapper.eq(FltSingleRoute::getDepAirportCode, depAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(arrAirportCode)) {
            wrapper.eq(FltSingleRoute::getArrAirportCode, arrAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(di)) {
            wrapper.eq(FltSingleRoute::getDi, di.trim().toUpperCase(Locale.ROOT));
        }
        Page<FltSingleRoute> page = singleRouteMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSsotDtos.SingleRouteRefreshResult refreshFromDynamics(LocalDate fromDate, LocalDate toDate) {
        LocalDate start = fromDate != null ? fromDate : LocalDate.now();
        LocalDate end = toDate != null ? toDate : start.plusDays(60);
        Long tenantId = ServiceIdentityContext.requireTenantId();

        List<FltDynamicLeg> legs = dynamicLegMapper.selectList(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getLegType, "PHYSICAL")
                .ne(FltDynamicLeg::getFlightStatus, "CANCEL")
                .ge(FltDynamicLeg::getFlightDate, start)
                .le(FltDynamicLeg::getFlightDate, end));

        Map<String, FltAirport> airportMap = new LinkedHashMap<>();
        for (FltAirport ap : airportMapper.selectList(new LambdaQueryWrapper<FltAirport>())) {
            airportMap.put(ap.getAirportCode(), ap);
        }

        Map<String, RouteAgg> grouped = new LinkedHashMap<>();
        for (FltDynamicLeg leg : legs) {
            if ("BUS".equalsIgnoreCase(leg.getActype()) || "TRN".equalsIgnoreCase(leg.getActype())) {
                continue;
            }
            String key = leg.getDepAirportCode() + "|" + leg.getArrAirportCode();
            RouteAgg agg = grouped.computeIfAbsent(key,
                    k -> new RouteAgg(leg.getDepAirportCode(), leg.getArrAirportCode(), leg.getDi()));
            agg.carriers.add(leg.getCarrierCode());
            agg.actypes.add(leg.getActype());
            if (agg.minDate == null || leg.getFlightDate().isBefore(agg.minDate)) {
                agg.minDate = leg.getFlightDate();
            }
            if (agg.maxDate == null || leg.getFlightDate().isAfter(agg.maxDate)) {
                agg.maxDate = leg.getFlightDate();
            }
        }

        int inserted = 0;
        int updated = 0;
        for (RouteAgg agg : grouped.values()) {
            FltSingleRoute existing = singleRouteMapper.selectOne(new LambdaQueryWrapper<FltSingleRoute>()
                    .eq(FltSingleRoute::getDepAirportCode, agg.dep)
                    .eq(FltSingleRoute::getArrAirportCode, agg.arr)
                    .last("LIMIT 1"));
            FltAirport depAp = airportMap.get(agg.dep);
            FltAirport arrAp = airportMap.get(agg.arr);
            if (existing == null) {
                FltSingleRoute row = new FltSingleRoute();
                row.setTenantId(tenantId);
                row.setDepAirportCode(agg.dep);
                row.setDepCityCode(depAp != null ? depAp.getCityCode() : null);
                row.setDepCountryCode(depAp != null ? depAp.getCountryCode() : null);
                row.setArrAirportCode(agg.arr);
                row.setArrCityCode(arrAp != null ? arrAp.getCityCode() : null);
                row.setArrCountryCode(arrAp != null ? arrAp.getCountryCode() : null);
                row.setDi(agg.di != null ? agg.di : "D");
                row.setCarrierCodes(String.join(",", agg.carriers));
                row.setActypes(String.join(",", agg.actypes));
                row.setEffectiveDate(agg.minDate);
                row.setExpireDate(agg.maxDate);
                singleRouteMapper.insert(row);
                inserted++;
            } else {
                existing.setCarrierCodes(String.join(",", agg.carriers));
                existing.setActypes(String.join(",", agg.actypes));
                existing.setEffectiveDate(agg.minDate);
                existing.setExpireDate(agg.maxDate);
                singleRouteMapper.updateById(existing);
                updated++;
            }
        }

        int removed = singleRouteMapper.delete(new LambdaQueryWrapper<FltSingleRoute>()
                .lt(FltSingleRoute::getExpireDate, start));
        return new FlightSsotDtos.SingleRouteRefreshResult(inserted, updated, removed);
    }

    private static final class RouteAgg {
        final String dep;
        final String arr;
        final String di;
        final Set<String> carriers = new TreeSet<>();
        final Set<String> actypes = new TreeSet<>();
        LocalDate minDate;
        LocalDate maxDate;

        RouteAgg(String dep, String arr, String di) {
            this.dep = dep;
            this.arr = arr;
            this.di = di;
        }
    }
}
