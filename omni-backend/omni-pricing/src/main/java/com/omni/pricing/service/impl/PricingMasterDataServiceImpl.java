package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAgentMinCharge;
import com.omni.pricing.entity.PrcLineMinWeight;
import com.omni.pricing.entity.PrcUldBaseWeight;
import com.omni.pricing.entity.PrcUldBaseWeightLog;
import com.omni.pricing.entity.PrcWeightLevel;
import com.omni.pricing.entity.PrcWeightLevelItem;
import com.omni.pricing.entity.PrcWeightLevelScale;
import com.omni.pricing.mapper.PrcAgentMinChargeMapper;
import com.omni.pricing.mapper.PrcLineMinWeightMapper;
import com.omni.pricing.mapper.PrcUldBaseWeightLogMapper;
import com.omni.pricing.mapper.PrcUldBaseWeightMapper;
import com.omni.pricing.mapper.PrcWeightLevelItemMapper;
import com.omni.pricing.mapper.PrcWeightLevelMapper;
import com.omni.pricing.mapper.PrcWeightLevelScaleMapper;
import com.omni.pricing.service.PricingMasterDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 运价计费参数主数据服务实现（重量等级/密度比、ULD 基重与变更历史、航线最低重、代理最低运费）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PricingMasterDataServiceImpl implements PricingMasterDataService {

    private final PrcWeightLevelMapper weightLevelMapper;
    private final PrcWeightLevelItemMapper weightLevelItemMapper;
    private final PrcWeightLevelScaleMapper weightLevelScaleMapper;
    private final PrcUldBaseWeightMapper uldBaseWeightMapper;
    private final PrcUldBaseWeightLogMapper uldBaseWeightLogMapper;
    private final PrcLineMinWeightMapper lineMinWeightMapper;
    private final PrcAgentMinChargeMapper agentMinChargeMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<PricingMasterDataDtos.WeightLevelDetailVO> pageWeightLevels(int pageNum, int pageSize,
                                                                                  String levelType, String di) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcWeightLevel> wrapper = new LambdaQueryWrapper<PrcWeightLevel>()
                .orderByAsc(PrcWeightLevel::getLevelType, PrcWeightLevel::getLevelCode);
        if (StringUtils.hasText(levelType)) {
            wrapper.eq(PrcWeightLevel::getLevelType, upper(levelType));
        }
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcWeightLevel::getDi, upper(di));
        }
        Page<PrcWeightLevel> page = weightLevelMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        if (page.getRecords().isEmpty()) {
            return new PageResult<>(List.of(), page.getTotal(), safePageSize, safePageNum);
        }
        List<Long> ids = page.getRecords().stream().map(PrcWeightLevel::getId).toList();
        Map<Long, List<PrcWeightLevelItem>> itemsMap = weightLevelItemMapper.selectList(
                        new LambdaQueryWrapper<PrcWeightLevelItem>()
                                .in(PrcWeightLevelItem::getLevelId, ids)
                                .orderByAsc(PrcWeightLevelItem::getSortOrder, PrcWeightLevelItem::getMinWeight))
                .stream().collect(Collectors.groupingBy(PrcWeightLevelItem::getLevelId));
        Map<Long, List<PrcWeightLevelScale>> scalesMap = weightLevelScaleMapper.selectList(
                        new LambdaQueryWrapper<PrcWeightLevelScale>()
                                .in(PrcWeightLevelScale::getLevelId, ids)
                                .orderByAsc(PrcWeightLevelScale::getSortOrder, PrcWeightLevelScale::getMinDensity))
                .stream().collect(Collectors.groupingBy(PrcWeightLevelScale::getLevelId));

        List<PricingMasterDataDtos.WeightLevelDetailVO> records = page.getRecords().stream()
                .map(wl -> toWeightLevelVO(wl, itemsMap.getOrDefault(wl.getId(), List.of()),
                        scalesMap.getOrDefault(wl.getId(), List.of())))
                .toList();
        return new PageResult<>(records, page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingMasterDataDtos.WeightLevelDetailVO saveWeightLevel(Long id, PricingMasterDataDtos.WeightLevelSaveRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String code = upper(request.getLevelCode());
        Long dup = weightLevelMapper.selectCount(new LambdaQueryWrapper<PrcWeightLevel>()
                .eq(PrcWeightLevel::getLevelCode, code)
                .ne(id != null, PrcWeightLevel::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "重量等级/密度比模板代码已存在: " + code);
        }

        PrcWeightLevel entity;
        if (id != null) {
            entity = weightLevelMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "重量等级模板不存在");
            }
        } else {
            entity = new PrcWeightLevel();
            entity.setTenantId(tenantId);
        }
        entity.setLevelCode(code);
        entity.setLevelName(request.getLevelName().trim());
        entity.setLevelType(StringUtils.hasText(request.getLevelType()) ? upper(request.getLevelType()) : "WEIGHT");
        entity.setHasMinCharge(request.getHasMinCharge() != null ? request.getHasMinCharge() : 1);
        entity.setDi(StringUtils.hasText(request.getDi()) ? upper(request.getDi()) : "ALL");
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);

        if (id != null) {
            weightLevelMapper.updateById(entity);
        } else {
            weightLevelMapper.insert(entity);
        }

        if (request.getItems() != null) {
            replaceWeightItems(tenantId, entity.getId(), request.getItems());
        }
        if (request.getScales() != null) {
            replaceDensityScales(tenantId, entity.getId(), request.getScales());
        }

        List<PrcWeightLevelItem> items = weightLevelItemMapper.selectList(
                new LambdaQueryWrapper<PrcWeightLevelItem>()
                        .eq(PrcWeightLevelItem::getLevelId, entity.getId())
                        .orderByAsc(PrcWeightLevelItem::getSortOrder, PrcWeightLevelItem::getMinWeight));
        List<PrcWeightLevelScale> scales = weightLevelScaleMapper.selectList(
                new LambdaQueryWrapper<PrcWeightLevelScale>()
                        .eq(PrcWeightLevelScale::getLevelId, entity.getId())
                        .orderByAsc(PrcWeightLevelScale::getSortOrder, PrcWeightLevelScale::getMinDensity));
        return toWeightLevelVO(entity, items, scales);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteWeightLevel(Long id) {
        if (weightLevelMapper.selectById(id) == null) {
            throw new BusinessException(404, "重量等级模板不存在");
        }
        weightLevelItemMapper.delete(new LambdaQueryWrapper<PrcWeightLevelItem>().eq(PrcWeightLevelItem::getLevelId, id));
        weightLevelScaleMapper.delete(new LambdaQueryWrapper<PrcWeightLevelScale>().eq(PrcWeightLevelScale::getLevelId, id));
        weightLevelMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PricingMasterDataDtos.UldBaseWeightVO> pageUldBaseWeights(int pageNum, int pageSize,
                                                                                String uldType, String di) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcUldBaseWeight> wrapper = new LambdaQueryWrapper<PrcUldBaseWeight>()
                .orderByAsc(PrcUldBaseWeight::getUldType, PrcUldBaseWeight::getActype)
                .orderByDesc(PrcUldBaseWeight::getEffectiveDate);
        if (StringUtils.hasText(uldType)) {
            wrapper.eq(PrcUldBaseWeight::getUldType, upper(uldType));
        }
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcUldBaseWeight::getDi, upper(di));
        }
        Page<PrcUldBaseWeight> page = uldBaseWeightMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<PricingMasterDataDtos.UldBaseWeightVO> records = page.getRecords().stream().map(this::toUldVO).toList();
        return new PageResult<>(records, page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingMasterDataDtos.UldBaseWeightVO saveUldBaseWeight(Long id, PricingMasterDataDtos.UldBaseWeightSaveRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (request.getMaxWeight().compareTo(request.getPivotWeight()) < 0) {
            throw new BusinessException(400, "ULD 最大限重不能小于基重");
        }
        String uldType = upper(request.getUldType());
        String actype = StringUtils.hasText(request.getActype()) ? upper(request.getActype()) : "ALL";
        String di = StringUtils.hasText(request.getDi()) ? upper(request.getDi()) : "I";

        Long dup = uldBaseWeightMapper.selectCount(new LambdaQueryWrapper<PrcUldBaseWeight>()
                .eq(PrcUldBaseWeight::getUldType, uldType)
                .eq(PrcUldBaseWeight::getActype, actype)
                .eq(PrcUldBaseWeight::getDi, di)
                .eq(PrcUldBaseWeight::getEffectiveDate, request.getEffectiveDate())
                .ne(id != null, PrcUldBaseWeight::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "相同板箱/机型/生效日 ULD 基重记录已存在");
        }

        BigDecimal beforePivot = null;
        BigDecimal beforeMax = null;
        PrcUldBaseWeight entity;
        if (id != null) {
            entity = uldBaseWeightMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "ULD 基重记录不存在");
            }
            beforePivot = entity.getPivotWeight();
            beforeMax = entity.getMaxWeight();
        } else {
            entity = new PrcUldBaseWeight();
            entity.setTenantId(tenantId);
        }

        BigDecimal afterPivot = scale3(request.getPivotWeight());
        BigDecimal afterMax = scale3(request.getMaxWeight());
        entity.setUldType(uldType);
        entity.setActype(actype);
        entity.setDi(di);
        entity.setPivotWeight(afterPivot);
        entity.setMaxWeight(afterMax);
        entity.setVolumeCbm(request.getVolumeCbm() != null ? scale3(request.getVolumeCbm()) : BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP));
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);

        if (id != null) {
            uldBaseWeightMapper.updateById(entity);
        } else {
            uldBaseWeightMapper.insert(entity);
        }

        // 记录变更留痕日志
        PrcUldBaseWeightLog logRecord = new PrcUldBaseWeightLog();
        logRecord.setTenantId(tenantId);
        logRecord.setUldBaseWeightId(entity.getId());
        logRecord.setUldType(uldType);
        logRecord.setActype(actype);
        logRecord.setBeforePivotWeight(beforePivot);
        logRecord.setAfterPivotWeight(afterPivot);
        logRecord.setBeforeMaxWeight(beforeMax);
        logRecord.setAfterMaxWeight(afterMax);
        logRecord.setChangeReason(StringUtils.hasText(request.getChangeReason())
                ? request.getChangeReason().trim() : (id == null ? "首次创建基重标准" : "调整基重标准"));
        String operator = ServiceIdentityContext.require().username();
        logRecord.setOperatorName(StringUtils.hasText(operator) ? operator : "system");
        logRecord.setOperatedTime(LocalDateTime.now());
        uldBaseWeightLogMapper.insert(logRecord);

        return toUldVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUldBaseWeight(Long id) {
        if (uldBaseWeightMapper.selectById(id) == null) {
            throw new BusinessException(404, "ULD 基重记录不存在");
        }
        uldBaseWeightMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<PricingMasterDataDtos.UldBaseWeightLogVO> listUldBaseWeightLogs(Long uldBaseWeightId) {
        return uldBaseWeightLogMapper.selectList(new LambdaQueryWrapper<PrcUldBaseWeightLog>()
                        .eq(PrcUldBaseWeightLog::getUldBaseWeightId, uldBaseWeightId)
                        .orderByDesc(PrcUldBaseWeightLog::getOperatedTime, PrcUldBaseWeightLog::getId))
                .stream()
                .map(l -> new PricingMasterDataDtos.UldBaseWeightLogVO(
                        l.getId(), l.getUldBaseWeightId(), l.getUldType(), l.getActype(),
                        l.getBeforePivotWeight() != null ? l.getBeforePivotWeight().toPlainString() : null,
                        l.getAfterPivotWeight().toPlainString(),
                        l.getBeforeMaxWeight() != null ? l.getBeforeMaxWeight().toPlainString() : null,
                        l.getAfterMaxWeight().toPlainString(),
                        l.getChangeReason(), l.getOperatorName(), l.getOperatedTime()))
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcLineMinWeight> pageLineMinWeights(int pageNum, int pageSize, String origin, String dest) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcLineMinWeight> wrapper = new LambdaQueryWrapper<PrcLineMinWeight>()
                .orderByAsc(PrcLineMinWeight::getOrigin, PrcLineMinWeight::getDest);
        if (StringUtils.hasText(origin)) {
            wrapper.eq(PrcLineMinWeight::getOrigin, upper(origin));
        }
        if (StringUtils.hasText(dest)) {
            wrapper.eq(PrcLineMinWeight::getDest, upper(dest));
        }
        Page<PrcLineMinWeight> page = lineMinWeightMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcLineMinWeight saveLineMinWeight(Long id, PricingMasterDataDtos.LineMinWeightSaveRequest request) {
        PrcLineMinWeight entity;
        if (id != null) {
            entity = lineMinWeightMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "航线最低重配置不存在");
            }
        } else {
            entity = new PrcLineMinWeight();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setDi(upper(request.getDi()));
        entity.setProductCode(StringUtils.hasText(request.getProductCode()) ? upper(request.getProductCode()) : "ALL");
        entity.setMinChargeableWeight(scale3(request.getMinChargeableWeight()));
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);
        if (id != null) {
            lineMinWeightMapper.updateById(entity);
        } else {
            lineMinWeightMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteLineMinWeight(Long id) {
        if (lineMinWeightMapper.selectById(id) == null) {
            throw new BusinessException(404, "航线最低重配置不存在");
        }
        lineMinWeightMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcAgentMinCharge> pageAgentMinCharges(int pageNum, int pageSize,
                                                             String agentSixCode, String origin, String dest) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcAgentMinCharge> wrapper = new LambdaQueryWrapper<PrcAgentMinCharge>()
                .orderByAsc(PrcAgentMinCharge::getAgentSixCode, PrcAgentMinCharge::getOrigin, PrcAgentMinCharge::getDest);
        if (StringUtils.hasText(agentSixCode)) {
            wrapper.eq(PrcAgentMinCharge::getAgentSixCode, upper(agentSixCode));
        }
        if (StringUtils.hasText(origin)) {
            wrapper.eq(PrcAgentMinCharge::getOrigin, upper(origin));
        }
        if (StringUtils.hasText(dest)) {
            wrapper.eq(PrcAgentMinCharge::getDest, upper(dest));
        }
        Page<PrcAgentMinCharge> page = agentMinChargeMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcAgentMinCharge saveAgentMinCharge(Long id, PricingMasterDataDtos.AgentMinChargeSaveRequest request) {
        PrcAgentMinCharge entity;
        if (id != null) {
            entity = agentMinChargeMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "代理人最低运费配置不存在");
            }
        } else {
            entity = new PrcAgentMinCharge();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAgentSixCode(upper(request.getAgentSixCode()));
        entity.setOrigin(StringUtils.hasText(request.getOrigin()) ? upper(request.getOrigin()) : "ALL");
        entity.setDest(StringUtils.hasText(request.getDest()) ? upper(request.getDest()) : "ALL");
        entity.setDi(upper(request.getDi()));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setMinChargeAmount(request.getMinChargeAmount().setScale(4, RoundingMode.HALF_UP));
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);
        if (id != null) {
            agentMinChargeMapper.updateById(entity);
        } else {
            agentMinChargeMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAgentMinCharge(Long id) {
        if (agentMinChargeMapper.selectById(id) == null) {
            throw new BusinessException(404, "代理人最低运费配置不存在");
        }
        agentMinChargeMapper.deleteById(id);
    }

    private void replaceWeightItems(Long tenantId, Long levelId, List<PricingMasterDataDtos.WeightLevelItemInput> inputs) {
        weightLevelItemMapper.delete(new LambdaQueryWrapper<PrcWeightLevelItem>().eq(PrcWeightLevelItem::getLevelId, levelId));
        Set<String> seen = new HashSet<>();
        int idx = 1;
        for (PricingMasterDataDtos.WeightLevelItemInput input : inputs) {
            String code = upper(input.getBreakCode());
            if (!seen.add(code)) {
                throw new BusinessException(400, "重量分界点编码重复: " + code);
            }
            if (input.getMaxWeight() != null && input.getMaxWeight().compareTo(input.getMinWeight()) < 0) {
                throw new BusinessException(400, "分界点最大重量不能小于最小重量: " + code);
            }
            PrcWeightLevelItem item = new PrcWeightLevelItem();
            item.setTenantId(tenantId);
            item.setLevelId(levelId);
            item.setBreakCode(code);
            item.setMinWeight(scale3(input.getMinWeight()));
            item.setMaxWeight(input.getMaxWeight() != null ? scale3(input.getMaxWeight()) : null);
            item.setSortOrder(input.getSortOrder() != null ? input.getSortOrder() : idx);
            weightLevelItemMapper.insert(item);
            idx++;
        }
    }

    private void replaceDensityScales(Long tenantId, Long levelId, List<PricingMasterDataDtos.WeightLevelScaleInput> inputs) {
        weightLevelScaleMapper.delete(new LambdaQueryWrapper<PrcWeightLevelScale>().eq(PrcWeightLevelScale::getLevelId, levelId));
        Set<String> seen = new HashSet<>();
        int idx = 1;
        for (PricingMasterDataDtos.WeightLevelScaleInput input : inputs) {
            String code = upper(input.getScaleCode());
            if (!seen.add(code)) {
                throw new BusinessException(400, "密度比分档编码重复: " + code);
            }
            if (input.getMaxDensity() != null && input.getMaxDensity().compareTo(input.getMinDensity()) < 0) {
                throw new BusinessException(400, "密度分档最大值不能小于最小值: " + code);
            }
            PrcWeightLevelScale scale = new PrcWeightLevelScale();
            scale.setTenantId(tenantId);
            scale.setLevelId(levelId);
            scale.setScaleCode(code);
            scale.setMinDensity(input.getMinDensity().setScale(4, RoundingMode.HALF_UP));
            scale.setMaxDensity(input.getMaxDensity() != null ? input.getMaxDensity().setScale(4, RoundingMode.HALF_UP) : null);
            scale.setSortOrder(input.getSortOrder() != null ? input.getSortOrder() : idx);
            weightLevelScaleMapper.insert(scale);
            idx++;
        }
    }

    private PricingMasterDataDtos.WeightLevelDetailVO toWeightLevelVO(PrcWeightLevel wl,
                                                                      List<PrcWeightLevelItem> items,
                                                                      List<PrcWeightLevelScale> scales) {
        List<PricingMasterDataDtos.WeightLevelItemVO> itemVos = items.stream()
                .map(i -> new PricingMasterDataDtos.WeightLevelItemVO(
                        i.getId(), i.getBreakCode(),
                        scale3(i.getMinWeight()).toPlainString(),
                        i.getMaxWeight() != null ? scale3(i.getMaxWeight()).toPlainString() : null,
                        i.getSortOrder()))
                .toList();
        List<PricingMasterDataDtos.WeightLevelScaleVO> scaleVos = scales.stream()
                .map(s -> new PricingMasterDataDtos.WeightLevelScaleVO(
                        s.getId(), s.getScaleCode(),
                        s.getMinDensity().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                        s.getMaxDensity() != null ? s.getMaxDensity().setScale(4, RoundingMode.HALF_UP).toPlainString() : null,
                        s.getSortOrder()))
                .toList();
        return new PricingMasterDataDtos.WeightLevelDetailVO(
                wl.getId(), wl.getLevelCode(), wl.getLevelName(), wl.getLevelType(),
                wl.getHasMinCharge(), wl.getDi(), wl.getStatus(), wl.getRemark(), itemVos, scaleVos);
    }

    private PricingMasterDataDtos.UldBaseWeightVO toUldVO(PrcUldBaseWeight u) {
        return new PricingMasterDataDtos.UldBaseWeightVO(
                u.getId(), u.getUldType(), u.getActype(), u.getDi(),
                scale3(u.getPivotWeight()).toPlainString(),
                scale3(u.getMaxWeight()).toPlainString(),
                u.getVolumeCbm() != null ? scale3(u.getVolumeCbm()).toPlainString() : "0.000",
                u.getEffectiveDate(), u.getExpireDate(), u.getStatus(), u.getRemark());
    }

    private BigDecimal scale3(BigDecimal val) {
        return (val != null ? val : BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP);
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }
}
