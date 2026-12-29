package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.entity.FltAirportShareConfig;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltAirportShareConfigMapper;
import com.omni.flight.service.FlightAirportService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 机场与航站共享配置服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightAirportServiceImpl implements FlightAirportService {

    private final FltAirportMapper airportMapper;
    private final FltAirportShareConfigMapper shareConfigMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<FltAirport> pageAirports(int pageNum, int pageSize, String keyword, String di) {
        LambdaQueryWrapper<FltAirport> wrapper = new LambdaQueryWrapper<FltAirport>()
                .orderByAsc(FltAirport::getAirportCode);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim().toUpperCase(Locale.ROOT);
            wrapper.and(w -> w.like(FltAirport::getAirportCode, kw)
                    .or().like(FltAirport::getAirportName, keyword.trim())
                    .or().like(FltAirport::getCityCode, kw));
        }
        if (StringUtils.hasText(di)) {
            wrapper.eq(FltAirport::getDi, di.trim().toUpperCase(Locale.ROOT));
        }
        Page<FltAirport> page = airportMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltAirport saveAirport(Long id, FlightDtos.AirportSaveRequest request) {
        String code = normalizeCode(request.getAirportCode());
        Long existingCount = airportMapper.selectCount(new LambdaQueryWrapper<FltAirport>()
                .eq(FltAirport::getAirportCode, code)
                .ne(id != null, FltAirport::getId, id));
        if (existingCount != null && existingCount > 0) {
            throw new BusinessException(409, "机场三字码已存在: " + code);
        }

        FltAirport entity;
        if (id != null) {
            entity = airportMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "机场记录不存在");
            }
        } else {
            entity = new FltAirport();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAirportCode(code);
        entity.setIcaoCode(StringUtils.hasText(request.getIcaoCode()) ? normalizeCode(request.getIcaoCode()) : null);
        entity.setAirportName(request.getAirportName().trim());
        entity.setShortName(StringUtils.hasText(request.getShortName()) ? request.getShortName().trim() : null);
        entity.setCityCode(normalizeCode(request.getCityCode()));
        entity.setCountryCode(normalizeCode(request.getCountryCode()));
        entity.setDi(normalizeCode(request.getDi()));
        entity.setMeasUnit(StringUtils.hasText(request.getMeasUnit())
                ? normalizeCode(request.getMeasUnit()) : "CM");
        entity.setIanaTimezone(StringUtils.hasText(request.getIanaTimezone())
                ? request.getIanaTimezone().trim() : "Asia/Shanghai");
        entity.setUtcOffsetMinutes(request.getUtcOffsetMinutes() != null ? request.getUtcOffsetMinutes() : 480);
        entity.setOriginSaleHours(request.getOriginSaleHours() != null ? request.getOriginSaleHours() : 120);
        entity.setTransferSaleHours(request.getTransferSaleHours() != null ? request.getTransferSaleHours() : 168);
        entity.setInterSaleHours(request.getInterSaleHours() != null ? request.getInterSaleHours() : 336);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim() : "NORMAL");

        if (id != null) {
            airportMapper.updateById(entity);
        } else {
            airportMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAirport(Long id) {
        FltAirport entity = airportMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "机场记录不存在");
        }
        airportMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public FlightDtos.AirportVO getByCode(String airportCode) {
        String code = normalizeCode(airportCode);
        FltAirport airport = airportMapper.selectOne(new LambdaQueryWrapper<FltAirport>()
                .eq(FltAirport::getAirportCode, code)
                .last("LIMIT 1"));
        if (airport == null) {
            throw new BusinessException(400, "机场未配置: " + code);
        }
        return toVO(airport);
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, FlightDtos.AirportVO> batchGetByCodes(List<String> airportCodes) {
        List<String> normalized = airportCodes.stream()
                .filter(StringUtils::hasText)
                .map(this::normalizeCode)
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            return Map.of();
        }
        List<FltAirport> list = airportMapper.selectList(new LambdaQueryWrapper<FltAirport>()
                .in(FltAirport::getAirportCode, normalized));
        Map<String, FlightDtos.AirportVO> map = new LinkedHashMap<>();
        for (FltAirport airport : list) {
            map.put(airport.getAirportCode(), toVO(airport));
        }
        return map;
    }

    /** {@inheritDoc} */
    @Override
    public boolean isInternational(String originCode, String destCode) {
        FlightDtos.AirportVO origin = getByCode(originCode);
        FlightDtos.AirportVO dest = getByCode(destCode);
        return "I".equalsIgnoreCase(origin.di())
                || "I".equalsIgnoreCase(dest.di())
                || !"CN".equalsIgnoreCase(origin.countryCode())
                || !"CN".equalsIgnoreCase(dest.countryCode());
    }

    /** {@inheritDoc} */
    @Override
    public int resolveMaxSaleHours(String airportCode, boolean isTransfer, boolean isInternational) {
        FlightDtos.AirportVO airport = getByCode(airportCode);
        if (isInternational) {
            return airport.interSaleHours() != null ? airport.interSaleHours() : 336;
        }
        if (isTransfer) {
            return airport.transferSaleHours() != null ? airport.transferSaleHours() : 168;
        }
        return airport.originSaleHours() != null ? airport.originSaleHours() : 120;
    }

    /** {@inheritDoc} */
    @Override
    public List<FltAirportShareConfig> listShareConfigs() {
        return shareConfigMapper.selectList(new LambdaQueryWrapper<FltAirportShareConfig>()
                .orderByAsc(FltAirportShareConfig::getAirportCode));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltAirportShareConfig saveShareConfig(Long id, FlightDtos.ShareConfigSaveRequest request) {
        String airportCode = normalizeCode(request.getAirportCode());
        String replaceCode = normalizeCode(request.getReplaceAirportCode());
        if (airportCode.equals(replaceCode)) {
            throw new BusinessException(400, "原航站与共享替换航站不能相同");
        }
        Long dup = shareConfigMapper.selectCount(new LambdaQueryWrapper<FltAirportShareConfig>()
                .eq(FltAirportShareConfig::getAirportCode, airportCode)
                .ne(id != null, FltAirportShareConfig::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "航站共享配置已存在: " + airportCode);
        }

        FltAirportShareConfig entity;
        if (id != null) {
            entity = shareConfigMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "共享航站配置不存在");
            }
        } else {
            entity = new FltAirportShareConfig();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAirportCode(airportCode);
        entity.setReplaceAirportCode(replaceCode);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim() : "NORMAL");
        if (id != null) {
            shareConfigMapper.updateById(entity);
        } else {
            shareConfigMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteShareConfig(Long id) {
        FltAirportShareConfig entity = shareConfigMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "共享航站配置不存在");
        }
        shareConfigMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public String resolveReplaceAirport(String airportCode) {
        if (!StringUtils.hasText(airportCode)) {
            return null;
        }
        FltAirportShareConfig cfg = shareConfigMapper.selectOne(new LambdaQueryWrapper<FltAirportShareConfig>()
                .eq(FltAirportShareConfig::getAirportCode, normalizeCode(airportCode))
                .eq(FltAirportShareConfig::getStatus, "NORMAL")
                .last("LIMIT 1"));
        return cfg != null ? cfg.getReplaceAirportCode() : null;
    }

    private String normalizeCode(String code) {
        if (!StringUtils.hasText(code)) {
            throw new BusinessException(400, "编码不能为空");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private FlightDtos.AirportVO toVO(FltAirport a) {
        return new FlightDtos.AirportVO(
                a.getId(), a.getAirportCode(), a.getAirportName(), a.getCityCode(),
                a.getCountryCode(), a.getDi(), a.getMeasUnit(),
                a.getOriginSaleHours(), a.getTransferSaleHours(), a.getInterSaleHours(), a.getStatus(),
                a.getIanaTimezone(), a.getUtcOffsetMinutes(), a.getIcaoCode(), a.getShortName());
    }
}
