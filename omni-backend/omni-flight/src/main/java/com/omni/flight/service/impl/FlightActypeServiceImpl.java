package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltActype;
import com.omni.flight.entity.FltActypeCabin;
import com.omni.flight.entity.FltActypeCabinDoor;
import com.omni.flight.entity.FltAirportWorkConfig;
import com.omni.flight.mapper.FltActypeCabinDoorMapper;
import com.omni.flight.mapper.FltActypeCabinMapper;
import com.omni.flight.mapper.FltActypeMapper;
import com.omni.flight.mapper.FltAirportWorkConfigMapper;
import com.omni.flight.service.FlightActypeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

/**
 * 机型、货舱、舱门物理约束与机场宵禁时间窗服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightActypeServiceImpl implements FlightActypeService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final FltActypeMapper actypeMapper;
    private final FltActypeCabinMapper cabinMapper;
    private final FltActypeCabinDoorMapper doorMapper;
    private final FltAirportWorkConfigMapper workConfigMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<FltActype> pageActypes(int pageNum, int pageSize, String keyword, String bodyType) {
        LambdaQueryWrapper<FltActype> wrapper = new LambdaQueryWrapper<FltActype>()
                .orderByAsc(FltActype::getActypeCode);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim().toUpperCase(Locale.ROOT);
            wrapper.and(w -> w.like(FltActype::getActypeCode, kw)
                    .or().like(FltActype::getActypeDescription, keyword.trim()));
        }
        if (StringUtils.hasText(bodyType)) {
            wrapper.eq(FltActype::getBodyType, upper(bodyType));
        }
        Page<FltActype> page = actypeMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public FlightSeasonScrDtos.ActypeConstraintVO getConstraintsByCode(String actypeCode) {
        String code = upper(actypeCode);
        FltActype actype = actypeMapper.selectOne(new LambdaQueryWrapper<FltActype>()
                .eq(FltActype::getActypeCode, code)
                .last("LIMIT 1"));
        if (actype == null) {
            throw new BusinessException(404, "机型物理约束未配置: " + code);
        }
        List<FlightSeasonScrDtos.ActypeCabinVO> cabins = listCabins(actype.getId());
        int maxDoorW = 0;
        int maxDoorH = 0;
        int maxFloor = 0;
        for (FlightSeasonScrDtos.ActypeCabinVO c : cabins) {
            if (c.floorAffordability() != null && c.floorAffordability() > maxFloor) {
                maxFloor = c.floorAffordability();
            }
            for (FlightSeasonScrDtos.CabinDoorVO d : c.doors()) {
                if (d.doorWidthCm() != null && d.doorWidthCm() > maxDoorW) {
                    maxDoorW = d.doorWidthCm();
                }
                if (d.doorHeightCm() != null && d.doorHeightCm() > maxDoorH) {
                    maxDoorH = d.doorHeightCm();
                }
            }
        }
        return new FlightSeasonScrDtos.ActypeConstraintVO(
                actype.getId(), actype.getActypeCode(), actype.getActypeDescription(),
                actype.getIataActypeCode(), actype.getBodyType(), parseUlds(actype.getApplyUldJson()),
                fmt(actype.getMaxVolume(), 3), fmt(actype.getMaxPayload(), 3), fmt(actype.getBulkMaxWeight(), 3),
                actype.getUdp(), actype.getMdp(), actype.getLdp(), actype.getLdc(),
                maxDoorW, maxDoorH, maxFloor, cabins);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltActype saveActype(Long id, FlightSeasonScrDtos.ActypeSaveRequest request) {
        String code = upper(request.getActypeCode());
        Long dup = actypeMapper.selectCount(new LambdaQueryWrapper<FltActype>()
                .eq(FltActype::getActypeCode, code)
                .ne(id != null, FltActype::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "机型代码已存在: " + code);
        }
        FltActype entity;
        if (id != null) {
            entity = actypeMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "机型不存在");
            }
        } else {
            entity = new FltActype();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setActypeCode(code);
        entity.setActypeDescription(request.getActypeDescription());
        entity.setIataActypeCode(StringUtils.hasText(request.getIataActypeCode()) ? upper(request.getIataActypeCode()) : null);
        entity.setBodyType(StringUtils.hasText(request.getBodyType()) ? upper(request.getBodyType()) : "W");
        entity.setApplyUldJson(writeUlds(request.getApplyUlds()));
        entity.setMaxVolume(request.getMaxVolume());
        entity.setMaxPayload(request.getMaxPayload());
        entity.setBulkMaxWeight(request.getBulkMaxWeight() != null ? request.getBulkMaxWeight() : BigDecimal.ZERO);
        entity.setUdp(request.getUdp() != null ? request.getUdp() : 0);
        entity.setMdp(request.getMdp() != null ? request.getMdp() : 0);
        entity.setLdp(request.getLdp() != null ? request.getLdp() : 0);
        entity.setLdc(request.getLdc() != null ? request.getLdc() : 0);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "NORMAL");
        if (id != null) {
            actypeMapper.updateById(entity);
        } else {
            actypeMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteActype(Long id) {
        FltActype entity = actypeMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "机型不存在");
        }
        List<FltActypeCabin> cabins = cabinMapper.selectList(
                new LambdaQueryWrapper<FltActypeCabin>().eq(FltActypeCabin::getActypeId, id));
        for (FltActypeCabin cabin : cabins) {
            doorMapper.delete(new LambdaQueryWrapper<FltActypeCabinDoor>()
                    .eq(FltActypeCabinDoor::getCabinId, cabin.getId()));
            cabinMapper.deleteById(cabin.getId());
        }
        actypeMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<FlightSeasonScrDtos.ActypeCabinVO> listCabins(Long actypeId) {
        List<FltActypeCabin> cabins = cabinMapper.selectList(new LambdaQueryWrapper<FltActypeCabin>()
                .eq(FltActypeCabin::getActypeId, actypeId)
                .orderByAsc(FltActypeCabin::getId));
        return cabins.stream().map(this::toCabinVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSeasonScrDtos.ActypeCabinVO saveCabin(Long cabinId, FlightSeasonScrDtos.ActypeCabinSaveRequest request) {
        if (request.getDoors() == null || request.getDoors().isEmpty()) {
            throw new BusinessException(400, "每个货舱必须至少配置一个舱门");
        }
        FltActype actype = actypeMapper.selectById(request.getActypeId());
        if (actype == null) {
            throw new BusinessException(404, "关联机型不存在");
        }
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltActypeCabin cabin;
        if (cabinId != null) {
            cabin = cabinMapper.selectById(cabinId);
            if (cabin == null) {
                throw new BusinessException(404, "货舱记录不存在");
            }
        } else {
            cabin = new FltActypeCabin();
            cabin.setTenantId(tenantId);
        }
        cabin.setActypeId(actype.getId());
        cabin.setActypeCode(actype.getActypeCode());
        cabin.setCabinType(upper(request.getCabinType()));
        cabin.setApplyUldJson(writeUlds(request.getApplyUlds()));
        cabin.setUldNumber(request.getUldNumber() != null ? request.getUldNumber() : 0);
        cabin.setMaxVolume(request.getMaxVolume());
        cabin.setMaxPayload(request.getMaxPayload());
        cabin.setFloorAffordability(request.getFloorAffordability());
        cabin.setLoadLimit(request.getLoadLimit());
        cabin.setTemperatureCondition(request.getTemperatureCondition());
        cabin.setRemark(request.getRemark());
        if (cabinId != null) {
            cabinMapper.updateById(cabin);
            doorMapper.delete(new LambdaQueryWrapper<FltActypeCabinDoor>()
                    .eq(FltActypeCabinDoor::getCabinId, cabin.getId()));
        } else {
            cabinMapper.insert(cabin);
        }

        for (FlightSeasonScrDtos.CabinDoorInput d : request.getDoors()) {
            FltActypeCabinDoor door = new FltActypeCabinDoor();
            door.setTenantId(tenantId);
            door.setCabinId(cabin.getId());
            door.setDoorCode(upper(d.getDoorCode()));
            door.setDoorName(d.getDoorName());
            door.setDoorWidthCm(d.getDoorWidthCm());
            door.setDoorHeightCm(d.getDoorHeightCm());
            doorMapper.insert(door);
        }
        return toCabinVO(cabin);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCabin(Long cabinId) {
        FltActypeCabin cabin = cabinMapper.selectById(cabinId);
        if (cabin == null) {
            throw new BusinessException(404, "货舱记录不存在");
        }
        doorMapper.delete(new LambdaQueryWrapper<FltActypeCabinDoor>().eq(FltActypeCabinDoor::getCabinId, cabinId));
        cabinMapper.deleteById(cabinId);
    }

    /** {@inheritDoc} */
    @Override
    public List<FltAirportWorkConfig> listWorkConfigs(String airportCode) {
        LambdaQueryWrapper<FltAirportWorkConfig> wrapper = new LambdaQueryWrapper<FltAirportWorkConfig>()
                .orderByAsc(FltAirportWorkConfig::getAirportCode, FltAirportWorkConfig::getWorkStartTime);
        if (StringUtils.hasText(airportCode)) {
            wrapper.eq(FltAirportWorkConfig::getAirportCode, upper(airportCode));
        }
        return workConfigMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltAirportWorkConfig saveWorkConfig(Long id, FlightSeasonScrDtos.AirportWorkConfigSaveRequest request) {
        if (request.getConfigEndDate() != null && request.getConfigEndDate().isBefore(request.getConfigStartDate())) {
            throw new BusinessException(400, "宵禁失效日期不能早于生效日期");
        }
        FltAirportWorkConfig entity;
        if (id != null) {
            entity = workConfigMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "机场作业时间窗不存在");
            }
        } else {
            entity = new FltAirportWorkConfig();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAirportCode(upper(request.getAirportCode()));
        entity.setWorkType(upper(request.getWorkType()));
        entity.setWorkStartTime(request.getWorkStartTime());
        entity.setWorkEndTime(request.getWorkEndTime());
        entity.setConfigStartDate(request.getConfigStartDate());
        entity.setConfigEndDate(request.getConfigEndDate());
        entity.setValid(request.getValid() != null ? request.getValid() : 1);
        entity.setRemark(request.getRemark());
        if (id != null) {
            workConfigMapper.updateById(entity);
        } else {
            workConfigMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteWorkConfig(Long id) {
        if (workConfigMapper.selectById(id) == null) {
            throw new BusinessException(404, "机场作业时间窗不存在");
        }
        workConfigMapper.deleteById(id);
    }

    private FlightSeasonScrDtos.ActypeCabinVO toCabinVO(FltActypeCabin c) {
        List<FltActypeCabinDoor> doors = doorMapper.selectList(new LambdaQueryWrapper<FltActypeCabinDoor>()
                .eq(FltActypeCabinDoor::getCabinId, c.getId())
                .orderByAsc(FltActypeCabinDoor::getId));
        List<FlightSeasonScrDtos.CabinDoorVO> doorVos = doors.stream()
                .map(d -> new FlightSeasonScrDtos.CabinDoorVO(
                        d.getId(), d.getDoorCode(), d.getDoorName(), d.getDoorWidthCm(), d.getDoorHeightCm()))
                .toList();
        return new FlightSeasonScrDtos.ActypeCabinVO(
                c.getId(), c.getActypeId(), c.getActypeCode(), c.getCabinType(),
                parseUlds(c.getApplyUldJson()), c.getUldNumber(),
                fmt(c.getMaxVolume(), 3), fmt(c.getMaxPayload(), 3),
                c.getFloorAffordability(), c.getLoadLimit(), c.getTemperatureCondition(), c.getRemark(), doorVos);
    }

    private List<String> parseUlds(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeUlds(List<String> ulds) {
        if (ulds == null || ulds.isEmpty()) {
            return "[]";
        }
        try {
            return MAPPER.writeValueAsString(ulds.stream().map(this::upper).distinct().toList());
        } catch (Exception ex) {
            return "[]";
        }
    }

    private String fmt(BigDecimal val, int scale) {
        return val != null ? val.setScale(scale, RoundingMode.HALF_UP).toPlainString() : "0.000";
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
