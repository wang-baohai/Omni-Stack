package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.domain.AwbMod7Validator;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAdjustThreshold;
import com.omni.pricing.entity.PrcAwbAdditionalFee;
import com.omni.pricing.entity.PrcAwbAdjustExtra;
import com.omni.pricing.entity.PrcAwbAdjustRate;
import com.omni.pricing.entity.PrcExtraChargeRate;
import com.omni.pricing.entity.PrcGuideGenConfig;
import com.omni.pricing.entity.PrcGuideRate;
import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import com.omni.pricing.entity.PrcRuleBottomMatch;
import com.omni.pricing.entity.PrcRuleLinkage;
import com.omni.pricing.entity.PrcRuleMatchPriority;
import com.omni.pricing.entity.PrcRuleTactExtra;
import com.omni.pricing.entity.PrcSpecialCargoRate;
import com.omni.pricing.entity.PrcTactRate;
import com.omni.pricing.mapper.PrcAdjustThresholdMapper;
import com.omni.pricing.mapper.PrcAwbAdditionalFeeMapper;
import com.omni.pricing.mapper.PrcAwbAdjustExtraMapper;
import com.omni.pricing.mapper.PrcAwbAdjustRateMapper;
import com.omni.pricing.mapper.PrcExtraChargeRateMapper;
import com.omni.pricing.mapper.PrcGuideGenConfigMapper;
import com.omni.pricing.mapper.PrcGuideRateMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.mapper.PrcRuleBottomMatchMapper;
import com.omni.pricing.mapper.PrcRuleLinkageMapper;
import com.omni.pricing.mapper.PrcRuleMatchPriorityMapper;
import com.omni.pricing.mapper.PrcRuleTactExtraMapper;
import com.omni.pricing.mapper.PrcSpecialCargoRateMapper;
import com.omni.pricing.mapper.PrcTactRateMapper;
import com.omni.pricing.service.PricingSerialService;
import com.omni.pricing.service.PricingSpecialTariffService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * TACT 公布运价、特货倍率、杂费服务费、账前/账后运单调整、指导价滚动生成与 4 类算价规则服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PricingSpecialTariffServiceImpl implements PricingSpecialTariffService {

    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private final PrcTactRateMapper tactMapper;
    private final PrcSpecialCargoRateMapper specialCargoMapper;
    private final PrcExtraChargeRateMapper extraChargeMapper;
    private final PrcRuleTactExtraMapper ruleTactExtraMapper;
    private final PrcAwbAdjustRateMapper awbAdjustMapper;
    private final PrcAwbAdjustExtraMapper awbAdjustExtraMapper;
    private final PrcAwbAdditionalFeeMapper additionalFeeMapper;
    private final PrcAdjustThresholdMapper thresholdMapper;
    private final PrcGuideRateMapper guideRateMapper;
    private final PrcGuideGenConfigMapper guideGenConfigMapper;
    private final PrcRuleMatchPriorityMapper ruleMatchPriorityMapper;
    private final PrcRuleBottomMatchMapper ruleBottomMatchMapper;
    private final PrcRuleLinkageMapper ruleLinkageMapper;
    private final PrcRatePublishedMapper ratePublishedMapper;
    private final PrcRatePublishedPriceMapper ratePublishedPriceMapper;
    private final PricingSerialService serialService;

    // ==================== 1. TACT ====================

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcTactRate> pageTactRates(int pageNum, int pageSize, String di, String origin,
                                                 String dest, String period) {
        LambdaQueryWrapper<PrcTactRate> wrapper = new LambdaQueryWrapper<PrcTactRate>()
                .orderByDesc(PrcTactRate::getPeriod)
                .orderByAsc(PrcTactRate::getOrigin, PrcTactRate::getDest, PrcTactRate::getWeightBreak);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcTactRate::getDi, upper(di));
        }
        if (StringUtils.hasText(origin)) {
            wrapper.eq(PrcTactRate::getOrigin, upper(origin));
        }
        if (StringUtils.hasText(dest)) {
            wrapper.eq(PrcTactRate::getDest, upper(dest));
        }
        if (StringUtils.hasText(period)) {
            wrapper.eq(PrcTactRate::getPeriod, period.trim());
        }
        Page<PrcTactRate> page = tactMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcTactRate saveTactRate(Long id, PricingSpecialDtos.TactRateSaveRequest request) {
        validateDateWindow(request.getEffectiveDate(), request.getExpireDate());
        PrcTactRate entity = id != null ? requireEntity(tactMapper.selectById(id), "TACT运价") : new PrcTactRate();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAgmId(request.getAgmId());
        entity.setSourceType(upper(request.getSourceType()));
        entity.setPeriod(request.getPeriod().trim());
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setCarrierCode(optUpper(request.getCarrierCode()));
        entity.setCargoCode(optUpper(request.getCargoCode()));
        entity.setParentCargoCode(optUpper(request.getParentCargoCode()));
        entity.setRateClass(upper(request.getRateClass()));
        entity.setWeightBreak("M".equalsIgnoreCase(request.getRateClass()) ? null
                : (request.getWeightBreak() != null ? request.getWeightBreak().setScale(3, RoundingMode.HALF_UP) : BigDecimal.ZERO));
        entity.setUnitPrice(request.getUnitPrice().setScale(4, RoundingMode.HALF_UP));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            tactMapper.updateById(entity);
        } else {
            tactMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTactRate(Long id) {
        requireEntity(tactMapper.selectById(id), "TACT运价");
        tactMapper.deleteById(id);
    }

    // ==================== 2. 特货 N/M 倍率 ====================

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcSpecialCargoRate> pageSpecialCargoRates(int pageNum, int pageSize, String di, String splCode) {
        LambdaQueryWrapper<PrcSpecialCargoRate> wrapper = new LambdaQueryWrapper<PrcSpecialCargoRate>()
                .orderByAsc(PrcSpecialCargoRate::getDi, PrcSpecialCargoRate::getSplCode, PrcSpecialCargoRate::getId);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcSpecialCargoRate::getDi, upper(di));
        }
        if (StringUtils.hasText(splCode)) {
            wrapper.eq(PrcSpecialCargoRate::getSplCode, upper(splCode));
        }
        Page<PrcSpecialCargoRate> page = specialCargoMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcSpecialCargoRate saveSpecialCargoRate(Long id, PricingSpecialDtos.SpecialCargoSaveRequest request) {
        validateDateWindow(request.getEffectiveDate(), request.getExpireDate());
        PrcSpecialCargoRate entity = id != null
                ? requireEntity(specialCargoMapper.selectById(id), "特货倍率") : new PrcSpecialCargoRate();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setSplCode(upper(request.getSplCode()));
        entity.setSplName(request.getSplName().trim());
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(optUpper(request.getOrigin()));
        entity.setDest(optUpper(request.getDest()));
        entity.setCarrierCode(optUpper(request.getCarrierCode()));
        entity.setNMultiplier(request.getNMultiplier().setScale(4, RoundingMode.HALF_UP));
        entity.setMMultiplier(request.getMMultiplier().setScale(4, RoundingMode.HALF_UP));
        entity.setAgentMOverride(scale4(request.getAgentMOverride()));
        entity.setMinChargeFloor(scale4(request.getMinChargeFloor()));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            specialCargoMapper.updateById(entity);
        } else {
            specialCargoMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSpecialCargoRate(Long id) {
        requireEntity(specialCargoMapper.selectById(id), "特货倍率");
        specialCargoMapper.deleteById(id);
    }

    // ==================== 3. 杂费与服务费 ====================

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcExtraChargeRate> pageExtraChargeRates(int pageNum, int pageSize, String di,
                                                               String extraCode, String chargeCategory) {
        LambdaQueryWrapper<PrcExtraChargeRate> wrapper = new LambdaQueryWrapper<PrcExtraChargeRate>()
                .orderByAsc(PrcExtraChargeRate::getDi, PrcExtraChargeRate::getExtraCode, PrcExtraChargeRate::getId);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcExtraChargeRate::getDi, upper(di));
        }
        if (StringUtils.hasText(extraCode)) {
            wrapper.eq(PrcExtraChargeRate::getExtraCode, upper(extraCode));
        }
        if (StringUtils.hasText(chargeCategory)) {
            wrapper.eq(PrcExtraChargeRate::getChargeCategory, upper(chargeCategory));
        }
        Page<PrcExtraChargeRate> page = extraChargeMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcExtraChargeRate saveExtraChargeRate(Long id, PricingSpecialDtos.ExtraChargeSaveRequest request) {
        validateDateWindow(request.getEffectiveDate(), request.getExpireDate());
        if (request.getMinCharge() != null && request.getMaxCharge() != null
                && request.getMaxCharge().compareTo(request.getMinCharge()) < 0) {
            throw new BusinessException(400, "杂费封顶金额不能小于最低收费");
        }
        PrcExtraChargeRate entity = id != null
                ? requireEntity(extraChargeMapper.selectById(id), "杂费费率") : new PrcExtraChargeRate();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setExtraCode(upper(request.getExtraCode()));
        entity.setExtraName(request.getExtraName().trim());
        entity.setChargeCategory(upper(request.getChargeCategory()));
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(optUpper(request.getOrigin()));
        entity.setDest(optUpper(request.getDest()));
        entity.setCarrierCode(optUpper(request.getCarrierCode()));
        entity.setSplCode(optUpper(request.getSplCode()));
        entity.setChargeUnit(upper(request.getChargeUnit()));
        entity.setUnitPrice(request.getUnitPrice().setScale(4, RoundingMode.HALF_UP));
        entity.setMinWeight(request.getMinWeight() != null ? request.getMinWeight().setScale(3, RoundingMode.HALF_UP) : null);
        entity.setMinCharge(scale4(request.getMinCharge()));
        entity.setMaxCharge(scale4(request.getMaxCharge()));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            extraChargeMapper.updateById(entity);
        } else {
            extraChargeMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteExtraChargeRate(Long id) {
        requireEntity(extraChargeMapper.selectById(id), "杂费费率");
        extraChargeMapper.deleteById(id);
    }

    // ==================== 4. 运单级账前/账后/额外费用调整 & 阈值 ====================

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcAwbAdjustRate> pageAwbAdjusts(int pageNum, int pageSize, String adjustType, String awbNo) {
        LambdaQueryWrapper<PrcAwbAdjustRate> wrapper = new LambdaQueryWrapper<PrcAwbAdjustRate>()
                .orderByDesc(PrcAwbAdjustRate::getId);
        if (StringUtils.hasText(adjustType)) {
            wrapper.eq(PrcAwbAdjustRate::getAdjustType, upper(adjustType));
        }
        if (StringUtils.hasText(awbNo)) {
            wrapper.like(PrcAwbAdjustRate::getAwbNo, awbNo.trim());
        }
        Page<PrcAwbAdjustRate> page = awbAdjustMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcAwbAdjustRate saveAwbAdjust(Long id, PricingSpecialDtos.AwbAdjustSaveRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String awbPrefix = request.getAwbPrefix().trim();
        String awbNo = request.getAwbNo().trim();
        if (!AwbMod7Validator.isValid(awbNo)) {
            throw new BusinessException(400, "运单号不满足 8 位数字 Mod7 校验: " + awbPrefix + "-" + awbNo);
        }
        if (request.getAdjustedUnitPrice() == null && request.getAdjustedCharge() == null) {
            throw new BusinessException(400, "调整后单价与调整后总运费至少填写一项");
        }

        // 拦截同运单、同调整类型重复有效单号
        String adjustType = upper(request.getAdjustType());
        Long dupAwb = awbAdjustMapper.selectCount(new LambdaQueryWrapper<PrcAwbAdjustRate>()
                .eq(PrcAwbAdjustRate::getAwbPrefix, awbPrefix)
                .eq(PrcAwbAdjustRate::getAwbNo, awbNo)
                .eq(PrcAwbAdjustRate::getAdjustType, adjustType)
                .in(PrcAwbAdjustRate::getStatus, List.of("DRAFT", "APPROVED", "PUBLISHED"))
                .ne(id != null, PrcAwbAdjustRate::getId, id));
        if (dupAwb != null && dupAwb > 0) {
            throw new BusinessException(409, "运单 " + awbPrefix + "-" + awbNo + " 已存在有效的 " + adjustType + " 调整单，禁止重复录入");
        }

        // 校验航线调整阈值红线
        PrcAdjustThreshold threshold = thresholdMapper.selectOne(new LambdaQueryWrapper<PrcAdjustThreshold>()
                .eq(PrcAdjustThreshold::getDi, upper(request.getDi()))
                .eq(PrcAdjustThreshold::getOrigin, upper(request.getOrigin()))
                .eq(PrcAdjustThreshold::getDest, upper(request.getDest()))
                .eq(PrcAdjustThreshold::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        if (threshold != null) {
            if (request.getAdjustedUnitPrice() != null && threshold.getMinUnitPrice() != null
                    && request.getAdjustedUnitPrice().compareTo(threshold.getMinUnitPrice()) < 0) {
                throw new BusinessException(400, "调整单价 " + request.getAdjustedUnitPrice().toPlainString()
                        + " 低于航线红线最低单价 " + threshold.getMinUnitPrice().toPlainString());
            }
            if (request.getAdjustedCharge() != null && threshold.getMaxAdjustAmount() != null
                    && request.getAdjustedCharge().compareTo(threshold.getMaxAdjustAmount()) > 0) {
                throw new BusinessException(400, "调整金额超出航线单票限额 " + threshold.getMaxAdjustAmount().toPlainString());
            }
        }

        PrcAwbAdjustRate entity = id != null
                ? requireEntity(awbAdjustMapper.selectById(id), "运单调整单") : new PrcAwbAdjustRate();
        if (id == null) {
            entity.setTenantId(tenantId);
            String no = StringUtils.hasText(request.getAdjustNo())
                    ? upper(request.getAdjustNo()) : serialService.nextSerial("ADJUST");
            entity.setAdjustNo(no);
        }
        entity.setAdjustType(adjustType);
        entity.setAwbPrefix(awbPrefix);
        entity.setAwbNo(awbNo);
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setFlightNo(optUpper(request.getFlightNo()));
        entity.setFlightDate(request.getFlightDate());
        entity.setAgentSixCode(optUpper(request.getAgentSixCode()));
        entity.setIsAllIn(request.getIsAllIn() != null ? request.getIsAllIn() : 0);
        entity.setBulkyRate(scale4(request.getBulkyRate()));
        entity.setAdjustedUnitPrice(scale4(request.getAdjustedUnitPrice()));
        entity.setAdjustedCharge(scale4(request.getAdjustedCharge()));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setReason(request.getReason().trim());
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());

        if (id != null) {
            awbAdjustMapper.updateById(entity);
            awbAdjustExtraMapper.delete(new LambdaQueryWrapper<PrcAwbAdjustExtra>()
                    .eq(PrcAwbAdjustExtra::getAdjustId, id));
        } else {
            awbAdjustMapper.insert(entity);
        }

        if (request.getExtras() != null) {
            for (PricingSpecialDtos.AwbAdjustExtraInput ex : request.getExtras()) {
                PrcAwbAdjustExtra extra = new PrcAwbAdjustExtra();
                extra.setTenantId(tenantId);
                extra.setAdjustId(entity.getId());
                extra.setExtraCode(upper(ex.getExtraCode()));
                extra.setChargeUnit(upper(ex.getChargeUnit()));
                extra.setAmount(ex.getAmount().setScale(4, RoundingMode.HALF_UP));
                extra.setCurrencyCode(StringUtils.hasText(ex.getCurrencyCode()) ? upper(ex.getCurrencyCode()) : "CNY");
                extra.setRemark(ex.getRemark());
                awbAdjustExtraMapper.insert(extra);
            }
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAwbAdjust(Long id) {
        requireEntity(awbAdjustMapper.selectById(id), "运单调整单");
        awbAdjustExtraMapper.delete(new LambdaQueryWrapper<PrcAwbAdjustExtra>()
                .eq(PrcAwbAdjustExtra::getAdjustId, id));
        awbAdjustMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcAwbAdditionalFee> pageAdditionalFees(int pageNum, int pageSize, String awbNo) {
        LambdaQueryWrapper<PrcAwbAdditionalFee> wrapper = new LambdaQueryWrapper<PrcAwbAdditionalFee>()
                .orderByDesc(PrcAwbAdditionalFee::getId);
        if (StringUtils.hasText(awbNo)) {
            wrapper.like(PrcAwbAdditionalFee::getAwbNo, awbNo.trim());
        }
        Page<PrcAwbAdditionalFee> page = additionalFeeMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcAwbAdditionalFee saveAdditionalFee(Long id, PricingSpecialDtos.AwbAdditionalFeeSaveRequest request) {
        if (!AwbMod7Validator.isValid(request.getAwbNo().trim())) {
            throw new BusinessException(400, "运单号不满足 8 位数字 Mod7 校验: " + request.getAwbNo());
        }
        PrcAwbAdditionalFee entity = id != null
                ? requireEntity(additionalFeeMapper.selectById(id), "额外费用") : new PrcAwbAdditionalFee();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
            entity.setFeeNo(StringUtils.hasText(request.getFeeNo())
                    ? upper(request.getFeeNo()) : "ADD-" + serialService.nextSerial("ADJUST"));
        }
        entity.setAwbPrefix(request.getAwbPrefix().trim());
        entity.setAwbNo(request.getAwbNo().trim());
        entity.setExtraCode(upper(request.getExtraCode()));
        entity.setAmount(request.getAmount().setScale(4, RoundingMode.HALF_UP));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setReason(request.getReason().trim());
        entity.setStatus(upper(request.getStatus()));
        if (id != null) {
            additionalFeeMapper.updateById(entity);
        } else {
            additionalFeeMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAdditionalFee(Long id) {
        requireEntity(additionalFeeMapper.selectById(id), "额外费用");
        additionalFeeMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcAdjustThreshold> listAdjustThresholds(String di) {
        LambdaQueryWrapper<PrcAdjustThreshold> wrapper = new LambdaQueryWrapper<PrcAdjustThreshold>()
                .orderByAsc(PrcAdjustThreshold::getDi, PrcAdjustThreshold::getOrigin, PrcAdjustThreshold::getDest);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcAdjustThreshold::getDi, upper(di));
        }
        return thresholdMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcAdjustThreshold saveAdjustThreshold(Long id, PricingSpecialDtos.AdjustThresholdSaveRequest request) {
        PrcAdjustThreshold entity = id != null
                ? requireEntity(thresholdMapper.selectById(id), "调整阈值") : new PrcAdjustThreshold();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setMaxDiscountPct(request.getMaxDiscountPct().setScale(4, RoundingMode.HALF_UP));
        entity.setMinUnitPrice(request.getMinUnitPrice().setScale(4, RoundingMode.HALF_UP));
        entity.setMaxAdjustAmount(scale4(request.getMaxAdjustAmount()));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            thresholdMapper.updateById(entity);
        } else {
            thresholdMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAdjustThreshold(Long id) {
        requireEntity(thresholdMapper.selectById(id), "调整阈值");
        thresholdMapper.deleteById(id);
    }

    // ==================== 5. 销售指导价与分位数滚动生成 ====================

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcGuideRate> pageGuideRates(int pageNum, int pageSize, String di, String origin,
                                                   String dest, String status) {
        LambdaQueryWrapper<PrcGuideRate> wrapper = new LambdaQueryWrapper<PrcGuideRate>()
                .orderByDesc(PrcGuideRate::getEffectiveDate)
                .orderByAsc(PrcGuideRate::getOrigin, PrcGuideRate::getDest, PrcGuideRate::getWeightBreak);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcGuideRate::getDi, upper(di));
        }
        if (StringUtils.hasText(origin)) {
            wrapper.eq(PrcGuideRate::getOrigin, upper(origin));
        }
        if (StringUtils.hasText(dest)) {
            wrapper.eq(PrcGuideRate::getDest, upper(dest));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcGuideRate::getStatus, upper(status));
        }
        Page<PrcGuideRate> page = guideRateMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcGuideRate saveGuideRate(Long id, PricingSpecialDtos.GuideRateSaveRequest request) {
        validateDateWindow(request.getEffectiveDate(), request.getExpireDate());
        PrcGuideRate entity = id != null ? requireEntity(guideRateMapper.selectById(id), "指导价") : new PrcGuideRate();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
            entity.setGuideNo(StringUtils.hasText(request.getGuideNo())
                    ? upper(request.getGuideNo()) : "GD-" + request.getPeriodCode() + "-" + System.currentTimeMillis() % 100000);
        }
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setCargoType(upper(request.getCargoType()));
        entity.setBreakCode(upper(request.getBreakCode()));
        entity.setWeightBreak(request.getWeightBreak() != null ? request.getWeightBreak().setScale(3, RoundingMode.HALF_UP) : null);
        entity.setGuidePrice(request.getGuidePrice().setScale(4, RoundingMode.HALF_UP));
        entity.setMinGuidePrice(request.getMinGuidePrice().setScale(4, RoundingMode.HALF_UP));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setPeriodCode(request.getPeriodCode().trim());
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setSourceType(upper(request.getSourceType()));
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            guideRateMapper.updateById(entity);
        } else {
            guideRateMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteGuideRate(Long id) {
        requireEntity(guideRateMapper.selectById(id), "指导价");
        guideRateMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcGuideGenConfig> listGuideGenConfigs() {
        return guideGenConfigMapper.selectList(new LambdaQueryWrapper<PrcGuideGenConfig>()
                .orderByAsc(PrcGuideGenConfig::getDi, PrcGuideGenConfig::getOrigin, PrcGuideGenConfig::getDest));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcGuideGenConfig saveGuideGenConfig(Long id, PricingSpecialDtos.GuideGenConfigSaveRequest request) {
        PrcGuideGenConfig entity = id != null
                ? requireEntity(guideGenConfigMapper.selectById(id), "指导价生成配置") : new PrcGuideGenConfig();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setConfigCode(upper(request.getConfigCode()));
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setCargoType(upper(request.getCargoType()));
        entity.setQuantilePct(request.getQuantilePct().setScale(4, RoundingMode.HALF_UP));
        entity.setFloorRatio(request.getFloorRatio().setScale(4, RoundingMode.HALF_UP));
        entity.setLookbackDays(request.getLookbackDays());
        entity.setValidityDays(request.getValidityDays());
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            guideGenConfigMapper.updateById(entity);
        } else {
            guideGenConfigMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteGuideGenConfig(Long id) {
        requireEntity(guideGenConfigMapper.selectById(id), "指导价生成配置");
        guideGenConfigMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingSpecialDtos.GuideGenerateSummary generateGuideRates(LocalDate effectiveDate) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LocalDate start = effectiveDate != null ? effectiveDate : LocalDate.now();
        String periodCode = start.format(PERIOD_FMT);

        List<PrcGuideGenConfig> configs = guideGenConfigMapper.selectList(
                new LambdaQueryWrapper<PrcGuideGenConfig>().eq(PrcGuideGenConfig::getStatus, "ACTIVE"));

        int generated = 0;
        int closedPrevious = 0;

        for (PrcGuideGenConfig cfg : configs) {
            LocalDate expire = start.plusDays(cfg.getValidityDays() != null ? cfg.getValidityDays() : 30);
            Map<String, List<BigDecimal>> samplesByBreak = collectPriceSamples(cfg);
            Map<String, BigDecimal> breakWeights = new LinkedHashMap<>();

            // 若无已发布协议样本，则回退采样 TACT 有效单价
            if (samplesByBreak.isEmpty()) {
                List<PrcTactRate> tactSamples = tactMapper.selectList(new LambdaQueryWrapper<PrcTactRate>()
                        .eq(PrcTactRate::getDi, cfg.getDi())
                        .eq(PrcTactRate::getOrigin, cfg.getOrigin())
                        .eq(PrcTactRate::getDest, cfg.getDest())
                        .eq(PrcTactRate::getStatus, "ACTIVE")
                        .ne(PrcTactRate::getRateClass, "M"));
                for (PrcTactRate tr : tactSamples) {
                    String bCode = tr.getWeightBreak() != null && tr.getWeightBreak().compareTo(BigDecimal.ZERO) > 0
                            ? "Q" + tr.getWeightBreak().stripTrailingZeros().toPlainString() : "N";
                    samplesByBreak.computeIfAbsent(bCode, k -> new ArrayList<>()).add(tr.getUnitPrice());
                    breakWeights.putIfAbsent(bCode, tr.getWeightBreak());
                }
            }

            for (Map.Entry<String, List<BigDecimal>> entry : samplesByBreak.entrySet()) {
                String breakCode = entry.getKey();
                BigDecimal quantilePrice = computeQuantile(entry.getValue(), cfg.getQuantilePct());
                BigDecimal minGuide = quantilePrice.multiply(cfg.getFloorRatio()).setScale(4, RoundingMode.HALF_UP);

                // 1. 收口同维度旧版有效指导价：expireDate = start - 1
                List<PrcGuideRate> previousList = guideRateMapper.selectList(new LambdaQueryWrapper<PrcGuideRate>()
                        .eq(PrcGuideRate::getDi, cfg.getDi())
                        .eq(PrcGuideRate::getOrigin, cfg.getOrigin())
                        .eq(PrcGuideRate::getDest, cfg.getDest())
                        .eq(PrcGuideRate::getCargoType, cfg.getCargoType())
                        .eq(PrcGuideRate::getBreakCode, breakCode)
                        .eq(PrcGuideRate::getStatus, "ACTIVE")
                        .lt(PrcGuideRate::getEffectiveDate, start)
                        .ge(PrcGuideRate::getExpireDate, start));
                for (PrcGuideRate prev : previousList) {
                    prev.setExpireDate(start.minusDays(1));
                    guideRateMapper.updateById(prev);
                    closedPrevious++;
                }

                // 2. 幂等 upsert 新一期指导价
                String guideNo = String.format("GD-%s-%s%s-%s-%s",
                        periodCode, cfg.getOrigin(), cfg.getDest(), cfg.getCargoType(), breakCode);
                PrcGuideRate existing = guideRateMapper.selectOne(new LambdaQueryWrapper<PrcGuideRate>()
                        .eq(PrcGuideRate::getGuideNo, guideNo)
                        .last("LIMIT 1"));
                PrcGuideRate target = existing != null ? existing : new PrcGuideRate();
                if (existing == null) {
                    target.setTenantId(tenantId);
                    target.setGuideNo(guideNo);
                }
                target.setDi(cfg.getDi());
                target.setOrigin(cfg.getOrigin());
                target.setDest(cfg.getDest());
                target.setCargoType(cfg.getCargoType());
                target.setBreakCode(breakCode);
                target.setWeightBreak(breakWeights.getOrDefault(breakCode, parseBreakWeight(breakCode)));
                target.setGuidePrice(quantilePrice);
                target.setMinGuidePrice(minGuide);
                target.setCurrencyCode(cfg.getCurrencyCode());
                target.setPeriodCode(periodCode);
                target.setEffectiveDate(start);
                target.setExpireDate(expire);
                target.setSourceType("AUTO_GEN");
                target.setStatus("ACTIVE");
                target.setRemark("按配置 " + cfg.getConfigCode() + " 分位数 " + cfg.getQuantilePct() + " 自动生成");
                if (existing != null) {
                    guideRateMapper.updateById(target);
                } else {
                    guideRateMapper.insert(target);
                }
                generated++;
            }
        }
        return new PricingSpecialDtos.GuideGenerateSummary(periodCode, start, generated, closedPrevious);
    }

    private Map<String, List<BigDecimal>> collectPriceSamples(PrcGuideGenConfig cfg) {
        Map<String, List<BigDecimal>> samples = new LinkedHashMap<>();
        List<PrcRatePublished> pubRows = ratePublishedMapper.selectList(new LambdaQueryWrapper<PrcRatePublished>()
                .eq(PrcRatePublished::getDi, cfg.getDi())
                .eq(PrcRatePublished::getOrigin, cfg.getOrigin())
                .eq(PrcRatePublished::getDest, cfg.getDest())
                .eq(PrcRatePublished::getStatus, "ACTIVE"));
        if (pubRows.isEmpty()) {
            return samples;
        }
        List<Long> pubIds = pubRows.stream().map(PrcRatePublished::getId).toList();
        List<PrcRatePublishedPrice> prices = ratePublishedPriceMapper.selectList(
                new LambdaQueryWrapper<PrcRatePublishedPrice>()
                        .in(PrcRatePublishedPrice::getPublishedId, pubIds)
                        .eq(PrcRatePublishedPrice::getPriceType, "UNIT"));
        for (PrcRatePublishedPrice p : prices) {
            samples.computeIfAbsent(upper(p.getBreakCode()), k -> new ArrayList<>()).add(p.getUnitPrice());
        }
        return samples;
    }

    /** 计算有序价格列表的 P 分位数（保留 4 位 HALF_UP） */
    public static BigDecimal computeQuantile(List<BigDecimal> values, BigDecimal quantilePct) {
        List<BigDecimal> sorted = values.stream().sorted(Comparator.naturalOrder()).toList();
        if (sorted.size() == 1) {
            return sorted.getFirst().setScale(4, RoundingMode.HALF_UP);
        }
        double p = quantilePct != null ? Math.max(0.0, Math.min(1.0, quantilePct.doubleValue())) : 0.5;
        double idx = p * (sorted.size() - 1);
        int lower = (int) Math.floor(idx);
        int upper = (int) Math.ceil(idx);
        if (lower == upper) {
            return sorted.get(lower).setScale(4, RoundingMode.HALF_UP);
        }
        BigDecimal fraction = BigDecimal.valueOf(idx - lower);
        BigDecimal diff = sorted.get(upper).subtract(sorted.get(lower));
        return sorted.get(lower).add(diff.multiply(fraction)).setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal parseBreakWeight(String breakCode) {
        if (breakCode != null && breakCode.startsWith("Q")) {
            try {
                return new BigDecimal(breakCode.substring(1)).setScale(3, RoundingMode.HALF_UP);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return "N".equalsIgnoreCase(breakCode) ? BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP) : null;
    }

    // ==================== 6. 4 类算价规则配置 ====================

    /** {@inheritDoc} */
    @Override
    public List<PrcRuleMatchPriority> listMatchPriorities(String di) {
        LambdaQueryWrapper<PrcRuleMatchPriority> wrapper = new LambdaQueryWrapper<PrcRuleMatchPriority>()
                .orderByAsc(PrcRuleMatchPriority::getDi, PrcRuleMatchPriority::getPriorityOrder);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcRuleMatchPriority::getDi, upper(di));
        }
        return ruleMatchPriorityMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRuleMatchPriority saveMatchPriority(Long id, PricingSpecialDtos.RuleMatchPrioritySaveRequest request) {
        PrcRuleMatchPriority entity = id != null
                ? requireEntity(ruleMatchPriorityMapper.selectById(id), "匹配优先级规则") : new PrcRuleMatchPriority();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setRuleCode(upper(request.getRuleCode()));
        entity.setRuleName(request.getRuleName().trim());
        entity.setDi(upper(request.getDi()));
        entity.setPolicyType(upper(request.getPolicyType()));
        entity.setPriorityOrder(request.getPriorityOrder());
        entity.setAgmRuleMode(upper(request.getAgmRuleMode()));
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            ruleMatchPriorityMapper.updateById(entity);
        } else {
            ruleMatchPriorityMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMatchPriority(Long id) {
        requireEntity(ruleMatchPriorityMapper.selectById(id), "匹配优先级规则");
        ruleMatchPriorityMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcRuleBottomMatch> listBottomMatches(String di) {
        LambdaQueryWrapper<PrcRuleBottomMatch> wrapper = new LambdaQueryWrapper<PrcRuleBottomMatch>()
                .orderByAsc(PrcRuleBottomMatch::getDi, PrcRuleBottomMatch::getFallbackOrder);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcRuleBottomMatch::getDi, upper(di));
        }
        return ruleBottomMatchMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRuleBottomMatch saveBottomMatch(Long id, PricingSpecialDtos.RuleBottomMatchSaveRequest request) {
        PrcRuleBottomMatch entity = id != null
                ? requireEntity(ruleBottomMatchMapper.selectById(id), "兜底匹配规则") : new PrcRuleBottomMatch();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setRuleCode(upper(request.getRuleCode()));
        entity.setRuleName(request.getRuleName().trim());
        entity.setDi(upper(request.getDi()));
        entity.setSalesPolicyCode(upper(request.getSalesPolicyCode()));
        entity.setExclusionAgmTypes(optUpper(request.getExclusionAgmTypes()));
        entity.setFallbackOrder(request.getFallbackOrder());
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            ruleBottomMatchMapper.updateById(entity);
        } else {
            ruleBottomMatchMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteBottomMatch(Long id) {
        requireEntity(ruleBottomMatchMapper.selectById(id), "兜底匹配规则");
        ruleBottomMatchMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcRuleTactExtra> listTactExtraRules(String di) {
        LambdaQueryWrapper<PrcRuleTactExtra> wrapper = new LambdaQueryWrapper<PrcRuleTactExtra>()
                .orderByAsc(PrcRuleTactExtra::getDi, PrcRuleTactExtra::getRuleCode);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcRuleTactExtra::getDi, upper(di));
        }
        return ruleTactExtraMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRuleTactExtra saveTactExtraRule(Long id, PricingSpecialDtos.RuleTactExtraSaveRequest request) {
        PrcRuleTactExtra entity = id != null
                ? requireEntity(ruleTactExtraMapper.selectById(id), "TACT杂费排除规则") : new PrcRuleTactExtra();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setRuleCode(upper(request.getRuleCode()));
        entity.setDi(upper(request.getDi()));
        entity.setOrigin(optUpper(request.getOrigin()));
        entity.setDest(optUpper(request.getDest()));
        entity.setCarrierCode(optUpper(request.getCarrierCode()));
        entity.setExcludedExtraCodes(upper(request.getExcludedExtraCodes()));
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            ruleTactExtraMapper.updateById(entity);
        } else {
            ruleTactExtraMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTactExtraRule(Long id) {
        requireEntity(ruleTactExtraMapper.selectById(id), "TACT杂费排除规则");
        ruleTactExtraMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcRuleLinkage> listLinkageRules(String di) {
        LambdaQueryWrapper<PrcRuleLinkage> wrapper = new LambdaQueryWrapper<PrcRuleLinkage>()
                .orderByAsc(PrcRuleLinkage::getDi, PrcRuleLinkage::getRuleCode);
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcRuleLinkage::getDi, upper(di));
        }
        return ruleLinkageMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRuleLinkage saveLinkageRule(Long id, PricingSpecialDtos.RuleLinkageSaveRequest request) {
        PrcRuleLinkage entity = id != null
                ? requireEntity(ruleLinkageMapper.selectById(id), "多线联动规则") : new PrcRuleLinkage();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setRuleCode(upper(request.getRuleCode()));
        entity.setRuleName(request.getRuleName().trim());
        entity.setDi(upper(request.getDi()));
        entity.setMainOrigin(upper(request.getMainOrigin()));
        entity.setMainDest(upper(request.getMainDest()));
        entity.setAddonOrigin(upper(request.getAddonOrigin()));
        entity.setAddonDest(upper(request.getAddonDest()));
        entity.setLinkageMode(upper(request.getLinkageMode()));
        entity.setDiscountRate(request.getDiscountRate().setScale(4, RoundingMode.HALF_UP));
        entity.setStatus(upper(request.getStatus()));
        entity.setRemark(request.getRemark());
        if (id != null) {
            ruleLinkageMapper.updateById(entity);
        } else {
            ruleLinkageMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteLinkageRule(Long id) {
        requireEntity(ruleLinkageMapper.selectById(id), "多线联动规则");
        ruleLinkageMapper.deleteById(id);
    }

    private void validateDateWindow(LocalDate eff, LocalDate exp) {
        if (eff != null && exp != null && exp.isBefore(eff)) {
            throw new BusinessException(400, "失效日期不能早于生效日期");
        }
    }

    private <T> T requireEntity(T entity, String label) {
        if (entity == null) {
            throw new BusinessException(404, label + "不存在");
        }
        return entity;
    }

    private BigDecimal scale4(BigDecimal v) {
        return v != null ? v.setScale(4, RoundingMode.HALF_UP) : null;
    }

    private String upper(String v) {
        return v.trim().toUpperCase(Locale.ROOT);
    }

    private String optUpper(String v) {
        return StringUtils.hasText(v) ? upper(v) : null;
    }
}
