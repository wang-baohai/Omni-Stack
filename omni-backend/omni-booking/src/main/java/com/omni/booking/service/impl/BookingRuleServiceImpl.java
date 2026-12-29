package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgApproveRule;
import com.omni.booking.entity.BkgAutoConfirmRule;
import com.omni.booking.entity.BkgCharterCabin;
import com.omni.booking.entity.BkgEmbargoAirport;
import com.omni.booking.entity.BkgEmbargoRule;
import com.omni.booking.mapper.BkgApproveRuleMapper;
import com.omni.booking.mapper.BkgAutoConfirmRuleMapper;
import com.omni.booking.mapper.BkgCharterCabinMapper;
import com.omni.booking.mapper.BkgEmbargoAirportMapper;
import com.omni.booking.mapper.BkgEmbargoRuleMapper;
import com.omni.booking.service.BookingMasterConfigService;
import com.omni.booking.service.BookingRuleService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 订舱规则中心服务实现（双层航站+航段禁运含特货组展开、包舱、自动批复与航站细则）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BookingRuleServiceImpl implements BookingRuleService {

    private final BkgEmbargoRuleMapper embargoRuleMapper;
    private final BkgEmbargoAirportMapper embargoAirportMapper;
    private final BookingMasterConfigService masterConfigService;
    private final BkgCharterCabinMapper charterCabinMapper;
    private final BkgApproveRuleMapper approveRuleMapper;
    private final BkgAutoConfirmRuleMapper autoConfirmRuleMapper;

    // ==================== 禁运规则（双层：航站级 + 航段级 + 特货组展开） ====================

    /** {@inheritDoc} */
    @Override
    public List<BkgEmbargoRule> listEmbargoRules() {
        return embargoRuleMapper.selectList(new LambdaQueryWrapper<BkgEmbargoRule>()
                .orderByDesc(BkgEmbargoRule::getCreateTime));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgEmbargoRule saveEmbargoRule(Long id, BookingSpaceDtos.EmbargoRuleSaveRequest req) {
        BkgEmbargoRule entity = id != null ? requireFound(embargoRuleMapper.selectById(id), "禁运规则不存在") : new BkgEmbargoRule();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setRuleName(req.getRuleName().trim());
        entity.setAirportCodes(upperOrNull(req.getAirportCodes()));
        entity.setCarrierCode(upperOrNull(req.getCarrierCode()));
        entity.setFlightNo(upperOrNull(req.getFlightNo()));
        entity.setActype(upperOrNull(req.getActype()));
        entity.setAircraftNo(upperOrNull(req.getAircraftNo()));
        entity.setCommodityCode(upperOrNull(req.getCommodityCode()));
        entity.setSphcd(upperOrNull(req.getSphcd()));
        entity.setApplySplGroupCode(upperOrNull(req.getApplySplGroupCode()));
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setReason(req.getReason().trim());
        entity.setEmbargoMessage(StringUtils.hasText(req.getEmbargoMessage()) ? req.getEmbargoMessage().trim() : entity.getReason());
        entity.setStatus(StringUtils.hasText(req.getStatus()) ? upper(req.getStatus()) : "ENABLED");
        if (id != null) {
            embargoRuleMapper.updateById(entity);
        } else {
            embargoRuleMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteEmbargoRule(Long id) {
        requireFound(embargoRuleMapper.selectById(id), "禁运规则不存在");
        embargoRuleMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public void doMatchEmbargo(BookingSpaceDtos.EmbargoMatchQuery query) {
        LocalDate targetDate = query.getFlightDate() != null ? query.getFlightDate() : LocalDate.now();
        Set<String> queryAirports = query.getAirportCodes() == null ? Set.of() : query.getAirportCodes().stream()
                .filter(StringUtils::hasText).map(this::upper).collect(Collectors.toSet());
        Set<String> querySphs = parseCsvSet(query.getSphcd());

        // 第一层：航站级禁运（bkg_embargo_airport）
        if (embargoAirportMapper != null && !queryAirports.isEmpty()) {
            List<BkgEmbargoAirport> apRules = embargoAirportMapper.selectList(
                    new LambdaQueryWrapper<BkgEmbargoAirport>()
                            .in(BkgEmbargoAirport::getEmbargoAirportCode, queryAirports)
                            .eq(BkgEmbargoAirport::getStatus, "ENABLED")
                            .le(BkgEmbargoAirport::getEffectiveDate, targetDate)
                            .and(w -> w.isNull(BkgEmbargoAirport::getExpireDate).or().ge(BkgEmbargoAirport::getExpireDate, targetDate)));
            for (BkgEmbargoAirport ap : apRules) {
                if (!matchesExactIfConfigured(ap.getApplyCommodityCode(), query.getCommodityCode())) {
                    continue;
                }
                Set<String> ruleSplSet = combineSplAndGroups(ap.getApplySplCode(), ap.getApplySplGroupCode());
                if (!ruleSplSet.isEmpty() && querySphs.stream().noneMatch(ruleSplSet::contains)) {
                    continue;
                }
                throw new BusinessException(400, "命中航站禁运规则 [" + ap.getEmbargoAirportCode() + "]: " + ap.getEmbargoMessage());
            }
        }

        // 第二层：航段/承运人/机型级禁运（bkg_embargo_rule，含特货组展开）
        List<BkgEmbargoRule> rules = embargoRuleMapper.selectList(new LambdaQueryWrapper<BkgEmbargoRule>()
                .eq(BkgEmbargoRule::getStatus, "ENABLED")
                .le(BkgEmbargoRule::getEffectiveDate, targetDate)
                .and(w -> w.isNull(BkgEmbargoRule::getExpireDate).or().ge(BkgEmbargoRule::getExpireDate, targetDate)));

        for (BkgEmbargoRule rule : rules) {
            if (!matchesAnyCsv(rule.getAirportCodes(), queryAirports)) {
                continue;
            }
            if (!matchesExactIfConfigured(rule.getCarrierCode(), query.getCarrierCode())) {
                continue;
            }
            if (!matchesExactIfConfigured(rule.getFlightNo(), query.getFlightNo())) {
                continue;
            }
            if (!matchesExactIfConfigured(rule.getActype(), query.getActype())) {
                continue;
            }
            if (!matchesExactIfConfigured(rule.getAircraftNo(), query.getAircraftNo())) {
                continue;
            }
            if (!matchesExactIfConfigured(rule.getCommodityCode(), query.getCommodityCode())) {
                continue;
            }
            Set<String> ruleSplSet = combineSplAndGroups(rule.getSphcd(), rule.getApplySplGroupCode());
            if (!ruleSplSet.isEmpty() && querySphs.stream().noneMatch(ruleSplSet::contains)) {
                continue;
            }
            String msg = StringUtils.hasText(rule.getEmbargoMessage()) ? rule.getEmbargoMessage() : rule.getReason();
            throw new BusinessException(400, "命中禁运规则 [" + rule.getRuleName() + "]: " + msg);
        }
    }

    private Set<String> combineSplAndGroups(String directSplCsv, String groupCodesCsv) {
        Set<String> combined = new LinkedHashSet<>(parseCsvSet(directSplCsv));
        if (masterConfigService != null && StringUtils.hasText(groupCodesCsv)) {
            combined.addAll(masterConfigService.expandSplGroupCodes(groupCodesCsv));
        }
        return combined;
    }

    // ==================== 包舱配置 ====================

    /** {@inheritDoc} */
    @Override
    public List<BkgCharterCabin> listCharterCabins() {
        return charterCabinMapper.selectList(new LambdaQueryWrapper<BkgCharterCabin>()
                .orderByDesc(BkgCharterCabin::getCreateTime));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgCharterCabin saveCharterCabin(Long id, BookingSpaceDtos.CharterCabinSaveRequest req) {
        BkgCharterCabin entity = id != null ? requireFound(charterCabinMapper.selectById(id), "包舱配置不存在") : new BkgCharterCabin();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setCarrierCode(upper(req.getCarrierCode()));
        entity.setFlightNo(req.getFlightNo().trim());
        entity.setDepAirportCode(upper(req.getDepAirportCode()));
        entity.setArrAirportCode(upper(req.getArrAirportCode()));
        entity.setCharterCompany(req.getCharterCompany().trim());
        entity.setCompanyId(req.getCompanyId());
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setStatus(StringUtils.hasText(req.getStatus()) ? upper(req.getStatus()) : "ENABLED");
        if (id != null) {
            charterCabinMapper.updateById(entity);
        } else {
            charterCabinMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCharterCabin(Long id) {
        requireFound(charterCabinMapper.selectById(id), "包舱配置不存在");
        charterCabinMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public boolean isCharterFlight(String carrierCode, String flightNo, String depAirportCode,
                                   String arrAirportCode, LocalDate flightDate) {
        LocalDate date = flightDate != null ? flightDate : LocalDate.now();
        Long count = charterCabinMapper.selectCount(new LambdaQueryWrapper<BkgCharterCabin>()
                .eq(BkgCharterCabin::getCarrierCode, upper(carrierCode))
                .eq(BkgCharterCabin::getFlightNo, flightNo.trim())
                .eq(BkgCharterCabin::getDepAirportCode, upper(depAirportCode))
                .eq(BkgCharterCabin::getArrAirportCode, upper(arrAirportCode))
                .eq(BkgCharterCabin::getStatus, "ENABLED")
                .le(BkgCharterCabin::getEffectiveDate, date)
                .and(w -> w.isNull(BkgCharterCabin::getExpireDate).or().ge(BkgCharterCabin::getExpireDate, date)));
        return count != null && count > 0;
    }

    // ==================== 自动批复规则 ====================

    /** {@inheritDoc} */
    @Override
    public List<BkgApproveRule> listApproveRules() {
        return approveRuleMapper.selectList(new LambdaQueryWrapper<BkgApproveRule>()
                .orderByAsc(BkgApproveRule::getPriority, BkgApproveRule::getId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgApproveRule saveApproveRule(Long id, BookingSpaceDtos.ApproveRuleSaveRequest req) {
        BkgApproveRule entity = id != null ? requireFound(approveRuleMapper.selectById(id), "自动批复规则不存在") : new BkgApproveRule();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setRuleType(upper(req.getRuleType()));
        entity.setCustomerLevel(upperOrNull(req.getCustomerLevel()));
        entity.setPriority(req.getPriority() != null ? req.getPriority() : 5);
        entity.setDepAirportCode(upperOrNull(req.getDepAirportCode()));
        entity.setArrAirportCode(upperOrNull(req.getArrAirportCode()));
        entity.setRouteCode(upperOrNull(req.getRouteCode()));
        entity.setFlightNo(upperOrNull(req.getFlightNo()));
        entity.setFlightCategory(upperOrNull(req.getFlightCategory()));
        entity.setActype(upperOrNull(req.getActype()));
        entity.setSalesPolicyCode(upperOrNull(req.getSalesPolicyCode()));
        entity.setSphRule(upperOrNull(req.getSphRule()));
        entity.setSph(upperOrNull(req.getSph()));
        entity.setMinWeight(parseDecimalOrNull(req.getMinWeight()));
        entity.setRemainWeight(parseDecimalOrNull(req.getRemainWeight()));
        entity.setRemainWeightRate(req.getRemainWeightRate());
        entity.setDayLimit(StringUtils.hasText(req.getDayLimit()) ? upper(req.getDayLimit()) : "N");
        entity.setPeriodLimit(StringUtils.hasText(req.getPeriodLimit()) ? upper(req.getPeriodLimit()) : "N");
        entity.setDayLimitWeightRate(req.getDayLimitWeightRate() != null ? req.getDayLimitWeightRate() : 0);
        entity.setDayLimitVolumeRate(req.getDayLimitVolumeRate() != null ? req.getDayLimitVolumeRate() : 0);
        entity.setPeriodLimitWeightRate(req.getPeriodLimitWeightRate() != null ? req.getPeriodLimitWeightRate() : 0);
        entity.setPeriodLimitVolumeRate(req.getPeriodLimitVolumeRate() != null ? req.getPeriodLimitVolumeRate() : 0);
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setDi(upperOrNull(req.getDi()));
        entity.setApproveResult(StringUtils.hasText(req.getApproveResult()) ? upper(req.getApproveResult()) : "SS");
        entity.setRemarks(req.getRemarks());
        entity.setStatus(StringUtils.hasText(req.getStatus()) ? upper(req.getStatus()) : "ENABLED");
        if (id != null) {
            approveRuleMapper.updateById(entity);
        } else {
            approveRuleMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteApproveRule(Long id) {
        requireFound(approveRuleMapper.selectById(id), "自动批复规则不存在");
        approveRuleMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<BkgApproveRule> findMatchingApproveRules(String depAirportCode, String arrAirportCode,
                                                         String flightCategory, String salesPolicyCode,
                                                         String di, LocalDate flightDate) {
        LocalDate date = flightDate != null ? flightDate : LocalDate.now();
        List<BkgApproveRule> enabled = approveRuleMapper.selectList(new LambdaQueryWrapper<BkgApproveRule>()
                .eq(BkgApproveRule::getStatus, "ENABLED")
                .le(BkgApproveRule::getEffectiveDate, date)
                .and(w -> w.isNull(BkgApproveRule::getExpireDate).or().ge(BkgApproveRule::getExpireDate, date))
                .orderByAsc(BkgApproveRule::getPriority, BkgApproveRule::getId));

        return enabled.stream()
                .filter(r -> csvContainsOrWildcard(r.getDepAirportCode(), depAirportCode))
                .filter(r -> csvContainsOrWildcard(r.getArrAirportCode(), arrAirportCode))
                .filter(r -> matchesExactIfConfigured(r.getFlightCategory(), flightCategory))
                .filter(r -> csvContainsOrWildcard(r.getSalesPolicyCode(), salesPolicyCode))
                .filter(r -> matchesExactIfConfigured(r.getDi(), di))
                .toList();
    }

    // ==================== 航站自动批舱细则 ====================

    /** {@inheritDoc} */
    @Override
    public List<BkgAutoConfirmRule> listAutoConfirmRules() {
        return autoConfirmRuleMapper.selectList(new LambdaQueryWrapper<BkgAutoConfirmRule>()
                .orderByAsc(BkgAutoConfirmRule::getPriority, BkgAutoConfirmRule::getId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgAutoConfirmRule saveAutoConfirmRule(Long id, BookingSpaceDtos.AutoConfirmRuleSaveRequest req) {
        BkgAutoConfirmRule entity = id != null
                ? requireFound(autoConfirmRuleMapper.selectById(id), "航站自动批舱细则不存在")
                : new BkgAutoConfirmRule();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setDepAirportCode(upper(req.getDepAirportCode()));
        entity.setArrAirportCode(upper(req.getArrAirportCode()));
        entity.setApplyFlightNo(upperOrNull(req.getApplyFlightNo()));
        entity.setExcludeFlightNo(upperOrNull(req.getExcludeFlightNo()));
        entity.setApplySplCode(upperOrNull(req.getApplySplCode()));
        entity.setApplyCommodityCode(upperOrNull(req.getApplyCommodityCode()));
        entity.setSalesPolicyCode(upperOrNull(req.getSalesPolicyCode()));
        entity.setParticipantAgentCode(upperOrNull(req.getParticipantAgentCode()));
        entity.setProductCode(upperOrNull(req.getProductCode()));
        entity.setPriority(req.getPriority() != null ? req.getPriority() : 5);
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setRemark(req.getRemark());
        entity.setStatus(StringUtils.hasText(req.getStatus()) ? upper(req.getStatus()) : "ENABLED");
        if (id != null) {
            autoConfirmRuleMapper.updateById(entity);
        } else {
            autoConfirmRuleMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAutoConfirmRule(Long id) {
        requireFound(autoConfirmRuleMapper.selectById(id), "航站自动批舱细则不存在");
        autoConfirmRuleMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<BkgAutoConfirmRule> findMatchingAutoConfirmRules(String depAirportCode, String arrAirportCode,
                                                                 LocalDate flightDate) {
        LocalDate date = flightDate != null ? flightDate : LocalDate.now();
        List<BkgAutoConfirmRule> list = autoConfirmRuleMapper.selectList(new LambdaQueryWrapper<BkgAutoConfirmRule>()
                .eq(BkgAutoConfirmRule::getDepAirportCode, upper(depAirportCode))
                .eq(BkgAutoConfirmRule::getStatus, "ENABLED")
                .le(BkgAutoConfirmRule::getEffectiveDate, date)
                .and(w -> w.isNull(BkgAutoConfirmRule::getExpireDate).or().ge(BkgAutoConfirmRule::getExpireDate, date))
                .orderByAsc(BkgAutoConfirmRule::getPriority, BkgAutoConfirmRule::getId));
        return list.stream()
                .filter(r -> csvContainsOrWildcard(r.getArrAirportCode(), arrAirportCode))
                .toList();
    }

    private BigDecimal parseDecimalOrNull(String val) {
        return StringUtils.hasText(val) ? new BigDecimal(val.trim()) : null;
    }

    private boolean matchesAnyCsv(String ruleCsv, Set<String> actualValues) {
        if (!StringUtils.hasText(ruleCsv)) {
            return true;
        }
        if (actualValues == null || actualValues.isEmpty()) {
            return false;
        }
        Set<String> ruleSet = parseCsvSet(ruleCsv);
        return actualValues.stream().anyMatch(ruleSet::contains);
    }

    private boolean csvContainsOrWildcard(String ruleCsv, String actual) {
        if (!StringUtils.hasText(ruleCsv) || "*".equals(ruleCsv.trim())) {
            return true;
        }
        if (!StringUtils.hasText(actual)) {
            return false;
        }
        return parseCsvSet(ruleCsv).contains(upper(actual));
    }

    private boolean matchesExactIfConfigured(String ruleValue, String actualValue) {
        if (!StringUtils.hasText(ruleValue)) {
            return true;
        }
        return StringUtils.hasText(actualValue) && ruleValue.trim().equalsIgnoreCase(actualValue.trim());
    }

    private Set<String> parseCsvSet(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(this::upper)
                .collect(Collectors.toSet());
    }

    private <T> T requireFound(T entity, String message) {
        if (entity == null) {
            throw new BusinessException(404, message);
        }
        return entity;
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private String upperOrNull(String s) {
        return StringUtils.hasText(s) ? upper(s) : null;
    }
}
