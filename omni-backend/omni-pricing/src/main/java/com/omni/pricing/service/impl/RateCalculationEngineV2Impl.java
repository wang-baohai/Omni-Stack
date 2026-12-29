package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.cache.PricingTwoLevelCache;
import com.omni.pricing.domain.ExtraChargeCalculator;
import com.omni.pricing.domain.FlightSegmentSplitter;
import com.omni.pricing.domain.IncomePreallocationKeeper;
import com.omni.pricing.domain.PricingFormulaCalculator;
import com.omni.pricing.domain.RateFilterLogger;
import com.omni.pricing.domain.TactRateSortUtil;
import com.omni.pricing.dto.PricingCalcV2Dtos;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAwbAdditionalFee;
import com.omni.pricing.entity.PrcAwbAdjustRate;
import com.omni.pricing.entity.PrcExtraChargeRate;
import com.omni.pricing.entity.PrcFreightCalcLog;
import com.omni.pricing.entity.PrcRateAbnormal;
import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import com.omni.pricing.entity.PrcRuleBottomMatch;
import com.omni.pricing.entity.PrcRuleLinkage;
import com.omni.pricing.entity.PrcRuleMatchPriority;
import com.omni.pricing.entity.PrcRuleTactExtra;
import com.omni.pricing.entity.PrcSpecialCargoRate;
import com.omni.pricing.entity.PrcTactRate;
import com.omni.pricing.mapper.PrcAwbAdditionalFeeMapper;
import com.omni.pricing.mapper.PrcAwbAdjustRateMapper;
import com.omni.pricing.mapper.PrcExtraChargeRateMapper;
import com.omni.pricing.mapper.PrcFreightCalcLogMapper;
import com.omni.pricing.mapper.PrcRateAbnormalMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.mapper.PrcRuleBottomMatchMapper;
import com.omni.pricing.mapper.PrcRuleLinkageMapper;
import com.omni.pricing.mapper.PrcRuleMatchPriorityMapper;
import com.omni.pricing.mapper.PrcRuleTactExtraMapper;
import com.omni.pricing.mapper.PrcSpecialCargoRateMapper;
import com.omni.pricing.mapper.PrcTactRateMapper;
import com.omni.pricing.service.AreaPrecisionService;
import com.omni.pricing.service.CurrencyExchangeService;
import com.omni.pricing.service.FaceChargeSwitchService;
import com.omni.pricing.service.RateCalculationEngineV2;
import com.omni.pricing.service.RateCalculationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 新一代核心算价引擎 v2 实现。
 * <p>
 * 完整执行 6 步短路链（FOC → 000 SPA_PRE → ADJUST → AGREEMENT 9 步过滤+可配置优先级链+特货就高分叉+优选阻断+多段 Add-on → TACT 期次/本外航/特货 S 级 → LEGACY_TARIFF 平滑回退），
 * 并集成杂费/服务费、TACT 佣金三条件守卫、国内票面价动态开关、30 天三跳汇率、区域精度、零漂移分摊、结构化追踪落盘与异常自愈队列。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RateCalculationEngineV2Impl implements RateCalculationEngineV2 {

    private static final BigDecimal VOLUME_RATIO = new BigDecimal("0.006");
    private static final TypeReference<List<PrcRatePublished>> PUBLISHED_LIST_TYPE = new TypeReference<>() {
    };
    private static final TypeReference<List<PrcTactRate>> TACT_LIST_TYPE = new TypeReference<>() {
    };

    private final PrcAwbAdjustRateMapper awbAdjustMapper;
    private final PrcAwbAdditionalFeeMapper additionalFeeMapper;
    private final PrcRatePublishedMapper publishedMapper;
    private final PrcRatePublishedPriceMapper publishedPriceMapper;
    private final PrcTactRateMapper tactMapper;
    private final PrcSpecialCargoRateMapper specialCargoMapper;
    private final PrcExtraChargeRateMapper extraChargeMapper;
    private final PrcRuleTactExtraMapper ruleTactExtraMapper;
    private final PrcRuleMatchPriorityMapper ruleMatchPriorityMapper;
    private final PrcRuleBottomMatchMapper ruleBottomMatchMapper;
    private final PrcRuleLinkageMapper ruleLinkageMapper;
    private final PrcFreightCalcLogMapper calcLogMapper;
    private final PrcRateAbnormalMapper abnormalMapper;
    private final CurrencyExchangeService currencyExchangeService;
    private final AreaPrecisionService areaPrecisionService;
    private final FaceChargeSwitchService faceChargeSwitchService;
    private final PricingTwoLevelCache twoLevelCache;
    private final RateCalculationService legacyRateCalculationService;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    public PricingCalcV2Dtos.RateCalcV2Result calculate(PricingCalcV2Dtos.RateCalcV2Request req) {
        long startNs = System.nanoTime();
        String traceId = "TRC-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT);
        RateFilterLogger logger = new RateFilterLogger();

        String di = upper(req.getDi());
        String origin = upper(req.getOrigin());
        String dest = upper(req.getDest());
        LocalDate flightDate = req.getFlightDate() != null ? req.getFlightDate() : LocalDate.now();
        String areaCode = StringUtils.hasText(req.getAreaCode()) ? upper(req.getAreaCode()) : "CN";
        String targetCurrency = StringUtils.hasText(req.getTargetCurrency()) ? upper(req.getTargetCurrency()) : "CNY";
        BigDecimal volumeWeight = computeVolumeWeight(req.getVolume());
        BigDecimal billableWeight = computeBillableWeight(req.getGrossWeight(), volumeWeight, req.getChargeWeight());
        BigDecimal tierWeight = (req.getAddUpWeight() != null && req.getAddUpWeight().compareTo(billableWeight) > 0)
                ? req.getAddUpWeight() : billableWeight;

        logger.log("INIT", "START", String.format("di=%s, od=%s-%s, date=%s, cw=%s, tw=%s, agent=%s, spl=%s",
                di, origin, dest, flightDate, billableWeight, tierWeight, req.getAgentSixCode(), req.getSplCodes()));

        // Step 1: FOC 免运单短路
        if (Boolean.TRUE.equals(req.getFocFlag())) {
            logger.log("STEP1_FOC", "SHORT_CIRCUIT", "免运单 FOC 直接返回 0 运费");
            return finalizeSuccess(req, traceId, "FOC", null, "FOC", "FOC", "FOC", "FOC", "FOC",
                    billableWeight, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "CNY", targetCurrency,
                    areaCode, flightDate, false, Set.of(), false, List.of(), logger, startNs, "命中FOC免运单短路");
        }

        // Step 2: 000 前缀 SPA_PRE 短路
        if ("000".equals(req.getAwbPrefix())) {
            BigDecimal face = req.getInvoiceWeightCharge() != null ? req.getInvoiceWeightCharge() : BigDecimal.ZERO;
            BigDecimal unit = billableWeight.compareTo(BigDecimal.ZERO) > 0
                    ? face.divide(billableWeight, 4, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            logger.log("STEP2_SPA_PRE", "SHORT_CIRCUIT", "000前缀运单直接取票面价=" + face.toPlainString());
            return finalizeSuccess(req, traceId, "SPA_PRE", null, "000-SPA_PRE", "SPA_PRE", "SPA_PRE", "N", "FACE",
                    billableWeight, unit, face, BigDecimal.ZERO, targetCurrency, targetCurrency,
                    areaCode, flightDate, false, Set.of(), false, List.of(), logger, startNs, "命中000前缀SPA_PRE短路");
        }

        // Step 3: 运单级调整 ADJUST (ZQ/ZH/SPAZQ/SPAZH)
        if (StringUtils.hasText(req.getAwbPrefix()) && StringUtils.hasText(req.getAwbNo())) {
            PrcAwbAdjustRate adj = awbAdjustMapper.selectOne(new LambdaQueryWrapper<PrcAwbAdjustRate>()
                    .eq(PrcAwbAdjustRate::getAwbPrefix, req.getAwbPrefix().trim())
                    .eq(PrcAwbAdjustRate::getAwbNo, req.getAwbNo().trim())
                    .in(PrcAwbAdjustRate::getStatus, List.of("APPROVED", "PUBLISHED"))
                    .orderByDesc(PrcAwbAdjustRate::getId)
                    .last("LIMIT 1"));
            if (adj != null) {
                BigDecimal effWeight = billableWeight;
                if (adj.getBulkyRate() != null && adj.getBulkyRate().compareTo(BigDecimal.ZERO) > 0
                        && req.getVolume() != null && req.getVolume().compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal bulkyVolW = req.getVolume().multiply(adj.getBulkyRate()).setScale(3, RoundingMode.HALF_UP);
                    effWeight = req.getGrossWeight() != null && req.getGrossWeight().compareTo(bulkyVolW) > 0
                            ? req.getGrossWeight() : bulkyVolW;
                }
                BigDecimal freight = adj.getAdjustedCharge() != null
                        ? adj.getAdjustedCharge()
                        : effWeight.multiply(adj.getAdjustedUnitPrice()).setScale(4, RoundingMode.HALF_UP);
                BigDecimal unit = adj.getAdjustedUnitPrice() != null
                        ? adj.getAdjustedUnitPrice()
                        : (effWeight.compareTo(BigDecimal.ZERO) > 0
                        ? freight.divide(effWeight, 4, RoundingMode.HALF_UP) : BigDecimal.ZERO);
                logger.log("STEP3_ADJUST", "SHORT_CIRCUIT",
                        "命中运单调整单 " + adj.getAdjustNo() + " (" + adj.getAdjustType() + "), freight=" + freight);
                return finalizeSuccess(req, traceId, "ADJUST_" + adj.getAdjustType(), adj.getId(), adj.getAdjustNo(),
                        adj.getAdjustType(), "ADJUST", "Q", adj.getAdjustType(), effWeight, unit, freight,
                        BigDecimal.ZERO, adj.getCurrencyCode(), targetCurrency, areaCode, flightDate,
                        adj.getIsAllIn() != null && adj.getIsAllIn() == 1, Set.of(), false, List.of(),
                        logger, startNs, "命中运单级调整 " + adj.getAdjustNo());
            }
        }

        // 多航段 Add-on 拆分
        List<PrcRuleLinkage> linkageRules = ruleLinkageMapper.selectList(
                new LambdaQueryWrapper<PrcRuleLinkage>()
                        .eq(PrcRuleLinkage::getDi, di)
                        .eq(PrcRuleLinkage::getStatus, "ACTIVE"));
        List<FlightSegmentSplitter.LegSpec> rawLegs = req.getSegments() == null ? List.of()
                : req.getSegments().stream()
                .map(s -> new FlightSegmentSplitter.LegSpec(s.getDepAirportCode(), s.getArrAirportCode(),
                        s.getDistanceWeight() != null ? s.getDistanceWeight() : 1, false, BigDecimal.ONE))
                .toList();
        FlightSegmentSplitter.SplitPlan splitPlan = FlightSegmentSplitter.split(origin, dest, rawLegs, linkageRules);
        String mainOrigin = splitPlan.mainLeg().origin();
        String mainDest = splitPlan.mainLeg().dest();
        if (!splitPlan.addonLegs().isEmpty()) {
            logger.log("SEGMENT_SPLIT", "MULTI_LEG",
                    "主段=" + mainOrigin + "-" + mainDest + ", Add-on段数=" + splitPlan.addonLegs().size());
        }

        // Step 5: 已发布 3 表读模型协议匹配（9 步过滤 + 优先级链 + ZDTH 特货就高分叉 + OptimalFlag 优选阻断）
        MatchCandidate bestAgreement = matchPublishedAgreement(req, di, mainOrigin, mainDest, flightDate,
                billableWeight, tierWeight, logger);
        if (bestAgreement != null) {
            BigDecimal addonCharge = computeAddonLegsCharge(req, splitPlan.addonLegs(), di, flightDate, billableWeight, logger);
            return finalizeSuccess(req, traceId, "AGREEMENT", bestAgreement.row.getAgreementId(),
                    bestAgreement.row.getAgreementNo(), bestAgreement.row.getSalesPolicyCode(),
                    bestAgreement.row.getPricingMeth(), "Q", bestAgreement.formula.breakCode(),
                    billableWeight, bestAgreement.formula.unitPrice(), bestAgreement.formula.freightCharge(),
                    addonCharge, bestAgreement.row.getCurrencyCode(), targetCurrency, areaCode, flightDate,
                    bestAgreement.row.getIsAllIn() != null && bestAgreement.row.getIsAllIn() == 1,
                    parseAllowedExtras(bestAgreement.row.getAllowedExtraCodes()), false, splitPlan.addonLegs(),
                    logger, startNs, bestAgreement.formula.note());
        }

        // Step 4 & Step 6: TACT 公布运价兜底（含国际 PERIOD 过滤、本航司 TACT_N → 外航最高价 TACT_O、特货 S 级倍率）
        PrcSpecialCargoRate splRate = resolveBestSpecialCargoRate(di, mainOrigin, mainDest, req.getCarrierCode(),
                req.getSplCodes(), flightDate);
        List<PrcTactRate> tactCandidates = loadTactCandidates(di, mainOrigin, mainDest, flightDate);
        PricingSpecialDtos.TactCalcResult tactResult = TactRateSortUtil.evaluateTact(
                tactCandidates, di, req.getCarrierCode(), req.getCargoCode(), req.getParentCargoCode(),
                billableWeight, splRate);
        if (tactResult.matched()) {
            logger.log("STEP6_TACT", "HIT",
                    String.format("bucket=%s, period=%s, class=%s, price=%s, charge=%s",
                            tactResult.sourceBucket(), tactResult.period(), tactResult.actualRateClass(),
                            tactResult.unitPrice(), tactResult.totalCharge()));
            BigDecimal addonCharge = computeAddonLegsCharge(req, splitPlan.addonLegs(), di, flightDate, billableWeight, logger);
            return finalizeSuccess(req, traceId, tactResult.sourceBucket(), tactResult.tactRateId(),
                    "TACT-" + tactResult.period(), "TACT", "TACT", tactResult.actualRateClass(),
                    tactResult.appliedWeightBreak(), billableWeight, tactResult.unitPrice(), tactResult.totalCharge(),
                    addonCharge, tactResult.currencyCode(), targetCurrency, areaCode, flightDate,
                    false, Set.of(), true, splitPlan.addonLegs(), logger, startNs, tactResult.note());
        }
        logger.log("STEP6_TACT", "MISS", tactResult.note());

        // 平滑向后兼容：回退至旧版 prc_rate_tariff
        PricingDtos.RateCalcQuery legacyQuery = new PricingDtos.RateCalcQuery();
        legacyQuery.setOrigin(origin);
        legacyQuery.setDest(dest);
        legacyQuery.setDi(di);
        legacyQuery.setSalesPolicyCode(req.getSalesPolicyCode());
        legacyQuery.setAgentSixCode(req.getAgentSixCode());
        legacyQuery.setVipCode(req.getVipCode());
        legacyQuery.setProductCode(req.getProductCode());
        legacyQuery.setCommodityCode(req.getCargoCode());
        legacyQuery.setSplCode(firstSplCode(req.getSplCodes()));
        legacyQuery.setFlightDate(flightDate);
        legacyQuery.setGrossWeight(req.getGrossWeight());
        legacyQuery.setVolume(req.getVolume());
        legacyQuery.setChargeWeight(billableWeight);
        legacyQuery.setAddUpWeight(req.getAddUpWeight());
        PricingDtos.RateCalcResult legacyRes = legacyRateCalculationService.calculateRate(legacyQuery);
        if (legacyRes != null && legacyRes.hasValidRate()) {
            logger.log("LEGACY_TARIFF", "HIT", "回退命中旧阶梯运价 " + legacyRes.tariffCode());
            return finalizeSuccess(req, traceId, "LEGACY_TARIFF", null, legacyRes.tariffCode(),
                    legacyRes.salesPolicyCode(), "WEIGHTLEVEL", "Q", legacyRes.weightBreakCode(),
                    billableWeight, new BigDecimal(legacyRes.unitPrice()), new BigDecimal(legacyRes.totalCharge()),
                    BigDecimal.ZERO, legacyRes.currencyCode(), targetCurrency, areaCode, flightDate,
                    false, Set.of(), false, List.of(), logger, startNs, "回退命中旧阶梯运价");
        }

        // 全部未命中 → 记录 NO_RATE 异常入队
        logger.log("RESULT", "NO_RATE", "全部匹配链未命中有效运价");
        return recordFailure(req, traceId, "NO_RATE", "未命中有效运价协议、TACT或旧阶梯运价",
                billableWeight, targetCurrency, logger, startNs);
    }

    private record MatchCandidate(
            PrcRatePublished row,
            PricingFormulaCalculator.FormulaResult formula,
            int priorityOrder,
            int agmSpecificityRank) {
    }

    private MatchCandidate matchPublishedAgreement(PricingCalcV2Dtos.RateCalcV2Request req,
                                                   String di,
                                                   String origin,
                                                   String dest,
                                                   LocalDate flightDate,
                                                   BigDecimal billableWeight,
                                                   BigDecimal tierWeight,
                                                   RateFilterLogger logger) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String cacheKey = "prc:pub:" + tenantId + ":" + di + ":" + origin + ":" + dest;
        List<PrcRatePublished> allActive = twoLevelCache.getOrLoad(cacheKey, PUBLISHED_LIST_TYPE, () ->
                publishedMapper.selectList(new LambdaQueryWrapper<PrcRatePublished>()
                        .eq(PrcRatePublished::getDi, di)
                        .eq(PrcRatePublished::getOrigin, origin)
                        .eq(PrcRatePublished::getDest, dest)
                        .eq(PrcRatePublished::getStatus, "ACTIVE")));
        if (allActive == null || allActive.isEmpty()) {
            logger.log("STEP5_AGREEMENT", "EMPTY", "该航线无已发布读模型行");
            return null;
        }

        // 9 步属性过滤（有效期、政策、代理、大客户、产品、航班号、品名、特货含 N[...] 排除、板型）
        List<String> reqSpls = splitSplCodes(req.getSplCodes());
        List<PrcRatePublished> filtered = new ArrayList<>();
        for (PrcRatePublished row : allActive) {
            if (!matchesNineStages(row, req, flightDate, reqSpls, logger)) {
                continue;
            }
            filtered.add(row);
        }
        if (filtered.isEmpty()) {
            logger.log("STEP5_AGREEMENT", "FILTERED_ALL", "9步过滤后无剩余协议候选");
            return null;
        }

        // 加载优先级配置与兜底互斥规则
        Map<String, Integer> priorityMap = ruleMatchPriorityMapper.selectList(
                        new LambdaQueryWrapper<PrcRuleMatchPriority>()
                                .eq(PrcRuleMatchPriority::getDi, di)
                                .eq(PrcRuleMatchPriority::getStatus, "ACTIVE"))
                .stream()
                .collect(Collectors.toMap(r -> upper(r.getPolicyType()), PrcRuleMatchPriority::getPriorityOrder, Math::min));
        Set<String> bottomExcludedMeths = ruleBottomMatchMapper.selectList(
                        new LambdaQueryWrapper<PrcRuleBottomMatch>()
                                .eq(PrcRuleBottomMatch::getDi, di)
                                .eq(PrcRuleBottomMatch::getStatus, "ACTIVE"))
                .stream()
                .filter(b -> StringUtils.hasText(b.getExclusionAgmTypes()))
                .flatMap(b -> Arrays.stream(b.getExclusionAgmTypes().split(",")))
                .map(this::upper)
                .collect(Collectors.toSet());

        // OptimalFlag 优选阻断：存在优选协议时屏蔽普通兜底协议
        boolean hasOptimal = filtered.stream().anyMatch(r -> r.getOptimalFlag() != null && r.getOptimalFlag() == 1);
        if (hasOptimal) {
            filtered = filtered.stream().filter(r -> r.getOptimalFlag() != null && r.getOptimalFlag() == 1).toList();
            logger.log("PRIORITY_OPTIMAL", "BLOCK_OTHERS", "存在优选阻断标记协议，保留候选数=" + filtered.size());
        }

        // 批量加载价格单元格
        List<Long> pubIds = filtered.stream().map(PrcRatePublished::getId).toList();
        Map<Long, List<PrcRatePublishedPrice>> priceMap = publishedPriceMapper.selectList(
                        new LambdaQueryWrapper<PrcRatePublishedPrice>()
                                .in(PrcRatePublishedPrice::getPublishedId, pubIds)
                                .orderByAsc(PrcRatePublishedPrice::getSortOrder))
                .stream().collect(Collectors.groupingBy(PrcRatePublishedPrice::getPublishedId));

        // 特货就高分叉（ZDTH）：多特货分别子会话算价，取最高总运费者
        if (reqSpls.size() > 1) {
            MatchCandidate highestSpl = null;
            for (String spl : reqSpls) {
                RateFilterLogger subLog = logger.fork("ZDTH-" + spl);
                List<PrcRatePublished> splRows = filtered.stream()
                        .filter(r -> spl.equalsIgnoreCase(r.getSplCode())).toList();
                MatchCandidate branch = pickBestCandidate(splRows, priceMap, priorityMap, bottomExcludedMeths,
                        req, billableWeight, tierWeight, subLog);
                logger.merge(subLog);
                if (branch != null && (highestSpl == null
                        || branch.formula.freightCharge().compareTo(highestSpl.formula.freightCharge()) > 0)) {
                    highestSpl = branch;
                }
            }
            if (highestSpl != null) {
                logger.log("PRIORITY_ZDTH", "MAX_FORK_WIN",
                        "多特货就高选中 " + highestSpl.row.getAgreementNo() + " charge=" + highestSpl.formula.freightCharge());
                return highestSpl;
            }
        }

        return pickBestCandidate(filtered, priceMap, priorityMap, bottomExcludedMeths,
                req, billableWeight, tierWeight, logger);
    }

    private MatchCandidate pickBestCandidate(List<PrcRatePublished> candidates,
                                             Map<Long, List<PrcRatePublishedPrice>> priceMap,
                                             Map<String, Integer> priorityMap,
                                             Set<String> bottomExcludedMeths,
                                             PricingCalcV2Dtos.RateCalcV2Request req,
                                             BigDecimal billableWeight,
                                             BigDecimal tierWeight,
                                             RateFilterLogger logger) {
        List<MatchCandidate> evaluated = new ArrayList<>();
        for (PrcRatePublished row : candidates) {
            if ("PUBLIC".equalsIgnoreCase(row.getSalesPolicyCode())
                    && bottomExcludedMeths.contains(upper(row.getPricingMeth()))
                    && candidates.size() > 1) {
                continue;
            }
            PricingFormulaCalculator.FormulaResult formula = PricingFormulaCalculator.evaluate(
                    row, priceMap.getOrDefault(row.getId(), List.of()),
                    billableWeight, tierWeight, req.getDensityCode(), req.getUldType(),
                    req.getUldCount() != null ? req.getUldCount() : 0);
            if (!formula.matched()) {
                logger.log("FORMULA", "SKIP", row.getAgreementNo() + ": " + formula.note());
                continue;
            }
            int prio = resolvePriorityOrder(row, priorityMap);
            int specRank = resolveAgmSpecificityRank(row); // AA(1) > AC(2) > CA(3) > CC(4)
            evaluated.add(new MatchCandidate(row, formula, prio, specRank));
        }
        if (evaluated.isEmpty()) {
            return null;
        }
        evaluated.sort(Comparator
                .comparingInt(MatchCandidate::priorityOrder)
                .thenComparingInt(MatchCandidate::agmSpecificityRank)
                .thenComparing(c -> c.row.getEffectiveDate(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(c -> c.row.getPublishTime(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(c -> c.formula.freightCharge()));
        MatchCandidate winner = evaluated.getFirst();
        logger.log("STEP5_AGREEMENT", "HIT",
                String.format("命中协议 %s (meth=%s, prio=%d, spec=%d, charge=%s)",
                        winner.row.getAgreementNo(), winner.row.getPricingMeth(),
                        winner.priorityOrder, winner.agmSpecificityRank, winner.formula.freightCharge()));
        return winner;
    }

    private boolean matchesNineStages(PrcRatePublished row,
                                      PricingCalcV2Dtos.RateCalcV2Request req,
                                      LocalDate flightDate,
                                      List<String> reqSpls,
                                      RateFilterLogger logger) {
        // 1. 有效期
        if ((row.getEffectiveDate() != null && flightDate.isBefore(row.getEffectiveDate()))
                || (row.getExpireDate() != null && flightDate.isAfter(row.getExpireDate()))) {
            return false;
        }
        // 2. 销售政策（请求指定时强匹配）
        if (StringUtils.hasText(req.getSalesPolicyCode())
                && !req.getSalesPolicyCode().equalsIgnoreCase(row.getSalesPolicyCode())) {
            return false;
        }
        // 3. 代理人（支持 N[AGT002] 排除语法）
        if (!matchesWithExclusion(row.getAgentSixCode(), req.getAgentSixCode())) {
            logger.log("FILTER_AGENT", "REJECT", row.getAgreementNo() + " agent=" + row.getAgentSixCode());
            return false;
        }
        // 4. 大客户 VIP
        if (!matchesWithExclusion(row.getVipCode(), req.getVipCode())) {
            return false;
        }
        // 5. 产品代码
        if (StringUtils.hasText(row.getProductCode()) && StringUtils.hasText(req.getProductCode())
                && !matchesWithExclusion(row.getProductCode(), req.getProductCode())) {
            return false;
        }
        // 6. 航班号
        if (!matchesWithExclusion(row.getFlightNo(), req.getFlightNo())) {
            return false;
        }
        // 7. 品名代码
        if (!matchesWithExclusion(row.getCargoCode(), req.getCargoCode())) {
            return false;
        }
        // 8. 特货代码（支持 N[PER,AVI] 排除语法）
        if (StringUtils.hasText(row.getSplCode())) {
            String ruleSpl = row.getSplCode().trim().toUpperCase(Locale.ROOT);
            if (ruleSpl.startsWith("N[") && ruleSpl.endsWith("]")) {
                Set<String> excluded = Arrays.stream(ruleSpl.substring(2, ruleSpl.length() - 1).split(","))
                        .map(String::trim).collect(Collectors.toSet());
                if (reqSpls.stream().anyMatch(excluded::contains)) {
                    logger.log("FILTER_SPL", "REJECT_EXCL", row.getAgreementNo() + " excludes " + ruleSpl);
                    return false;
                }
            } else if (!reqSpls.contains(ruleSpl)) {
                return false;
            }
        }
        // 9. 板箱类型
        return matchesWithExclusion(row.getUldType(), req.getUldType());
    }

    /** 通用属性匹配，支持 N[A,B] 排除语法 */
    public static boolean matchesWithExclusion(String ruleVal, String actualVal) {
        if (!StringUtils.hasText(ruleVal)) {
            return true;
        }
        String r = ruleVal.trim().toUpperCase(Locale.ROOT);
        String a = actualVal == null ? "" : actualVal.trim().toUpperCase(Locale.ROOT);
        if (r.startsWith("N[") && r.endsWith("]")) {
            Set<String> excluded = Arrays.stream(r.substring(2, r.length() - 1).split(","))
                    .map(String::trim).filter(StringUtils::hasText).collect(Collectors.toSet());
            return !excluded.contains(a);
        }
        return r.equals(a);
    }

    private int resolvePriorityOrder(PrcRatePublished row, Map<String, Integer> priorityMap) {
        if (StringUtils.hasText(row.getCargoCode())) {
            return priorityMap.getOrDefault("ZDHP", 1);
        }
        if (StringUtils.hasText(row.getSplCode()) && !row.getSplCode().startsWith("N[")) {
            return priorityMap.getOrDefault("ZDTH", 2);
        }
        String meth = upper(row.getPricingMeth());
        if ("BJMS".equals(meth) || "BCMS".equals(meth) || "KCBC".equals(meth) || "DBSY".equals(meth) || "ZBLJ".equals(meth)) {
            return priorityMap.getOrDefault("BJ", 3);
        }
        return priorityMap.getOrDefault(upper(row.getSalesPolicyCode()), 10);
    }

    /** AA(1: 精确代理+精确货品) > AC(2: 精确代理+通配货品) > CA(3: 公共代理+精确货品) > CC(4: 全通配) */
    private int resolveAgmSpecificityRank(PrcRatePublished row) {
        boolean hasAgent = StringUtils.hasText(row.getAgentSixCode()) && !row.getAgentSixCode().startsWith("N[");
        boolean hasCargo = StringUtils.hasText(row.getCargoCode()) || (StringUtils.hasText(row.getSplCode()) && !row.getSplCode().startsWith("N["));
        if (hasAgent && hasCargo) {
            return 1;
        }
        if (hasAgent) {
            return 2;
        }
        if (hasCargo) {
            return 3;
        }
        return 4;
    }

    private BigDecimal computeAddonLegsCharge(PricingCalcV2Dtos.RateCalcV2Request req,
                                              List<FlightSegmentSplitter.LegSpec> addonLegs,
                                              String di,
                                              LocalDate flightDate,
                                              BigDecimal billableWeight,
                                              RateFilterLogger logger) {
        if (addonLegs == null || addonLegs.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal totalAddon = BigDecimal.ZERO;
        for (FlightSegmentSplitter.LegSpec leg : addonLegs) {
            List<PrcTactRate> legTacts = loadTactCandidates(di, leg.origin(), leg.dest(), flightDate);
            PricingSpecialDtos.TactCalcResult res = TactRateSortUtil.evaluateTact(
                    legTacts, di, req.getCarrierCode(), req.getCargoCode(), req.getParentCargoCode(), billableWeight, null);
            BigDecimal legFee = res.matched()
                    ? res.totalCharge().multiply(leg.linkageDiscount()).setScale(4, RoundingMode.HALF_UP)
                    : billableWeight.multiply(new BigDecimal("2.50")).multiply(leg.linkageDiscount()).setScale(4, RoundingMode.HALF_UP);
            totalAddon = totalAddon.add(legFee);
            logger.log("ADDON_LEG", "CALC", leg.origin() + "-" + leg.dest() + " fee=" + legFee + " disc=" + leg.linkageDiscount());
        }
        return totalAddon;
    }

    private List<PrcTactRate> loadTactCandidates(String di, String origin, String dest, LocalDate flightDate) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String cacheKey = "prc:tact:" + tenantId + ":" + di + ":" + origin + ":" + dest;
        List<PrcTactRate> list = twoLevelCache.getOrLoad(cacheKey, TACT_LIST_TYPE, () ->
                tactMapper.selectList(new LambdaQueryWrapper<PrcTactRate>()
                        .eq(PrcTactRate::getDi, di)
                        .eq(PrcTactRate::getOrigin, origin)
                        .eq(PrcTactRate::getDest, dest)
                        .eq(PrcTactRate::getStatus, "ACTIVE")));
        if (list == null) {
            return List.of();
        }
        return list.stream().filter(r -> TactRateSortUtil.isEffectiveOn(r, flightDate)).toList();
    }

    private PrcSpecialCargoRate resolveBestSpecialCargoRate(String di, String origin, String dest,
                                                            String carrier, String splCodes, LocalDate date) {
        List<String> spls = splitSplCodes(splCodes);
        if (spls.isEmpty()) {
            return null;
        }
        List<PrcSpecialCargoRate> rows = specialCargoMapper.selectList(new LambdaQueryWrapper<PrcSpecialCargoRate>()
                .eq(PrcSpecialCargoRate::getDi, di)
                .in(PrcSpecialCargoRate::getSplCode, spls)
                .eq(PrcSpecialCargoRate::getStatus, "ACTIVE"));
        return rows.stream()
                .filter(r -> (r.getEffectiveDate() == null || !date.isBefore(r.getEffectiveDate()))
                        && (r.getExpireDate() == null || !date.isAfter(r.getExpireDate())))
                .filter(r -> !StringUtils.hasText(r.getOrigin()) || r.getOrigin().equalsIgnoreCase(origin))
                .filter(r -> !StringUtils.hasText(r.getDest()) || r.getDest().equalsIgnoreCase(dest))
                .filter(r -> !StringUtils.hasText(r.getCarrierCode()) || !StringUtils.hasText(carrier)
                        || r.getCarrierCode().equalsIgnoreCase(carrier))
                // 多特货就高：取最大倍率
                .max(Comparator.comparing(PrcSpecialCargoRate::getNMultiplier))
                .orElse(null);
    }

    private PricingCalcV2Dtos.RateCalcV2Result finalizeSuccess(
            PricingCalcV2Dtos.RateCalcV2Request req,
            String traceId,
            String matchedRateType,
            Long agreementId,
            String agreementNo,
            String salesPolicyCode,
            String pricingMeth,
            String actualRateClass,
            String breakCode,
            BigDecimal billableWeight,
            BigDecimal rawUnitPrice,
            BigDecimal rawMainFreight,
            BigDecimal addonFreight,
            String sourceCurrency,
            String targetCurrency,
            String areaCode,
            LocalDate flightDate,
            boolean isAllIn,
            Set<String> allowedExtraCodes,
            boolean isTactRate,
            List<FlightSegmentSplitter.LegSpec> addonLegs,
            RateFilterLogger logger,
            long startNs,
            String message) {

        String srcCur = StringUtils.hasText(sourceCurrency) ? upper(sourceCurrency) : "CNY";
        String tgtCur = StringUtils.hasText(targetCurrency) ? upper(targetCurrency) : srcCur;
        String di = upper(req.getDi());

        // 1. 区域精度修约主运费与单价
        BigDecimal mainFreight = areaPrecisionService.round(areaCode, srcCur, "CHARGE", rawMainFreight);
        BigDecimal unitPrice = areaPrecisionService.round(areaCode, srcCur, "PRICE", rawUnitPrice);

        // 2. 30 天三跳汇率解析（缺汇率自动落盘 NO_FX_RATE 异常）
        BigDecimal fxRate = BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);
        if (!srcCur.equalsIgnoreCase(tgtCur)) {
            try {
                PricingMasterDataDtos.FxConvertResult fx = currencyExchangeService.convert(srcCur, tgtCur, BigDecimal.ONE, flightDate);
                fxRate = new BigDecimal(fx.exchangeRate());
                logger.log("FX_CONVERT", "HIT", srcCur + "->" + tgtCur + " rate=" + fxRate + " (" + fx.hopMode() + ")");
            } catch (BusinessException ex) {
                logger.log("FX_CONVERT", "NO_FX_RATE", ex.getMessage());
                return recordFailure(req, traceId, "NO_FX_RATE", ex.getMessage(), billableWeight, tgtCur, logger, startNs);
            }
        }

        // 3. 国内票面价比较扣减动态开关（先捕获原 scale 再扣减并同步刷新 exchangeCharge）
        PricingCalcV2Dtos.FaceChargeDeductionResult faceRes = faceChargeSwitchService.applyDeductionIfEligible(
                di, Boolean.TRUE.equals(req.getBxlFlag()), pricingMeth, salesPolicyCode,
                req.getInvoiceWeightCharge(), mainFreight, addonFreight, billableWeight, unitPrice, fxRate);
        boolean faceAdjusted = faceRes.adjusted();
        if (faceAdjusted) {
            mainFreight = faceRes.adjustedMainCharge();
            unitPrice = faceRes.adjustedUnitPrice();
            logger.log("FACE_CHARGE_SWITCH", "DEDUCTED", faceRes.note());
        }

        BigDecimal totalFreight = areaPrecisionService.round(areaCode, srcCur, "CHARGE", mainFreight.add(addonFreight));

        // 4. 杂费、服务费与单票 ADDITIONAL 附加费（IS_ALL_IN 仅收 AW，全局单次 AW，TACT 排除）
        List<PrcExtraChargeRate> extraRates = extraChargeMapper.selectList(
                new LambdaQueryWrapper<PrcExtraChargeRate>()
                        .eq(PrcExtraChargeRate::getDi, di)
                        .eq(PrcExtraChargeRate::getStatus, "ACTIVE"));
        List<PrcRuleTactExtra> tactExclusions = isTactRate
                ? ruleTactExtraMapper.selectList(new LambdaQueryWrapper<PrcRuleTactExtra>()
                .eq(PrcRuleTactExtra::getDi, di)
                .eq(PrcRuleTactExtra::getStatus, "ACTIVE"))
                : List.of();
        List<PrcAwbAdditionalFee> additionalFees = (StringUtils.hasText(req.getAwbPrefix()) && StringUtils.hasText(req.getAwbNo()))
                ? additionalFeeMapper.selectList(new LambdaQueryWrapper<PrcAwbAdditionalFee>()
                .eq(PrcAwbAdditionalFee::getAwbPrefix, req.getAwbPrefix().trim())
                .eq(PrcAwbAdditionalFee::getAwbNo, req.getAwbNo().trim())
                .eq(PrcAwbAdditionalFee::getStatus, "ACTIVE"))
                : List.of();

        BigDecimal volumeWeight = computeVolumeWeight(req.getVolume());
        List<PricingSpecialDtos.ExtraChargeItemVO> extraItems = ExtraChargeCalculator.calculate(
                extraRates, tactExclusions, additionalFees,
                new ExtraChargeCalculator.CalcContext(di, upper(req.getOrigin()), upper(req.getDest()),
                        req.getCarrierCode(), firstSplCode(req.getSplCodes()),
                        billableWeight, req.getGrossWeight(), volumeWeight,
                        req.getPieces() != null ? req.getPieces() : 1,
                        isAllIn, isTactRate, allowedExtraCodes, false),
                amt -> areaPrecisionService.round(areaCode, srcCur, "EXTRA", amt));
        BigDecimal extraTotal = extraItems.stream()
                .map(i -> new BigDecimal(i.amount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        extraTotal = areaPrecisionService.round(areaCode, srcCur, "EXTRA", extraTotal);

        // 5. TACT 代理手续费（佣金）三条件精确守卫
        BigDecimal commission = PricingFormulaCalculator.calculateTactCommission(
                pricingMeth, req.getAgentFeeType(), req.getGrossFeeRate(), totalFreight,
                amt -> areaPrecisionService.round(areaCode, srcCur, "HANDLE", amt));
        if (commission.compareTo(BigDecimal.ZERO) > 0) {
            logger.log("TACT_COMMISSION", "APPLIED", "佣金=" + commission.toPlainString());
        }

        // 6. 总费用与目标币种换算
        BigDecimal totalCharge = areaPrecisionService.round(areaCode, srcCur, "CHARGE", totalFreight.add(extraTotal));
        BigDecimal convertedTotal = srcCur.equalsIgnoreCase(tgtCur)
                ? totalCharge
                : areaPrecisionService.round(areaCode, tgtCur, "CHARGE", totalCharge.multiply(fxRate));

        // 7. 零漂移航段分摊（IncomePreallocationKeeper）
        List<PricingDtos.SegmentCostInfo> segmentInfos = allocateSegments(req, billableWeight, totalFreight, areaCode, srcCur);

        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        List<RateFilterLogger.TraceEntry> traces = logger.snapshot();

        if (!Boolean.FALSE.equals(req.getPersistLog())) {
            persistCalcLog(req, traceId, matchedRateType, agreementId, agreementNo, salesPolicyCode, pricingMeth,
                    actualRateClass, billableWeight, unitPrice, totalFreight, extraTotal, commission, totalCharge,
                    srcCur, fxRate, faceAdjusted, extraItems, segmentInfos, traces, "SUCCESS", elapsedMs, message);
        }

        return new PricingCalcV2Dtos.RateCalcV2Result(
                true, traceId, matchedRateType, agreementId, agreementNo, salesPolicyCode, pricingMeth,
                actualRateClass, breakCode, billableWeight.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                unitPrice.toPlainString(), totalFreight.toPlainString(), extraTotal.toPlainString(),
                commission.toPlainString(), totalCharge.toPlainString(), srcCur, tgtCur,
                fxRate.toPlainString(), convertedTotal.toPlainString(), faceAdjusted,
                extraItems, segmentInfos, traces, message);
    }

    private PricingCalcV2Dtos.RateCalcV2Result recordFailure(PricingCalcV2Dtos.RateCalcV2Request req,
                                                             String traceId,
                                                             String abnormalType,
                                                             String errorMsg,
                                                             BigDecimal billableWeight,
                                                             String currency,
                                                             RateFilterLogger logger,
                                                             long startNs) {
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        List<RateFilterLogger.TraceEntry> traces = logger.snapshot();
        if (!Boolean.FALSE.equals(req.getPersistLog())) {
            persistCalcLog(req, traceId, abnormalType, null, null, req.getSalesPolicyCode(), null, null,
                    billableWeight, null, null, BigDecimal.ZERO, BigDecimal.ZERO, null,
                    currency, BigDecimal.ONE, false, List.of(), List.of(), traces, "ABNORMAL", elapsedMs, errorMsg);
        }
        if (!Boolean.FALSE.equals(req.getRecordAbnormalOnFail())) {
            PrcRateAbnormal abn = new PrcRateAbnormal();
            abn.setTenantId(ServiceIdentityContext.requireTenantId());
            abn.setAbnormalNo("ABN-" + traceId.substring(4));
            abn.setAbnormalType(abnormalType);
            abn.setAwbPrefix(req.getAwbPrefix());
            abn.setAwbNo(req.getAwbNo());
            abn.setDi(upper(req.getDi()));
            abn.setOrigin(upper(req.getOrigin()));
            abn.setDest(upper(req.getDest()));
            abn.setAgentSixCode(req.getAgentSixCode());
            abn.setFlightDate(req.getFlightDate() != null ? req.getFlightDate() : LocalDate.now());
            abn.setRequestPayloadJson(toJson(req));
            abn.setErrorMessage(errorMsg);
            abn.setStatus("OPEN");
            abn.setRetryCount(0);
            abnormalMapper.insert(abn);
        }
        return new PricingCalcV2Dtos.RateCalcV2Result(
                false, traceId, abnormalType, null, null, req.getSalesPolicyCode(), null, null, null,
                billableWeight.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                null, null, "0.00", "0.00", null, currency, currency, "1.000000", null, false,
                List.of(), List.of(), traces, errorMsg);
    }

    private List<PricingDtos.SegmentCostInfo> allocateSegments(PricingCalcV2Dtos.RateCalcV2Request req,
                                                               BigDecimal billableWeight,
                                                               BigDecimal totalFreight,
                                                               String areaCode,
                                                               String currency) {
        int scale = areaPrecisionService.resolvePrecision(areaCode, currency, "CHARGE").decimalScale();
        if (req.getSegments() == null || req.getSegments().isEmpty()) {
            BigDecimal segPrice = billableWeight.compareTo(BigDecimal.ZERO) > 0
                    ? totalFreight.divide(billableWeight, 4, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            return List.of(new PricingDtos.SegmentCostInfo(
                    null, upper(req.getOrigin()), upper(req.getDest()),
                    "1.0000", segPrice.toPlainString(), totalFreight.toPlainString()));
        }
        List<IncomePreallocationKeeper.AllocTarget> targets = new ArrayList<>();
        Map<String, PricingCalcV2Dtos.LegInput> legByKey = new LinkedHashMap<>();
        int totalWeight = 0;
        for (int i = 0; i < req.getSegments().size(); i++) {
            PricingCalcV2Dtos.LegInput seg = req.getSegments().get(i);
            String k = String.format("%02d-%s-%s", i, upper(seg.getDepAirportCode()), upper(seg.getArrAirportCode()));
            int w = seg.getDistanceWeight() != null && seg.getDistanceWeight() > 0 ? seg.getDistanceWeight() : 1;
            totalWeight += w;
            targets.add(new IncomePreallocationKeeper.AllocTarget(k, BigDecimal.valueOf(w)));
            legByKey.put(k, seg);
        }
        Map<String, BigDecimal> allocated = IncomePreallocationKeeper.allocate(totalFreight, targets, scale);
        List<PricingDtos.SegmentCostInfo> out = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : allocated.entrySet()) {
            PricingCalcV2Dtos.LegInput seg = legByKey.get(e.getKey());
            int w = seg.getDistanceWeight() != null && seg.getDistanceWeight() > 0 ? seg.getDistanceWeight() : 1;
            BigDecimal share = BigDecimal.valueOf(w).divide(BigDecimal.valueOf(totalWeight), 4, RoundingMode.HALF_UP);
            BigDecimal segPrice = billableWeight.compareTo(BigDecimal.ZERO) > 0
                    ? e.getValue().divide(billableWeight, 4, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            out.add(new PricingDtos.SegmentCostInfo(
                    seg.getSegmentId(), upper(seg.getDepAirportCode()), upper(seg.getArrAirportCode()),
                    share.toPlainString(), segPrice.toPlainString(), e.getValue().toPlainString()));
        }
        return out;
    }

    private void persistCalcLog(PricingCalcV2Dtos.RateCalcV2Request req, String traceId, String matchedType,
                                Long agmId, String agmNo, String policyCode, String pricingMeth, String rateClass,
                                BigDecimal billableWeight, BigDecimal unitPrice, BigDecimal freightCharge,
                                BigDecimal extraTotal, BigDecimal commission, BigDecimal totalCharge,
                                String currency, BigDecimal fxRate, boolean faceAdjusted,
                                List<PricingSpecialDtos.ExtraChargeItemVO> extras,
                                List<PricingDtos.SegmentCostInfo> segs,
                                List<RateFilterLogger.TraceEntry> traces,
                                String calcStatus, long elapsedMs, String remark) {
        PrcFreightCalcLog logEntity = new PrcFreightCalcLog();
        logEntity.setTenantId(ServiceIdentityContext.requireTenantId());
        logEntity.setTraceId(traceId);
        logEntity.setAwbPrefix(req.getAwbPrefix());
        logEntity.setAwbNo(req.getAwbNo());
        logEntity.setDi(upper(req.getDi()));
        logEntity.setOrigin(upper(req.getOrigin()));
        logEntity.setDest(upper(req.getDest()));
        logEntity.setAgentSixCode(req.getAgentSixCode());
        logEntity.setSalesPolicyCode(policyCode);
        logEntity.setMatchedRateType(matchedType);
        logEntity.setMatchedAgreementId(agmId);
        logEntity.setMatchedAgreementNo(agmNo);
        logEntity.setPricingMeth(pricingMeth);
        logEntity.setActualRateClass(rateClass);
        logEntity.setBillableWeight(billableWeight);
        logEntity.setUnitPrice(unitPrice);
        logEntity.setFreightCharge(freightCharge);
        logEntity.setExtraTotal(extraTotal);
        logEntity.setCommissionAmount(commission);
        logEntity.setTotalCharge(totalCharge);
        logEntity.setCurrencyCode(currency);
        logEntity.setExchangeRate(fxRate);
        logEntity.setFaceChargeAdjusted(faceAdjusted ? 1 : 0);
        logEntity.setExtraDetailsJson(toJson(extras));
        logEntity.setSegmentAllocJson(toJson(segs));
        logEntity.setFilterTraceJson(toJson(traces));
        logEntity.setCalcStatus(calcStatus);
        logEntity.setElapsedMs(elapsedMs);
        logEntity.setRemark(remark);
        calcLogMapper.insert(logEntity);
    }

    /** {@inheritDoc} */
    @Override
    public PricingCalcV2Dtos.BatchRecalcResult batchRecalculate(PricingCalcV2Dtos.BatchRecalcRequest request) {
        if (!StringUtils.hasText(request.getAwbNo())
                && (request.getItems() == null || request.getItems().isEmpty())
                && (request.getStartDate() == null || request.getEndDate() == null)) {
            throw new BusinessException(400, "批量重算未指定运单号时必须填写起止日期");
        }
        List<PricingCalcV2Dtos.RateCalcV2Result> results = new ArrayList<>();
        int ok = 0;
        int abn = 0;
        if (request.getItems() != null && !request.getItems().isEmpty()) {
            for (PricingCalcV2Dtos.RateCalcV2Request item : request.getItems()) {
                PricingCalcV2Dtos.RateCalcV2Result res = calculate(item);
                results.add(res);
                if (res.hasValidRate()) {
                    ok++;
                } else {
                    abn++;
                }
            }
        } else {
            // 按运单号或日期重放已落盘的异常队列
            LambdaQueryWrapper<PrcRateAbnormal> wrapper = new LambdaQueryWrapper<PrcRateAbnormal>()
                    .eq(PrcRateAbnormal::getStatus, "OPEN");
            if (StringUtils.hasText(request.getAwbNo())) {
                wrapper.eq(PrcRateAbnormal::getAwbNo, request.getAwbNo().trim());
            } else {
                wrapper.ge(PrcRateAbnormal::getFlightDate, request.getStartDate())
                        .le(PrcRateAbnormal::getFlightDate, request.getEndDate());
            }
            for (PrcRateAbnormal row : abnormalMapper.selectList(wrapper)) {
                PricingCalcV2Dtos.RateCalcV2Result res = recalcAbnormal(row.getId());
                results.add(res);
                if (res.hasValidRate()) {
                    ok++;
                } else {
                    abn++;
                }
            }
        }
        return new PricingCalcV2Dtos.BatchRecalcResult(results.size(), ok, abn, results);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcFreightCalcLog> pageCalcLogs(int pageNum, int pageSize, String awbNo,
                                                      String matchedRateType, String calcStatus) {
        LambdaQueryWrapper<PrcFreightCalcLog> wrapper = new LambdaQueryWrapper<PrcFreightCalcLog>()
                .orderByDesc(PrcFreightCalcLog::getId);
        if (StringUtils.hasText(awbNo)) {
            wrapper.like(PrcFreightCalcLog::getAwbNo, awbNo.trim());
        }
        if (StringUtils.hasText(matchedRateType)) {
            wrapper.eq(PrcFreightCalcLog::getMatchedRateType, upper(matchedRateType));
        }
        if (StringUtils.hasText(calcStatus)) {
            wrapper.eq(PrcFreightCalcLog::getCalcStatus, upper(calcStatus));
        }
        Page<PrcFreightCalcLog> page = calcLogMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public PrcFreightCalcLog getCalcLogByTraceId(String traceId) {
        PrcFreightCalcLog logEntity = calcLogMapper.selectOne(new LambdaQueryWrapper<PrcFreightCalcLog>()
                .eq(PrcFreightCalcLog::getTraceId, traceId.trim())
                .last("LIMIT 1"));
        if (logEntity == null) {
            throw new BusinessException(404, "算价追踪记录不存在: " + traceId);
        }
        return logEntity;
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcRateAbnormal> pageAbnormals(int pageNum, int pageSize, String abnormalType,
                                                     String status, String awbNo) {
        LambdaQueryWrapper<PrcRateAbnormal> wrapper = new LambdaQueryWrapper<PrcRateAbnormal>()
                .orderByDesc(PrcRateAbnormal::getId);
        if (StringUtils.hasText(abnormalType)) {
            wrapper.eq(PrcRateAbnormal::getAbnormalType, upper(abnormalType));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcRateAbnormal::getStatus, upper(status));
        }
        if (StringUtils.hasText(awbNo)) {
            wrapper.like(PrcRateAbnormal::getAwbNo, awbNo.trim());
        }
        Page<PrcRateAbnormal> page = abnormalMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRateAbnormal resolveAbnormal(Long id, PricingCalcV2Dtos.AbnormalResolveRequest request) {
        PrcRateAbnormal abn = abnormalMapper.selectById(id);
        if (abn == null) {
            throw new BusinessException(404, "算价异常记录不存在: " + id);
        }
        abn.setStatus(upper(request.getStatus()));
        abn.setResolvedBy(ServiceIdentityContext.require().username());
        abn.setResolvedTime(LocalDateTime.now());
        abn.setResolveRemark(request.getResolveRemark());
        abnormalMapper.updateById(abn);
        return abn;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingCalcV2Dtos.RateCalcV2Result recalcAbnormal(Long id) {
        PrcRateAbnormal abn = abnormalMapper.selectById(id);
        if (abn == null) {
            throw new BusinessException(404, "算价异常记录不存在: " + id);
        }
        PricingCalcV2Dtos.RateCalcV2Request replayReq;
        try {
            replayReq = objectMapper.readValue(abn.getRequestPayloadJson(), PricingCalcV2Dtos.RateCalcV2Request.class);
        } catch (Exception ex) {
            throw new BusinessException(500, "反序列化异常请求快照失败: " + ex.getMessage());
        }
        replayReq.setRecordAbnormalOnFail(false);
        twoLevelCache.invalidateAllLocal();
        PricingCalcV2Dtos.RateCalcV2Result result = calculate(replayReq);
        abn.setRetryCount((abn.getRetryCount() != null ? abn.getRetryCount() : 0) + 1);
        if (result.hasValidRate()) {
            abn.setStatus("RESOLVED");
            abn.setResolvedBy(ServiceIdentityContext.require().username());
            abn.setResolvedTime(LocalDateTime.now());
            abn.setResolveRemark("一键重算成功, traceId=" + result.traceId());
        } else {
            abn.setErrorMessage(result.message());
        }
        abnormalMapper.updateById(abn);
        return result;
    }

    private BigDecimal computeVolumeWeight(BigDecimal volume) {
        return (volume != null && volume.compareTo(BigDecimal.ZERO) > 0)
                ? volume.divide(VOLUME_RATIO, 3, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    }

    private BigDecimal computeBillableWeight(BigDecimal gross, BigDecimal volW, BigDecimal explicitCw) {
        BigDecimal g = gross != null ? gross : BigDecimal.ZERO;
        BigDecimal max = g.compareTo(volW) >= 0 ? g : volW;
        if (explicitCw != null && explicitCw.compareTo(max) > 0) {
            max = explicitCw;
        }
        return max.setScale(3, RoundingMode.HALF_UP);
    }

    private List<String> splitSplCodes(String splCodes) {
        if (!StringUtils.hasText(splCodes)) {
            return List.of();
        }
        return Arrays.stream(splCodes.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(this::upper)
                .distinct()
                .toList();
    }

    private String firstSplCode(String splCodes) {
        List<String> list = splitSplCodes(splCodes);
        return list.isEmpty() ? null : list.getFirst();
    }

    private Set<String> parseAllowedExtras(String allowed) {
        if (!StringUtils.hasText(allowed)) {
            return Set.of();
        }
        return Arrays.stream(allowed.split(","))
                .map(String::trim).filter(StringUtils::hasText)
                .map(this::upper)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private String upper(String v) {
        return v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    }
}
