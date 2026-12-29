package com.omni.booking.service.impl;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.entity.BkgApproveRule;
import com.omni.booking.entity.BkgAutoConfirmRule;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.service.BookingAutoConfirmService;
import com.omni.booking.service.BookingRuleService;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 订舱自动批复引擎实现。
 * <p>
 * 规则：
 * <ul>
 *     <li>上海始发（PVG/SHA）国际航班且非 {@code SPC_BLN_ULD_EXEMPT_SALES_POLICY} 豁免政策（PM/BSA_OPEN/BSA_CLOSE），
 *         若未录入申请板箱 {@code reqUldJson} 则禁止自动批复；</li>
 *     <li>按优先级遍历 {@code bkg_approve_rule}：先判特货规则（AND/OR/NOT），再分 {@code AGREEMENT}（协议周期/日内限额，
 *         日限额仅在 {@code checkType=03} 且有日数据时有效，无数据保守拒绝）或 {@code AIRPORT}（航站细则）；</li>
 *     <li>命中后置 {@code status=SS, autoConfirm=Y, cfm*=req*, blnUldJson=reqUldJson, accFlightNo/Date, ruleConfirmedId}。</li>
 * </ul>
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingAutoConfirmServiceImpl implements BookingAutoConfirmService {

    /** 上海始发国际免填板箱豁免销售政策（对应字典 SPC_BLN_ULD_EXEMPT_SALES_POLICY） */
    public static final Set<String> EXEMPT_ULD_POLICIES = Set.of("PM", "BSA_OPEN", "BSA_CLOSE");
    private static final Set<String> SHANGHAI_AIRPORTS = Set.of("PVG", "SHA");

    private final BookingRuleService bookingRuleService;
    private final PricingInternalClient pricingInternalClient;

    /** {@inheritDoc} */
    @Override
    public boolean tryAutoConfirm(BkgReservation res, BkgSegment seg) {
        if (res == null || seg == null || "SS".equals(seg.getStatus()) || "UU".equals(seg.getStatus())) {
            return false;
        }
        if ("RFS".equalsIgnoreCase(seg.getActype())) {
            return false;
        }

        String policy = StringUtils.hasText(seg.getSalesPolicyCode()) ? seg.getSalesPolicyCode() : res.getSalesPolicyCode();
        if (!StringUtils.hasText(policy)) {
            return false;
        }
        String normPolicy = policy.trim().toUpperCase(Locale.ROOT);
        String dep = seg.getDepAirportCode().trim().toUpperCase(Locale.ROOT);

        // 上海始发国际非豁免政策未录申请板箱，禁止自动批复
        if (SHANGHAI_AIRPORTS.contains(dep)
                && "I".equalsIgnoreCase(res.getDi())
                && !EXEMPT_ULD_POLICIES.contains(normPolicy)
                && !hasUldContent(seg.getReqUldJson())) {
            log.debug("上海始发国际非豁免政策未录申请板箱，跳过自动批复: resNo={}, dep={}, policy={}",
                    res.getReservationNo(), dep, normPolicy);
            return false;
        }

        String flightCategory = "CK".equalsIgnoreCase(seg.getCarrierCode()) ? "C" : "P";
        List<BkgApproveRule> rules = bookingRuleService.findMatchingApproveRules(
                dep, seg.getArrAirportCode(), flightCategory, normPolicy, res.getDi(), seg.getFlightDate());
        if (rules.isEmpty()) {
            return false;
        }

        Set<String> cargoSphs = parseCsvSet(res.getSphcd());
        for (BkgApproveRule rule : rules) {
            if (StringUtils.hasText(rule.getFlightNo())
                    && !csvContains(rule.getFlightNo(), seg.getCarrierCode() + seg.getFlightNo())
                    && !csvContains(rule.getFlightNo(), seg.getFlightNo())) {
                continue;
            }
            if (!matchesSphRule(rule.getSphRule(), rule.getSph(), cargoSphs)) {
                continue;
            }
            if ("AGREEMENT".equalsIgnoreCase(rule.getRuleType())) {
                if (checkAgreementQuotaRule(res, seg, rule, normPolicy)) {
                    applyAutoConfirm(seg, rule.getId(), rule.getRemarks());
                    return true;
                }
            } else if ("AIRPORT".equalsIgnoreCase(rule.getRuleType())) {
                BkgAutoConfirmRule airportRule = matchAirportAutoConfirmRule(res, seg, normPolicy, cargoSphs);
                if (airportRule != null) {
                    Long hitId = airportRule.getId() != null ? airportRule.getId() : rule.getId();
                    applyAutoConfirm(seg, hitId, airportRule.getRemark());
                    return true;
                }
            }
        }
        return false;
    }

    private boolean checkAgreementQuotaRule(BkgReservation res, BkgSegment seg,
                                            BkgApproveRule rule, String policyCode) {
        String agentSix = StringUtils.hasText(res.getAccAgentCode())
                ? res.getAccAgentCode() : res.getOwnParticipantCode();
        InternalServiceContracts.AgreementQuotaCheckQuery query = new InternalServiceContracts.AgreementQuotaCheckQuery();
        query.setTenantId(res.getTenantId());
        query.setAgentSixCode(agentSix);
        query.setSalesPolicyCode(policyCode);
        query.setOrigin(res.getOrigin());
        query.setDest(res.getDest());
        query.setFlightDate(seg.getFlightDate());
        query.setFlightNo(seg.getCarrierCode() + seg.getFlightNo());
        query.setCommodityCode(res.getCommodityCode());
        query.setSplCode(res.getSphcd());

        R<List<InternalServiceContracts.AgreementQuotaDTO>> resp =
                pricingInternalClient.checkAgreementQuotas(res.getTenantId(), query);
        if (resp == null || resp.getCode() != 200 || resp.getData() == null || resp.getData().isEmpty()) {
            return false;
        }
        BigDecimal reqWeight = seg.getReqWeight() != null ? seg.getReqWeight() : BigDecimal.ZERO;

        for (InternalServiceContracts.AgreementQuotaDTO quota : resp.getData()) {
            // 周期限额检查：剩余量 + 约定量 * periodRate% >= 本次申请重
            if ("Y".equalsIgnoreCase(rule.getPeriodLimit())) {
                BigDecimal agreed = toDecimal(quota.getAgreedWeight());
                BigDecimal remaining = toDecimal(quota.getRemainingPeriodWeight());
                BigDecimal tolerance = agreed
                        .multiply(BigDecimal.valueOf(rule.getPeriodLimitWeightRate() != null ? rule.getPeriodLimitWeightRate() : 0))
                        .divide(BigDecimal.valueOf(100), 3, RoundingMode.HALF_UP);
                if (remaining.add(tolerance).compareTo(reqWeight) < 0) {
                    continue;
                }
            }
            // 日限额检查：仅 checkType=03 且存在日计划量时允许放行，无日数据保守拒绝
            if ("Y".equalsIgnoreCase(rule.getDayLimit())) {
                if (!"03".equals(quota.getCheckType()) || !StringUtils.hasText(quota.getDailyPlannedWeight())) {
                    continue;
                }
                BigDecimal dailyPlan = toDecimal(quota.getDailyPlannedWeight());
                BigDecimal dailyRem = toDecimal(quota.getRemainingDailyWeight());
                BigDecimal dailyTol = dailyPlan
                        .multiply(BigDecimal.valueOf(rule.getDayLimitWeightRate() != null ? rule.getDayLimitWeightRate() : 0))
                        .divide(BigDecimal.valueOf(100), 3, RoundingMode.HALF_UP);
                if (dailyRem.add(dailyTol).compareTo(reqWeight) < 0) {
                    continue;
                }
            }
            return true;
        }
        return false;
    }

    private BkgAutoConfirmRule matchAirportAutoConfirmRule(BkgReservation res, BkgSegment seg,
                                                           String policyCode, Set<String> cargoSphs) {
        List<BkgAutoConfirmRule> rules = bookingRuleService.findMatchingAutoConfirmRules(
                seg.getDepAirportCode(), seg.getArrAirportCode(), seg.getFlightDate());
        String fullFlight = (seg.getCarrierCode() + seg.getFlightNo()).toUpperCase(Locale.ROOT);
        for (BkgAutoConfirmRule r : rules) {
            if (StringUtils.hasText(r.getExcludeFlightNo()) && csvContains(r.getExcludeFlightNo(), fullFlight)) {
                continue;
            }
            if (StringUtils.hasText(r.getApplyFlightNo()) && !csvContains(r.getApplyFlightNo(), fullFlight)) {
                continue;
            }
            if (StringUtils.hasText(r.getSalesPolicyCode()) && !csvContains(r.getSalesPolicyCode(), policyCode)) {
                continue;
            }
            if (StringUtils.hasText(r.getParticipantAgentCode())
                    && !csvContains(r.getParticipantAgentCode(), res.getOwnParticipantCode())) {
                continue;
            }
            if (StringUtils.hasText(r.getProductCode())
                    && !csvContains(r.getProductCode(), res.getProductCode())) {
                continue;
            }
            if (StringUtils.hasText(r.getApplyCommodityCode())
                    && !csvContains(r.getApplyCommodityCode(), res.getCommodityCode())) {
                continue;
            }
            if (StringUtils.hasText(r.getApplySplCode())) {
                Set<String> allowed = parseCsvSet(r.getApplySplCode());
                // 空特货（普货）放行，仅当录入特货且均不在白名单时拒绝
                if (!cargoSphs.isEmpty() && cargoSphs.stream().noneMatch(allowed::contains)) {
                    continue;
                }
            }
            return r;
        }
        return null;
    }

    private void applyAutoConfirm(BkgSegment seg, Long ruleId, String remark) {
        seg.setStatus("SS");
        seg.setAutoConfirm("Y");
        seg.setCfmPieces(seg.getReqPieces());
        seg.setCfmWeight(seg.getReqWeight());
        seg.setCfmChargeWeight(seg.getReqChargeWeight());
        seg.setCfmVolume(seg.getReqVolume());
        seg.setBlnUldJson(seg.getReqUldJson());
        seg.setAccFlightNo(seg.getCarrierCode() + seg.getFlightNo());
        seg.setAccFlightDate(seg.getFlightDate());
        seg.setRuleConfirmedId(ruleId);
        if (StringUtils.hasText(remark) && !StringUtils.hasText(seg.getSegRemarks())) {
            seg.setSegRemarks(remark);
        }
    }

    static boolean matchesSphRule(String sphRule, String ruleSphCsv, Set<String> cargoSphs) {
        if (!StringUtils.hasText(sphRule) || !StringUtils.hasText(ruleSphCsv)) {
            return true;
        }
        Set<String> ruleSet = parseCsvSet(ruleSphCsv);
        return switch (sphRule.trim().toUpperCase(Locale.ROOT)) {
            case "NOT" -> cargoSphs.stream().noneMatch(ruleSet::contains);
            case "OR" -> cargoSphs.stream().anyMatch(ruleSet::contains);
            case "AND" -> !ruleSet.isEmpty() && cargoSphs.containsAll(ruleSet);
            default -> true;
        };
    }

    private boolean hasUldContent(String reqUldJson) {
        if (!StringUtils.hasText(reqUldJson)) {
            return false;
        }
        String trimmed = reqUldJson.trim();
        return !trimmed.equals("[]") && !trimmed.equals("null");
    }

    private static Set<String> parseCsvSet(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private boolean csvContains(String csv, String target) {
        return StringUtils.hasText(target) && parseCsvSet(csv).contains(target.trim().toUpperCase(Locale.ROOT));
    }

    private BigDecimal toDecimal(String val) {
        return StringUtils.hasText(val) ? new BigDecimal(val.trim()) : BigDecimal.ZERO;
    }
}
