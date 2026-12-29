package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingQuotaEnhancedDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcPenaltyRecord;
import com.omni.pricing.entity.PrcPenaltyRule;
import com.omni.pricing.entity.PrcQuotaAdjust;
import com.omni.pricing.entity.PrcQuotaAwbDetail;
import com.omni.pricing.entity.PrcQuotaPeriodItem;
import com.omni.pricing.entity.PrcQuotaRelief;
import com.omni.pricing.mapper.PrcAgreementQuotaMapper;
import com.omni.pricing.mapper.PrcPenaltyRecordMapper;
import com.omni.pricing.mapper.PrcPenaltyRuleMapper;
import com.omni.pricing.mapper.PrcQuotaAdjustMapper;
import com.omni.pricing.mapper.PrcQuotaAwbDetailMapper;
import com.omni.pricing.mapper.PrcQuotaPeriodItemMapper;
import com.omni.pricing.mapper.PrcQuotaReliefMapper;
import com.omni.pricing.service.QuotaAssessmentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 考核量多周期三口径追踪、延期/减免/错账三调整池、空舱违约金与 EQ 合并导出服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuotaAssessmentServiceImpl implements QuotaAssessmentService {

    private final PrcAgreementQuotaMapper quotaMapper;
    private final PrcQuotaPeriodItemMapper periodItemMapper;
    private final PrcQuotaAwbDetailMapper awbDetailMapper;
    private final PrcQuotaAdjustMapper adjustMapper;
    private final PrcQuotaReliefMapper reliefMapper;
    private final PrcPenaltyRuleMapper penaltyRuleMapper;
    private final PrcPenaltyRecordMapper penaltyRecordMapper;

    /** {@inheritDoc} */
    @Override
    public List<PrcQuotaPeriodItem> listPeriodItems(Long quotaId) {
        LambdaQueryWrapper<PrcQuotaPeriodItem> wrapper = new LambdaQueryWrapper<PrcQuotaPeriodItem>()
                .orderByAsc(PrcQuotaPeriodItem::getPeriodStart);
        if (quotaId != null) {
            wrapper.eq(PrcQuotaPeriodItem::getQuotaId, quotaId);
        }
        return periodItemMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcQuotaPeriodItem savePeriodItem(Long id, PricingQuotaEnhancedDtos.PeriodItemSaveRequest req) {
        PrcQuotaPeriodItem entity = id != null ? require(periodItemMapper.selectById(id), "考核周期") : new PrcQuotaPeriodItem();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
            entity.setStatus("ACTIVE");
        }
        entity.setQuotaId(req.getQuotaId());
        entity.setPeriodCode(req.getPeriodCode().trim().toUpperCase(Locale.ROOT));
        entity.setPeriodStart(req.getPeriodStart());
        entity.setPeriodEnd(req.getPeriodEnd());
        entity.setPlannedWeight(req.getPlannedWeight().setScale(3, RoundingMode.HALF_UP));
        entity.setPlannedUldCount(req.getPlannedUldCount() != null ? req.getPlannedUldCount() : 0);
        entity.setMarketCompletedWeight(scale3(req.getMarketCompletedWeight()));
        entity.setFinanceCompletedWeight(scale3(req.getFinanceCompletedWeight()));
        entity.setBookingCompletedWeight(scale3(req.getBookingCompletedWeight()));
        entity.setCompletedUldCount(req.getCompletedUldCount() != null ? req.getCompletedUldCount() : 0);
        entity.setAchievementRate(computeAchievementRate(entity.getBookingCompletedWeight(), entity.getPlannedWeight()));
        if (id != null) {
            periodItemMapper.updateById(entity);
        } else {
            periodItemMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcQuotaAwbDetail> listAwbDetails(Long quotaId, String fltId) {
        LambdaQueryWrapper<PrcQuotaAwbDetail> wrapper = new LambdaQueryWrapper<PrcQuotaAwbDetail>()
                .orderByDesc(PrcQuotaAwbDetail::getFlightDate, PrcQuotaAwbDetail::getId);
        if (quotaId != null) {
            wrapper.eq(PrcQuotaAwbDetail::getQuotaId, quotaId);
        }
        if (StringUtils.hasText(fltId)) {
            wrapper.eq(PrcQuotaAwbDetail::getFltId, fltId.trim().toUpperCase(Locale.ROOT));
        }
        return awbDetailMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcQuotaAwbDetail recordAwbUsage(PricingQuotaEnhancedDtos.QuotaAwbUsageInput input) {
        // 铁律：仅 SS 确认航段计入考核
        if (!"SS".equalsIgnoreCase(input.getSegmentStatus())) {
            log.info("非 SS 航段不计入考核量: awb={}-{}, status={}", input.getAwbPrefix(), input.getAwbNo(), input.getSegmentStatus());
            return null;
        }
        String fltId = input.getFltId().trim().toUpperCase(Locale.ROOT);
        PrcQuotaAwbDetail existing = awbDetailMapper.selectOne(new LambdaQueryWrapper<PrcQuotaAwbDetail>()
                .eq(PrcQuotaAwbDetail::getQuotaId, input.getQuotaId())
                .eq(PrcQuotaAwbDetail::getFltId, fltId)
                .eq(PrcQuotaAwbDetail::getAwbPrefix, input.getAwbPrefix().trim())
                .eq(PrcQuotaAwbDetail::getAwbNo, input.getAwbNo().trim())
                .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }
        PrcQuotaAwbDetail row = new PrcQuotaAwbDetail();
        row.setTenantId(ServiceIdentityContext.requireTenantId());
        row.setQuotaId(input.getQuotaId());
        row.setPeriodItemId(input.getPeriodItemId());
        row.setFltId(fltId);
        row.setFlightNo(input.getFlightNo().trim().toUpperCase(Locale.ROOT));
        row.setFlightDate(input.getFlightDate());
        row.setPolicyType(input.getPolicyType().trim().toUpperCase(Locale.ROOT));
        row.setAwbPrefix(input.getAwbPrefix().trim());
        row.setAwbNo(input.getAwbNo().trim());
        row.setBlnUld(input.getBlnUld() != null ? input.getBlnUld() : 0);
        row.setBlnPivotWeight(scale3(input.getBlnPivotWeight()));
        row.setBlnWeightDiff(scale3(input.getBlnWeightDiff()));
        row.setActualWeight(scale3(input.getActualWeight()));
        row.setIsIata(input.getIsIata() != null ? input.getIsIata() : 0);
        row.setSegmentStatus("SS");
        row.setSourceEventId(input.getSourceEventId());
        row.setStatus("ACTIVE");
        awbDetailMapper.insert(row);

        // 同步更新对应考核周期订舱口径完成量
        if (input.getPeriodItemId() != null) {
            PrcQuotaPeriodItem item = periodItemMapper.selectById(input.getPeriodItemId());
            if (item != null) {
                BigDecimal nextBooking = scale3(item.getBookingCompletedWeight()).add(row.getActualWeight());
                item.setBookingCompletedWeight(nextBooking);
                item.setCompletedUldCount((item.getCompletedUldCount() != null ? item.getCompletedUldCount() : 0) + row.getBlnUld());
                item.setAchievementRate(computeAchievementRate(nextBooking, item.getPlannedWeight()));
                periodItemMapper.updateById(item);
            }
        }
        return row;
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcQuotaAdjust> listAdjusts(Long quotaId) {
        LambdaQueryWrapper<PrcQuotaAdjust> wrapper = new LambdaQueryWrapper<PrcQuotaAdjust>()
                .orderByDesc(PrcQuotaAdjust::getId);
        if (quotaId != null) {
            wrapper.eq(PrcQuotaAdjust::getQuotaId, quotaId);
        }
        return adjustMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcQuotaAdjust applyAdjust(PricingQuotaEnhancedDtos.QuotaAdjustRequest req) {
        PrcAgreementQuota quota = require(quotaMapper.selectById(req.getQuotaId()), "协议考核量");
        PrcQuotaAdjust adj = new PrcQuotaAdjust();
        adj.setTenantId(ServiceIdentityContext.requireTenantId());
        adj.setAdjustNo("QADJ-" + System.currentTimeMillis() % 1_000_000);
        adj.setQuotaId(req.getQuotaId());
        adj.setAdjustScope(req.getAdjustScope().trim().toUpperCase(Locale.ROOT));
        adj.setFltId(StringUtils.hasText(req.getFltId()) ? req.getFltId().trim().toUpperCase(Locale.ROOT) : null);
        adj.setFlightDate(req.getFlightDate());
        adj.setDeltaWeight(scale3(req.getDeltaWeight()));
        adj.setDeltaUldCount(req.getDeltaUldCount() != null ? req.getDeltaUldCount() : 0);
        adj.setReason(req.getReason().trim());
        adj.setStatus("APPLIED");
        adjustMapper.insert(adj);

        BigDecimal nextAgreed = scale3(quota.getAgreedWeight()).add(adj.getDeltaWeight());
        if (nextAgreed.compareTo(BigDecimal.ZERO) < 0) {
            nextAgreed = BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP);
        }
        quota.setAgreedWeight(nextAgreed);
        quotaMapper.updateById(quota);
        return adj;
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcQuotaRelief> pageReliefs(int pageNum, int pageSize, String reliefType, String status) {
        LambdaQueryWrapper<PrcQuotaRelief> wrapper = new LambdaQueryWrapper<PrcQuotaRelief>()
                .orderByDesc(PrcQuotaRelief::getId);
        if (StringUtils.hasText(reliefType)) {
            wrapper.eq(PrcQuotaRelief::getReliefType, reliefType.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcQuotaRelief::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        Page<PrcQuotaRelief> page = reliefMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcQuotaRelief createRelief(PricingQuotaEnhancedDtos.QuotaReliefSaveRequest req) {
        require(quotaMapper.selectById(req.getQuotaId()), "协议考核量");
        PrcQuotaRelief relief = new PrcQuotaRelief();
        relief.setTenantId(ServiceIdentityContext.requireTenantId());
        String type = req.getReliefType().trim().toUpperCase(Locale.ROOT);
        relief.setReliefNo("REL-" + type.substring(0, 3) + "-" + System.currentTimeMillis() % 1_000_000);
        relief.setQuotaId(req.getQuotaId());
        relief.setReliefType(type);
        relief.setAwbNo(req.getAwbNo());
        relief.setReliefWeight(scale3(req.getReliefWeight()));
        relief.setExtendDays(req.getExtendDays() != null ? req.getExtendDays() : 0);
        relief.setReason(req.getReason().trim());
        relief.setStatus("DRAFT");
        reliefMapper.insert(relief);
        return relief;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<PrcQuotaRelief> batchActionReliefs(PricingQuotaEnhancedDtos.ReliefBatchActionRequest req) {
        String action = req.getAction().trim().toUpperCase(Locale.ROOT);
        String batchNo = "RBAT-" + LocalDate.now().toString().replace("-", "") + "-" + System.currentTimeMillis() % 10000;
        List<PrcQuotaRelief> updated = new ArrayList<>();

        // 按 id ASC 有序处理，防并发区间锁死锁
        List<Long> sortedIds = req.getIds().stream().distinct().sorted().toList();
        for (Long id : sortedIds) {
            PrcQuotaRelief relief = require(reliefMapper.selectById(id), "考核调整池记录");
            if ("SUBMIT".equals(action)) {
                relief.setBatchNo(batchNo);
                relief.setStatus("APPROVING");
            } else if ("REJECT".equals(action)) {
                relief.setStatus("REJECTED");
            } else if ("APPROVE".equals(action) && !"APPROVED".equalsIgnoreCase(relief.getStatus())) {
                if (!StringUtils.hasText(relief.getBatchNo())) {
                    relief.setBatchNo(batchNo);
                }
                relief.setStatus("APPROVED");
                applyApprovedReliefEffect(relief);
            }
            reliefMapper.updateById(relief);
            updated.add(relief);
        }
        return updated;
    }

    private void applyApprovedReliefEffect(PrcQuotaRelief relief) {
        PrcAgreementQuota quota = quotaMapper.selectById(relief.getQuotaId());
        if (quota == null) {
            return;
        }
        switch (relief.getReliefType()) {
            case "REDUCTION" -> {
                BigDecimal reduced = scale3(quota.getAgreedWeight()).subtract(scale3(relief.getReliefWeight()));
                quota.setAgreedWeight(reduced.max(BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP));
                quotaMapper.updateById(quota);
            }
            case "DELAY" -> {
                if (quota.getExpireDate() != null && relief.getExtendDays() != null && relief.getExtendDays() > 0) {
                    quota.setExpireDate(quota.getExpireDate().plusDays(relief.getExtendDays()));
                    quotaMapper.updateById(quota);
                }
            }
            case "WRONG_ACCOUNT" -> {
                BigDecimal nextComp = scale3(quota.getCompletedWeight()).add(scale3(relief.getReliefWeight()));
                quota.setCompletedWeight(nextComp);
                quotaMapper.updateById(quota);
            }
            default -> {
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcPenaltyRule> listPenaltyRules() {
        return penaltyRuleMapper.selectList(new LambdaQueryWrapper<PrcPenaltyRule>()
                .orderByAsc(PrcPenaltyRule::getRuleCode));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcPenaltyRule savePenaltyRule(Long id, PricingQuotaEnhancedDtos.PenaltyRuleSaveRequest req) {
        PrcPenaltyRule entity = id != null ? require(penaltyRuleMapper.selectById(id), "空舱违约金规则") : new PrcPenaltyRule();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setRuleCode(req.getRuleCode().trim().toUpperCase(Locale.ROOT));
        entity.setRuleName(req.getRuleName().trim());
        entity.setDi(req.getDi().trim().toUpperCase(Locale.ROOT));
        entity.setOrigin(StringUtils.hasText(req.getOrigin()) ? req.getOrigin().trim().toUpperCase(Locale.ROOT) : null);
        entity.setDest(StringUtils.hasText(req.getDest()) ? req.getDest().trim().toUpperCase(Locale.ROOT) : null);
        entity.setSalesPolicyCode(StringUtils.hasText(req.getSalesPolicyCode())
                ? req.getSalesPolicyCode().trim().toUpperCase(Locale.ROOT) : null);
        entity.setCalcMode(req.getCalcMode().trim().toUpperCase(Locale.ROOT));
        entity.setFixedUnitPrice(req.getFixedUnitPrice() != null ? req.getFixedUnitPrice().setScale(4, RoundingMode.HALF_UP) : null);
        entity.setRefPricePct(req.getRefPricePct() != null ? req.getRefPricePct().setScale(4, RoundingMode.HALF_UP) : null);
        entity.setGraceThresholdPct(req.getGraceThresholdPct().setScale(4, RoundingMode.HALF_UP));
        entity.setCurrencyCode(StringUtils.hasText(req.getCurrencyCode()) ? req.getCurrencyCode().trim().toUpperCase(Locale.ROOT) : "CNY");
        entity.setStatus(req.getStatus().trim().toUpperCase(Locale.ROOT));
        entity.setRemark(req.getRemark());
        if (id != null) {
            penaltyRuleMapper.updateById(entity);
        } else {
            penaltyRuleMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePenaltyRule(Long id) {
        require(penaltyRuleMapper.selectById(id), "空舱违约金规则");
        penaltyRuleMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcPenaltyRecord> pagePenaltyRecords(int pageNum, int pageSize, String batchNo, String status) {
        LambdaQueryWrapper<PrcPenaltyRecord> wrapper = new LambdaQueryWrapper<PrcPenaltyRecord>()
                .orderByDesc(PrcPenaltyRecord::getId);
        if (StringUtils.hasText(batchNo)) {
            wrapper.eq(PrcPenaltyRecord::getBatchNo, batchNo.trim());
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcPenaltyRecord::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        Page<PrcPenaltyRecord> page = penaltyRecordMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<PrcPenaltyRecord> generatePenaltyBills(PricingQuotaEnhancedDtos.PenaltyGenerateRequest req) {
        long days = ChronoUnit.DAYS.between(req.getStartDate(), req.getEndDate());
        if (days < 0 || days > 31) {
            throw new BusinessException(400, "空舱违约金批量生成周期跨度必须在 0~31 天内");
        }
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String batchNo = "PBAT-" + req.getStartDate().toString().replace("-", "") + "-" + System.currentTimeMillis() % 10000;
        List<PrcPenaltyRule> rules = penaltyRuleMapper.selectList(
                new LambdaQueryWrapper<PrcPenaltyRule>().eq(PrcPenaltyRule::getStatus, "ACTIVE"));
        List<PrcAgreementQuota> quotas = quotaMapper.selectList(new LambdaQueryWrapper<PrcAgreementQuota>()
                .eq(PrcAgreementQuota::getStatus, "ACTIVE"));

        List<PrcPenaltyRecord> generated = new ArrayList<>();
        for (PrcAgreementQuota q : quotas) {
            BigDecimal agreed = scale3(q.getAgreedWeight());
            BigDecimal completed = scale3(q.getCompletedWeight());
            if (agreed.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal rate = computeAchievementRate(completed, agreed);
            PrcPenaltyRule rule = matchRule(rules, q);
            BigDecimal threshold = rule != null && rule.getGraceThresholdPct() != null
                    ? rule.getGraceThresholdPct() : new BigDecimal("0.9000");
            if (rate.compareTo(threshold) >= 0) {
                continue;
            }
            BigDecimal targetMin = agreed.multiply(threshold).setScale(3, RoundingMode.HALF_UP);
            BigDecimal shortfall = targetMin.subtract(completed).max(BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP);
            if (shortfall.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal unitPenalty;
            if (rule != null && "REF_PRICE_PCT".equalsIgnoreCase(rule.getCalcMode())) {
                BigDecimal refPrice = req.getDefaultReferenceUnitPrice() != null
                        ? req.getDefaultReferenceUnitPrice() : new BigDecimal("20.0000");
                unitPenalty = refPrice.multiply(rule.getRefPricePct() != null ? rule.getRefPricePct() : new BigDecimal("0.3000"))
                        .setScale(4, RoundingMode.HALF_UP);
            } else {
                unitPenalty = rule != null && rule.getFixedUnitPrice() != null
                        ? rule.getFixedUnitPrice().setScale(4, RoundingMode.HALF_UP)
                        : new BigDecimal("8.5000");
            }
            BigDecimal amount = shortfall.multiply(unitPenalty).setScale(2, RoundingMode.HALF_UP);

            PrcPenaltyRecord bill = new PrcPenaltyRecord();
            bill.setTenantId(tenantId);
            bill.setBillNo("PEN-" + q.getAgreementNo() + "-" + System.currentTimeMillis() % 10000);
            bill.setBatchNo(batchNo);
            bill.setQuotaId(q.getId());
            bill.setAgreementNo(q.getAgreementNo());
            bill.setAgentSixCode(q.getAgentSixCode());
            bill.setRuleId(rule != null ? rule.getId() : null);
            bill.setPeriodStart(req.getStartDate());
            bill.setPeriodEnd(req.getEndDate());
            bill.setShortfallWeight(shortfall);
            bill.setUnitPenalty(unitPenalty);
            bill.setPenaltyAmount(amount);
            bill.setCurrencyCode(rule != null ? rule.getCurrencyCode() : "CNY");
            bill.setStatus("GENERATED");
            bill.setRemark("达成率=" + rate.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP) + "% < 豁免线");
            penaltyRecordMapper.insert(bill);
            generated.add(bill);
        }
        return generated;
    }

    /** {@inheritDoc} */
    @Override
    public List<PricingQuotaEnhancedDtos.EqMergedRowVO> queryEqMergedRows(LocalDate startDate, LocalDate endDate, String policyType) {
        LambdaQueryWrapper<PrcQuotaAwbDetail> baseQuery = new LambdaQueryWrapper<PrcQuotaAwbDetail>()
                .eq(PrcQuotaAwbDetail::getSegmentStatus, "SS")
                .eq(PrcQuotaAwbDetail::getStatus, "ACTIVE")
                .ge(startDate != null, PrcQuotaAwbDetail::getFlightDate, startDate)
                .le(endDate != null, PrcQuotaAwbDetail::getFlightDate, endDate);
        List<PrcQuotaAwbDetail> allRows = awbDetailMapper.selectList(baseQuery);
        if (allRows.isEmpty()) {
            return List.of();
        }

        // 若指定 policyType（如 BLBK），先找出命中该政策的 fltId 集合，再对该 fltId 补充拉取同班全部开口/优选政策共显！
        Set<String> targetFltIds;
        if (StringUtils.hasText(policyType)) {
            String pt = policyType.trim().toUpperCase(Locale.ROOT);
            targetFltIds = allRows.stream()
                    .filter(r -> pt.equalsIgnoreCase(r.getPolicyType()))
                    .map(PrcQuotaAwbDetail::getFltId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        } else {
            targetFltIds = allRows.stream()
                    .map(PrcQuotaAwbDetail::getFltId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }

        Map<String, List<PrcQuotaAwbDetail>> groupedByFlt = new LinkedHashMap<>();
        for (PrcQuotaAwbDetail row : allRows) {
            if (targetFltIds.contains(row.getFltId())) {
                groupedByFlt.computeIfAbsent(row.getFltId(), k -> new ArrayList<>()).add(row);
            }
        }

        List<PricingQuotaEnhancedDtos.EqMergedRowVO> result = new ArrayList<>();
        for (Map.Entry<String, List<PrcQuotaAwbDetail>> e : groupedByFlt.entrySet()) {
            List<PrcQuotaAwbDetail> group = e.getValue();
            PrcQuotaAwbDetail first = group.getFirst();
            List<String> policyTypes = group.stream().map(PrcQuotaAwbDetail::getPolicyType).distinct().sorted().toList();
            int totalUld = group.stream().mapToInt(r -> r.getBlnUld() != null ? r.getBlnUld() : 0).sum();
            // 关键规则：剔除 IATA 运单参与 Pivot 计算
            BigDecimal mergedPivot = group.stream()
                    .filter(r -> r.getIsIata() == null || r.getIsIata() == 0)
                    .map(r -> scale3(r.getBlnPivotWeight()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(3, RoundingMode.HALF_UP);
            BigDecimal mergedDiff = group.stream()
                    .map(r -> scale3(r.getBlnWeightDiff()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(3, RoundingMode.HALF_UP);
            BigDecimal totalActual = group.stream()
                    .map(r -> scale3(r.getActualWeight()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(3, RoundingMode.HALF_UP);
            List<String> awbs = group.stream().map(r -> r.getAwbPrefix() + "-" + r.getAwbNo()).toList();
            result.add(new PricingQuotaEnhancedDtos.EqMergedRowVO(
                    e.getKey(), first.getFlightNo(), first.getFlightDate(), policyTypes,
                    group.size(), totalUld, mergedPivot.toPlainString(), mergedDiff.toPlainString(),
                    totalActual.toPlainString(), awbs));
        }
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public byte[] exportEqCsv(LocalDate startDate, LocalDate endDate, String policyType) {
        List<PricingQuotaEnhancedDtos.EqMergedRowVO> rows = queryEqMergedRows(startDate, endDate, policyType);
        StringBuilder sb = new StringBuilder("\uFEFFfltId,flightNo,flightDate,policyTypes,awbCount,blnUld,blnPivotWeight,blnWeightDiff,actualWeight,awbNumbers\n");
        for (PricingQuotaEnhancedDtos.EqMergedRowVO r : rows) {
            sb.append(r.fltId()).append(',')
                    .append(r.flightNo()).append(',')
                    .append(r.flightDate()).append(',')
                    .append('"').append(String.join("|", r.policyTypes())).append('"').append(',')
                    .append(r.awbCount()).append(',')
                    .append(r.totalBlnUld()).append(',')
                    .append(r.mergedBlnPivotWeight()).append(',')
                    .append(r.mergedBlnWeightDiff()).append(',')
                    .append(r.totalActualWeight()).append(',')
                    .append('"').append(String.join(";", r.awbNumbers())).append('"')
                    .append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int recalculateAllPeriodAchievements() {
        List<PrcQuotaPeriodItem> items = periodItemMapper.selectList(
                new LambdaQueryWrapper<PrcQuotaPeriodItem>().eq(PrcQuotaPeriodItem::getStatus, "ACTIVE"));
        for (PrcQuotaPeriodItem item : items) {
            item.setAchievementRate(computeAchievementRate(item.getBookingCompletedWeight(), item.getPlannedWeight()));
            periodItemMapper.updateById(item);
        }
        return items.size();
    }

    private PrcPenaltyRule matchRule(List<PrcPenaltyRule> rules, PrcAgreementQuota q) {
        return rules.stream()
                .filter(r -> !StringUtils.hasText(r.getSalesPolicyCode())
                        || r.getSalesPolicyCode().equalsIgnoreCase(q.getSalesPolicyCode()))
                .findFirst().orElse(rules.isEmpty() ? null : rules.getFirst());
    }

    private BigDecimal computeAchievementRate(BigDecimal completed, BigDecimal planned) {
        BigDecimal p = scale3(planned);
        if (p.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP);
        }
        return scale3(completed).divide(p, 4, RoundingMode.HALF_UP);
    }

    private BigDecimal scale3(BigDecimal v) {
        return v != null ? v.setScale(3, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP);
    }

    private <T> T require(T entity, String label) {
        if (entity == null) {
            throw new BusinessException(404, label + "不存在");
        }
        return entity;
    }
}
