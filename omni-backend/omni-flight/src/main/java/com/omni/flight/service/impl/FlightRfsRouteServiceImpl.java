package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltRfsRoute;
import com.omni.flight.mapper.FltRfsRouteMapper;
import com.omni.flight.service.FlightRfsRouteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * 卡班二程航线配置服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightRfsRouteServiceImpl implements FlightRfsRouteService {

    private final FltRfsRouteMapper rfsRouteMapper;

    /** {@inheritDoc} */
    @Override
    public List<FltRfsRoute> listRoutes(String depAirportCode, String arrAirportCode) {
        LambdaQueryWrapper<FltRfsRoute> wrapper = new LambdaQueryWrapper<FltRfsRoute>()
                .orderByAsc(FltRfsRoute::getDepAirportCode, FltRfsRoute::getArrAirportCode);
        if (StringUtils.hasText(depAirportCode)) {
            wrapper.eq(FltRfsRoute::getDepAirportCode, depAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(arrAirportCode)) {
            wrapper.eq(FltRfsRoute::getArrAirportCode, arrAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        return rfsRouteMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltRfsRoute saveRoute(Long id, FlightDtos.RfsRouteSaveRequest request) {
        if (request.getExpireDate() != null && request.getExpireDate().isBefore(request.getEffectiveDate())) {
            throw new BusinessException(400, "RFS 航线失效日期不能早于生效日期");
        }
        FltRfsRoute entity;
        if (id != null) {
            entity = rfsRouteMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "RFS 航线配置不存在");
            }
        } else {
            entity = new FltRfsRoute();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setDepAirportCode(request.getDepAirportCode().trim().toUpperCase(Locale.ROOT));
        entity.setArrAirportCode(request.getArrAirportCode().trim().toUpperCase(Locale.ROOT));
        entity.setTransHours(request.getTransHours() != null ? request.getTransHours() : 4);
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setRequireAttachment(request.getRequireAttachment() != null ? request.getRequireAttachment() : 1);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim() : "NORMAL");
        if (id != null) {
            rfsRouteMapper.updateById(entity);
        } else {
            rfsRouteMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRoute(Long id) {
        FltRfsRoute entity = rfsRouteMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "RFS 航线配置不存在");
        }
        rfsRouteMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public FlightDtos.RfsRouteVO matchRfsRoute(String depAirportCode, String arrAirportCode, LocalDate flightDate) {
        String dep = depAirportCode.trim().toUpperCase(Locale.ROOT);
        String arr = arrAirportCode.trim().toUpperCase(Locale.ROOT);
        LocalDate targetDate = flightDate != null ? flightDate : LocalDate.now();
        FltRfsRoute route = rfsRouteMapper.selectOne(new LambdaQueryWrapper<FltRfsRoute>()
                .eq(FltRfsRoute::getDepAirportCode, dep)
                .eq(FltRfsRoute::getArrAirportCode, arr)
                .eq(FltRfsRoute::getStatus, "NORMAL")
                .le(FltRfsRoute::getEffectiveDate, targetDate)
                .and(w -> w.isNull(FltRfsRoute::getExpireDate).or().ge(FltRfsRoute::getExpireDate, targetDate))
                .orderByDesc(FltRfsRoute::getEffectiveDate)
                .last("LIMIT 1"));
        if (route == null) {
            return null;
        }
        return new FlightDtos.RfsRouteVO(
                route.getId(), route.getDepAirportCode(), route.getArrAirportCode(),
                route.getTransHours(), route.getEffectiveDate(), route.getExpireDate(),
                route.getRequireAttachment(), route.getStatus());
    }
}
