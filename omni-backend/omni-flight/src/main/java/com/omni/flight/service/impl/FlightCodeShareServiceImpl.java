package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltCodeShareConfig;
import com.omni.flight.mapper.FltCodeShareConfigMapper;
import com.omni.flight.service.FlightCodeShareService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;

/**
 * 代码共享航班航段配置服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightCodeShareServiceImpl implements FlightCodeShareService {

    private final FltCodeShareConfigMapper codeShareMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<FltCodeShareConfig> pageConfigs(int pageNum, int pageSize, String carrierFlightNo, String status) {
        LambdaQueryWrapper<FltCodeShareConfig> wrapper = new LambdaQueryWrapper<FltCodeShareConfig>()
                .orderByAsc(FltCodeShareConfig::getCarrierFlightNo, FltCodeShareConfig::getDepAirportCode);
        if (StringUtils.hasText(carrierFlightNo)) {
            wrapper.like(FltCodeShareConfig::getCarrierFlightNo, upper(carrierFlightNo));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(FltCodeShareConfig::getStatus, upper(status));
        }
        Page<FltCodeShareConfig> page = codeShareMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<FltCodeShareConfig> listByCarrierFlightNo(String carrierFlightNo) {
        return codeShareMapper.selectList(new LambdaQueryWrapper<FltCodeShareConfig>()
                .eq(FltCodeShareConfig::getCarrierFlightNo, upper(carrierFlightNo))
                .eq(FltCodeShareConfig::getStatus, "NORMAL"));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltCodeShareConfig saveConfig(Long id, FlightSsotDtos.CodeShareSaveRequest request) {
        String mainFlt = upper(request.getCarrierFlightNo());
        String shareFlt = upper(request.getShareCarrierFlightNo());
        String dep = upper(request.getDepAirportCode());
        String arr = upper(request.getArrAirportCode());
        if (dep.equals(arr)) {
            throw new BusinessException(400, "共享航段出发站与到达站不能相同");
        }
        if (mainFlt.equals(shareFlt)) {
            throw new BusinessException(400, "主航班号与共享航班号不能相同");
        }
        Long dup = codeShareMapper.selectCount(new LambdaQueryWrapper<FltCodeShareConfig>()
                .eq(FltCodeShareConfig::getCarrierFlightNo, mainFlt)
                .eq(FltCodeShareConfig::getShareCarrierFlightNo, shareFlt)
                .eq(FltCodeShareConfig::getDepAirportCode, dep)
                .eq(FltCodeShareConfig::getArrAirportCode, arr)
                .ne(id != null, FltCodeShareConfig::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "代码共享配置已存在: " + mainFlt + "/" + shareFlt + " " + dep + "-" + arr);
        }

        FltCodeShareConfig entity;
        if (id != null) {
            entity = codeShareMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "代码共享配置不存在");
            }
        } else {
            entity = new FltCodeShareConfig();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setCarrierFlightNo(mainFlt);
        entity.setShareCarrierFlightNo(shareFlt);
        entity.setShareType(upper(request.getShareType()));
        entity.setDepAirportCode(dep);
        entity.setArrAirportCode(arr);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "NORMAL");
        entity.setRemark(request.getRemark());
        if (id != null) {
            codeShareMapper.updateById(entity);
        } else {
            codeShareMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltCodeShareConfig toggleStatus(Long id, boolean enabled) {
        FltCodeShareConfig entity = codeShareMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "代码共享配置不存在");
        }
        entity.setStatus(enabled ? "NORMAL" : "DISABLED");
        codeShareMapper.updateById(entity);
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteConfig(Long id) {
        FltCodeShareConfig entity = codeShareMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "代码共享配置不存在");
        }
        codeShareMapper.deleteById(id);
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
