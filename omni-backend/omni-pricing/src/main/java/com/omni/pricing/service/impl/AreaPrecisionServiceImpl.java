package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAreaPrecision;
import com.omni.pricing.mapper.PrcAreaPrecisionMapper;
import com.omni.pricing.service.AreaPrecisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

/**
 * 区域与币种计费精度服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class AreaPrecisionServiceImpl implements AreaPrecisionService {

    private static final String GLOBAL_AREA = "GLOBAL";
    private static final String WILDCARD_CURRENCY = "*";

    private final PrcAreaPrecisionMapper precisionMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcAreaPrecision> pagePrecisions(int pageNum, int pageSize,
                                                       String areaCode, String currencyCode, String sceneType) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcAreaPrecision> wrapper = new LambdaQueryWrapper<PrcAreaPrecision>()
                .orderByAsc(PrcAreaPrecision::getAreaCode, PrcAreaPrecision::getCurrencyCode, PrcAreaPrecision::getSceneType);
        if (StringUtils.hasText(areaCode)) {
            wrapper.eq(PrcAreaPrecision::getAreaCode, upper(areaCode));
        }
        if (StringUtils.hasText(currencyCode)) {
            wrapper.eq(PrcAreaPrecision::getCurrencyCode, upper(currencyCode));
        }
        if (StringUtils.hasText(sceneType)) {
            wrapper.eq(PrcAreaPrecision::getSceneType, upper(sceneType));
        }
        Page<PrcAreaPrecision> page = precisionMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcAreaPrecision savePrecision(Long id, PricingMasterDataDtos.AreaPrecisionSaveRequest request) {
        String area = upper(request.getAreaCode());
        String currency = upper(request.getCurrencyCode());
        String scene = upper(request.getSceneType());
        Long dup = precisionMapper.selectCount(new LambdaQueryWrapper<PrcAreaPrecision>()
                .eq(PrcAreaPrecision::getAreaCode, area)
                .eq(PrcAreaPrecision::getCurrencyCode, currency)
                .eq(PrcAreaPrecision::getSceneType, scene)
                .ne(id != null, PrcAreaPrecision::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "区域精度配置已存在: " + area + "/" + currency + "/" + scene);
        }

        PrcAreaPrecision entity;
        if (id != null) {
            entity = precisionMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "区域精度配置不存在");
            }
        } else {
            entity = new PrcAreaPrecision();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAreaCode(area);
        entity.setCurrencyCode(currency);
        entity.setSceneType(scene);
        entity.setDecimalScale(request.getDecimalScale());
        entity.setRoundingMode(upper(request.getRoundingMode()));
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);

        if (id != null) {
            precisionMapper.updateById(entity);
        } else {
            precisionMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePrecision(Long id) {
        if (precisionMapper.selectById(id) == null) {
            throw new BusinessException(404, "区域精度配置不存在");
        }
        precisionMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PricingMasterDataDtos.PrecisionRule resolvePrecision(String areaCode, String currencyCode, String sceneType) {
        String area = StringUtils.hasText(areaCode) ? upper(areaCode) : GLOBAL_AREA;
        String currency = StringUtils.hasText(currencyCode) ? upper(currencyCode) : WILDCARD_CURRENCY;
        String scene = StringUtils.hasText(sceneType) ? upper(sceneType) : "CHARGE";

        List<PrcAreaPrecision> candidates = precisionMapper.selectList(new LambdaQueryWrapper<PrcAreaPrecision>()
                .eq(PrcAreaPrecision::getSceneType, scene)
                .eq(PrcAreaPrecision::getStatus, "ACTIVE")
                .in(PrcAreaPrecision::getAreaCode, List.of(area, GLOBAL_AREA))
                .in(PrcAreaPrecision::getCurrencyCode, List.of(currency, WILDCARD_CURRENCY)));

        PrcAreaPrecision hit = findMatch(candidates, area, currency);
        if (hit == null) {
            hit = findMatch(candidates, area, WILDCARD_CURRENCY);
        }
        if (hit == null) {
            hit = findMatch(candidates, GLOBAL_AREA, currency);
        }
        if (hit == null) {
            hit = findMatch(candidates, GLOBAL_AREA, WILDCARD_CURRENCY);
        }
        if (hit == null) {
            return new PricingMasterDataDtos.PrecisionRule(GLOBAL_AREA, WILDCARD_CURRENCY, scene, 2, "HALF_UP");
        }
        return new PricingMasterDataDtos.PrecisionRule(
                hit.getAreaCode(), hit.getCurrencyCode(), hit.getSceneType(),
                hit.getDecimalScale() != null ? hit.getDecimalScale() : 2,
                StringUtils.hasText(hit.getRoundingMode()) ? hit.getRoundingMode() : "HALF_UP");
    }

    /** {@inheritDoc} */
    @Override
    public BigDecimal round(String areaCode, String currencyCode, String sceneType, BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        PricingMasterDataDtos.PrecisionRule rule = resolvePrecision(areaCode, currencyCode, sceneType);
        RoundingMode mode = parseRoundingMode(rule.roundingMode());
        return value.setScale(rule.decimalScale(), mode);
    }

    private PrcAreaPrecision findMatch(List<PrcAreaPrecision> list, String area, String currency) {
        return list.stream()
                .filter(p -> area.equalsIgnoreCase(p.getAreaCode()) && currency.equalsIgnoreCase(p.getCurrencyCode()))
                .findFirst()
                .orElse(null);
    }

    private RoundingMode parseRoundingMode(String mode) {
        return switch (upper(mode)) {
            case "UP" -> RoundingMode.UP;
            case "DOWN" -> RoundingMode.DOWN;
            case "HALF_EVEN" -> RoundingMode.HALF_EVEN;
            default -> RoundingMode.HALF_UP;
        };
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }
}
