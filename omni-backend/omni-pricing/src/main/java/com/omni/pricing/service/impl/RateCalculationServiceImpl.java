package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcRateTariff;
import com.omni.pricing.mapper.PrcRateTariffMapper;
import com.omni.pricing.service.RateCalculationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 阶梯运价试算引擎与可售政策匹配服务实现。
 * <p>
 * 规则：
 * <ul>
 *     <li>计费重：{@code max(grossWeight, volume / 0.006)}，若显式 {@code chargeWeight} 更大则取其大值；</li>
 *     <li>阶梯匹配重量：取 {@code max(billableWeight, addUpWeight)} 匹配 {@code M/N/Q45/Q100/Q300/Q500/Q1000}；</li>
 *     <li>优先级：代理协议价（agentSixCode） &gt; 大客户专享价（vipCode） &gt; 公开价，同优先级取单价最低；</li>
 *     <li>总费用：{@code max(minCharge, billableWeight * unitPrice)}，多航段按里程权重分摊并由末段吸收舍入尾差。</li>
 * </ul>
 * </p>
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class RateCalculationServiceImpl implements RateCalculationService {

    /** 体积重换算系数（1m3 = 166.6667kg => 0.006 m3/kg） */
    private static final BigDecimal VOLUME_RATIO = new BigDecimal("0.006");

    private final PrcRateTariffMapper tariffMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcRateTariff> pageTariffs(int pageNum, int pageSize, String origin, String dest,
                                                 String salesPolicyCode, String agentSixCode) {
        LambdaQueryWrapper<PrcRateTariff> wrapper = new LambdaQueryWrapper<PrcRateTariff>()
                .orderByAsc(PrcRateTariff::getOrigin, PrcRateTariff::getDest,
                        PrcRateTariff::getSalesPolicyCode, PrcRateTariff::getMinWeight);
        if (StringUtils.hasText(origin)) {
            wrapper.eq(PrcRateTariff::getOrigin, upper(origin));
        }
        if (StringUtils.hasText(dest)) {
            wrapper.eq(PrcRateTariff::getDest, upper(dest));
        }
        if (StringUtils.hasText(salesPolicyCode)) {
            wrapper.eq(PrcRateTariff::getSalesPolicyCode, upper(salesPolicyCode));
        }
        if (StringUtils.hasText(agentSixCode)) {
            wrapper.eq(PrcRateTariff::getAgentSixCode, upper(agentSixCode));
        }
        Page<PrcRateTariff> page = tariffMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRateTariff saveTariff(Long id, PricingDtos.RateTariffSaveRequest request) {
        String code = upper(request.getTariffCode());
        Long dup = tariffMapper.selectCount(new LambdaQueryWrapper<PrcRateTariff>()
                .eq(PrcRateTariff::getTariffCode, code)
                .ne(id != null, PrcRateTariff::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "运价编码已存在: " + code);
        }
        if (request.getMaxWeight() != null && request.getMaxWeight().compareTo(request.getMinWeight()) < 0) {
            throw new BusinessException(400, "最大重量不能小于最小重量");
        }

        PrcRateTariff entity;
        if (id != null) {
            entity = tariffMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "阶梯运价记录不存在");
            }
        } else {
            entity = new PrcRateTariff();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setTariffCode(code);
        entity.setSalesPolicyCode(upper(request.getSalesPolicyCode()));
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setAgentSixCode(StringUtils.hasText(request.getAgentSixCode()) ? upper(request.getAgentSixCode()) : null);
        entity.setVipCode(StringUtils.hasText(request.getVipCode()) ? upper(request.getVipCode()) : null);
        entity.setProductCode(StringUtils.hasText(request.getProductCode()) ? upper(request.getProductCode()) : null);
        entity.setCommodityCode(StringUtils.hasText(request.getCommodityCode()) ? upper(request.getCommodityCode()) : null);
        entity.setSplCode(StringUtils.hasText(request.getSplCode()) ? upper(request.getSplCode()) : null);
        entity.setDi(upper(request.getDi()));
        entity.setWeightBreakCode(upper(request.getWeightBreakCode()));
        entity.setMinWeight(request.getMinWeight().setScale(3, RoundingMode.HALF_UP));
        entity.setMaxWeight(request.getMaxWeight() != null ? request.getMaxWeight().setScale(3, RoundingMode.HALF_UP) : null);
        entity.setUnitPrice(request.getUnitPrice().setScale(4, RoundingMode.HALF_UP));
        entity.setMinCharge(request.getMinCharge() != null
                ? request.getMinCharge().setScale(4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP));
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "NORMAL");
        if (id != null) {
            tariffMapper.updateById(entity);
        } else {
            tariffMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTariff(Long id) {
        if (tariffMapper.selectById(id) == null) {
            throw new BusinessException(404, "阶梯运价记录不存在");
        }
        tariffMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PricingDtos.RateCalcResult calculateRate(PricingDtos.RateCalcQuery query) {
        LocalDate targetDate = query.getFlightDate() != null ? query.getFlightDate() : LocalDate.now();
        BigDecimal billableWeight = computeBillableWeight(query.getGrossWeight(), query.getVolume(), query.getChargeWeight());
        BigDecimal tierWeight = query.getAddUpWeight() != null && query.getAddUpWeight().compareTo(billableWeight) > 0
                ? query.getAddUpWeight() : billableWeight;

        List<PrcRateTariff> candidates = tariffMapper.selectList(new LambdaQueryWrapper<PrcRateTariff>()
                .eq(PrcRateTariff::getOrigin, upper(query.getOrigin()))
                .eq(PrcRateTariff::getDest, upper(query.getDest()))
                .eq(PrcRateTariff::getDi, upper(query.getDi()))
                .eq(PrcRateTariff::getStatus, "NORMAL")
                .eq(StringUtils.hasText(query.getSalesPolicyCode()), PrcRateTariff::getSalesPolicyCode,
                        StringUtils.hasText(query.getSalesPolicyCode()) ? upper(query.getSalesPolicyCode()) : null)
                .le(PrcRateTariff::getEffectiveDate, targetDate)
                .and(w -> w.isNull(PrcRateTariff::getExpireDate).or().ge(PrcRateTariff::getExpireDate, targetDate)));

        List<PrcRateTariff> matched = candidates.stream()
                .filter(t -> matchesScope(t, query.getAgentSixCode(), query.getVipCode(),
                        query.getProductCode(), query.getCommodityCode(), query.getSplCode()))
                .filter(t -> matchesWeightTier(t, tierWeight))
                .sorted(Comparator
                        .comparingInt((PrcRateTariff t) -> priorityRank(t, query.getAgentSixCode(), query.getVipCode()))
                        .thenComparing(PrcRateTariff::getUnitPrice))
                .toList();

        if (matched.isEmpty()) {
            return new PricingDtos.RateCalcResult(
                    false, null, query.getSalesPolicyCode(), null,
                    billableWeight.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                    null, null, "CNY", List.of(), "未命中有效阶梯运价");
        }

        PrcRateTariff best = matched.getFirst();
        BigDecimal rawCharge = billableWeight.multiply(best.getUnitPrice()).setScale(4, RoundingMode.HALF_UP);
        BigDecimal minCharge = best.getMinCharge() != null ? best.getMinCharge().setScale(4, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        BigDecimal totalCharge = rawCharge.compareTo(minCharge) < 0 ? minCharge : rawCharge;
        BigDecimal effectiveUnitPrice = billableWeight.compareTo(BigDecimal.ZERO) > 0
                ? totalCharge.divide(billableWeight, 4, RoundingMode.HALF_UP)
                : best.getUnitPrice().setScale(4, RoundingMode.HALF_UP);

        List<PricingDtos.SegmentCostInfo> costSegments = splitAcrossSegments(
                query, billableWeight, best.getUnitPrice(), totalCharge);

        return new PricingDtos.RateCalcResult(
                true,
                best.getTariffCode(),
                best.getSalesPolicyCode(),
                best.getWeightBreakCode(),
                billableWeight.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                effectiveUnitPrice.toPlainString(),
                totalCharge.toPlainString(),
                best.getCurrencyCode(),
                costSegments,
                "运价试算成功");
    }

    /** {@inheritDoc} */
    @Override
    public List<String> matchSalesPolicies(PricingDtos.SalesPolicyMatchQuery query) {
        LocalDate targetDate = query.getFlightDate() != null ? query.getFlightDate() : LocalDate.now();
        List<PrcRateTariff> candidates = tariffMapper.selectList(new LambdaQueryWrapper<PrcRateTariff>()
                .eq(PrcRateTariff::getOrigin, upper(query.getOrigin()))
                .eq(PrcRateTariff::getDest, upper(query.getDest()))
                .eq(PrcRateTariff::getDi, upper(query.getDi()))
                .eq(PrcRateTariff::getStatus, "NORMAL")
                .le(PrcRateTariff::getEffectiveDate, targetDate)
                .and(w -> w.isNull(PrcRateTariff::getExpireDate).or().ge(PrcRateTariff::getExpireDate, targetDate)));

        return candidates.stream()
                .filter(t -> matchesScope(t, query.getAgentSixCode(), query.getVipCode(),
                        query.getProductCode(), null, null))
                .map(PrcRateTariff::getSalesPolicyCode)
                .distinct()
                .sorted()
                .toList();
    }

    private BigDecimal computeBillableWeight(BigDecimal grossWeight, BigDecimal volume, BigDecimal chargeWeight) {
        BigDecimal gross = grossWeight != null ? grossWeight : BigDecimal.ZERO;
        BigDecimal volWeight = (volume != null && volume.compareTo(BigDecimal.ZERO) > 0)
                ? volume.divide(VOLUME_RATIO, 3, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        BigDecimal calc = gross.compareTo(volWeight) >= 0 ? gross : volWeight;
        if (chargeWeight != null && chargeWeight.compareTo(calc) > 0) {
            calc = chargeWeight;
        }
        return calc.setScale(3, RoundingMode.HALF_UP);
    }

    private boolean matchesScope(PrcRateTariff t, String agentSix, String vipCode,
                                 String productCode, String commodityCode, String splCode) {
        if (StringUtils.hasText(t.getAgentSixCode()) && !t.getAgentSixCode().equalsIgnoreCase(agentSix)) {
            return false;
        }
        if (StringUtils.hasText(t.getVipCode()) && !t.getVipCode().equalsIgnoreCase(vipCode)) {
            return false;
        }
        if (StringUtils.hasText(t.getProductCode()) && StringUtils.hasText(productCode)
                && !t.getProductCode().equalsIgnoreCase(productCode)) {
            return false;
        }
        if (StringUtils.hasText(t.getCommodityCode()) && !t.getCommodityCode().equalsIgnoreCase(commodityCode)) {
            return false;
        }
        return !StringUtils.hasText(t.getSplCode()) || t.getSplCode().equalsIgnoreCase(splCode);
    }

    private boolean matchesWeightTier(PrcRateTariff t, BigDecimal tierWeight) {
        if (t.getMinWeight() != null && tierWeight.compareTo(t.getMinWeight()) < 0) {
            return false;
        }
        return t.getMaxWeight() == null || tierWeight.compareTo(t.getMaxWeight()) <= 0;
    }

    private int priorityRank(PrcRateTariff t, String agentSix, String vipCode) {
        if (StringUtils.hasText(t.getAgentSixCode()) && t.getAgentSixCode().equalsIgnoreCase(agentSix)) {
            return 1;
        }
        if (StringUtils.hasText(t.getVipCode()) && t.getVipCode().equalsIgnoreCase(vipCode)) {
            return 2;
        }
        return 3;
    }

    private List<PricingDtos.SegmentCostInfo> splitAcrossSegments(PricingDtos.RateCalcQuery query,
                                                                  BigDecimal billableWeight,
                                                                  BigDecimal baseUnitPrice,
                                                                  BigDecimal totalCharge) {
        List<PricingDtos.SegmentShareInput> segs = query.getSegments();
        if (segs == null || segs.isEmpty()) {
            BigDecimal segPrice = billableWeight.compareTo(BigDecimal.ZERO) > 0
                    ? totalCharge.divide(billableWeight, 4, RoundingMode.HALF_UP) : baseUnitPrice;
            return List.of(new PricingDtos.SegmentCostInfo(
                    null, upper(query.getOrigin()), upper(query.getDest()),
                    "1.0000", segPrice.toPlainString(), totalCharge.toPlainString()));
        }
        int totalWeight = segs.stream()
                .mapToInt(s -> s.getDistanceWeight() != null && s.getDistanceWeight() > 0 ? s.getDistanceWeight() : 1)
                .sum();
        List<PricingDtos.SegmentCostInfo> result = new ArrayList<>(segs.size());
        BigDecimal allocatedFee = BigDecimal.ZERO;
        BigDecimal allocatedShare = BigDecimal.ZERO;

        for (int i = 0; i < segs.size(); i++) {
            PricingDtos.SegmentShareInput seg = segs.get(i);
            int w = seg.getDistanceWeight() != null && seg.getDistanceWeight() > 0 ? seg.getDistanceWeight() : 1;
            BigDecimal shareRate;
            BigDecimal segFee;
            if (i == segs.size() - 1) {
                shareRate = BigDecimal.ONE.subtract(allocatedShare).setScale(4, RoundingMode.HALF_UP);
                segFee = totalCharge.subtract(allocatedFee).setScale(4, RoundingMode.HALF_UP);
            } else {
                shareRate = BigDecimal.valueOf(w).divide(BigDecimal.valueOf(totalWeight), 4, RoundingMode.HALF_UP);
                segFee = totalCharge.multiply(shareRate).setScale(4, RoundingMode.HALF_UP);
                allocatedShare = allocatedShare.add(shareRate);
                allocatedFee = allocatedFee.add(segFee);
            }
            BigDecimal segPrice = billableWeight.compareTo(BigDecimal.ZERO) > 0
                    ? segFee.divide(billableWeight, 4, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
            result.add(new PricingDtos.SegmentCostInfo(
                    seg.getSegmentId(), upper(seg.getDepAirportCode()), upper(seg.getArrAirportCode()),
                    shareRate.toPlainString(), segPrice.toPlainString(), segFee.toPlainString()));
        }
        return result;
    }

    private String upper(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
