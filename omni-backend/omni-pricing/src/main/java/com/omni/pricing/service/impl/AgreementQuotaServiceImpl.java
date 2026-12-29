package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcEventInbox;
import com.omni.pricing.mapper.PrcAgreementQuotaMapper;
import com.omni.pricing.mapper.PrcEventInboxMapper;
import com.omni.pricing.service.AgreementQuotaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * 协议考核量台账与 MQ 消费核销服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgreementQuotaServiceImpl implements AgreementQuotaService {

    private static final int MAX_OPTIMISTIC_RETRIES = 3;

    private final PrcAgreementQuotaMapper quotaMapper;
    private final PrcEventInboxMapper inboxMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcAgreementQuota> pageQuotas(int pageNum, int pageSize,
                                                    String agentSixCode, String salesPolicyCode, String status) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcAgreementQuota> wrapper = buildListWrapper(agentSixCode, salesPolicyCode, status);
        Page<PrcAgreementQuota> page = quotaMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcAgreementQuota> listQuotas(String agentSixCode, String salesPolicyCode) {
        return quotaMapper.selectList(buildListWrapper(agentSixCode, salesPolicyCode, null));
    }

    private LambdaQueryWrapper<PrcAgreementQuota> buildListWrapper(String agentSixCode, String salesPolicyCode, String status) {
        LambdaQueryWrapper<PrcAgreementQuota> wrapper = new LambdaQueryWrapper<PrcAgreementQuota>()
                .orderByAsc(PrcAgreementQuota::getAgreementNo);
        if (StringUtils.hasText(agentSixCode)) {
            wrapper.eq(PrcAgreementQuota::getAgentSixCode, upper(agentSixCode));
        }
        if (StringUtils.hasText(salesPolicyCode)) {
            wrapper.eq(PrcAgreementQuota::getSalesPolicyCode, upper(salesPolicyCode));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcAgreementQuota::getStatus, upper(status));
        }
        return wrapper;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcAgreementQuota saveQuota(Long id, PricingDtos.AgreementQuotaSaveRequest request) {
        String agreementNo = request.getAgreementNo().trim();
        Long dup = quotaMapper.selectCount(new LambdaQueryWrapper<PrcAgreementQuota>()
                .eq(PrcAgreementQuota::getAgreementNo, agreementNo)
                .ne(id != null, PrcAgreementQuota::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "协议考核量编号已存在: " + agreementNo);
        }

        PrcAgreementQuota entity;
        if (id != null) {
            entity = quotaMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "协议考核量记录不存在");
            }
        } else {
            entity = new PrcAgreementQuota();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
            entity.setCompletedWeight(BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP));
            entity.setDailyActualWeight(BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP));
        }
        entity.setAgreementNo(agreementNo);
        entity.setAgentSixCode(upper(request.getAgentSixCode()));
        entity.setVipCode(StringUtils.hasText(request.getVipCode()) ? upper(request.getVipCode()) : null);
        entity.setSalesPolicyCode(upper(request.getSalesPolicyCode()));
        entity.setOrigin(upper(request.getOrigin()));
        entity.setDest(upper(request.getDest()));
        entity.setTransAirports(StringUtils.hasText(request.getTransAirports()) ? upper(request.getTransAirports()) : null);
        entity.setFlightNo(StringUtils.hasText(request.getFlightNo()) ? upper(request.getFlightNo()) : null);
        entity.setCommodityCode(StringUtils.hasText(request.getCommodityCode()) ? upper(request.getCommodityCode()) : null);
        entity.setSplCode(StringUtils.hasText(request.getSplCode()) ? upper(request.getSplCode()) : null);
        entity.setPeriodType(StringUtils.hasText(request.getPeriodType()) ? upper(request.getPeriodType()) : "WHOLEMON");
        entity.setCheckType(StringUtils.hasText(request.getCheckType()) ? request.getCheckType().trim() : "03");
        entity.setCheckDate(request.getCheckDate());
        entity.setAgreedWeight(request.getAgreedWeight().setScale(3, RoundingMode.HALF_UP));
        entity.setDailyPlannedWeight(request.getDailyPlannedWeight() != null
                ? request.getDailyPlannedWeight().setScale(3, RoundingMode.HALF_UP) : null);
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        if (id != null) {
            quotaMapper.updateById(entity);
        } else {
            quotaMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteQuota(Long id) {
        if (quotaMapper.selectById(id) == null) {
            throw new BusinessException(404, "协议考核量记录不存在");
        }
        quotaMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<PricingDtos.AgreementQuotaVO> checkAgreementQuotas(PricingDtos.AgreementQuotaCheckQuery query) {
        LocalDate date = query.getFlightDate() != null ? query.getFlightDate() : LocalDate.now();
        List<PrcAgreementQuota> candidates = findMatchingQuotas(
                query.getAgentSixCode(), query.getSalesPolicyCode(), query.getOrigin(),
                query.getDest(), date, query.getFlightNo(), query.getCommodityCode(), query.getSplCode());
        return candidates.stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean applyQuotaUsageIdempotent(PricingDtos.BookingQuotaEventPayload payload) {
        if (payload == null || !StringUtils.hasText(payload.getEventId()) || payload.getTenantId() == null) {
            throw new BusinessException(400, "考核量核销事件缺少必需字段 eventId / tenantId");
        }
        if (payload.getDeltaWeight() == null || payload.getDeltaWeight().compareTo(BigDecimal.ZERO) == 0) {
            return false;
        }

        // 先检查收件箱防重，避免重复执行扣减或回退
        Long existed = inboxMapper.selectCount(new LambdaQueryWrapper<PrcEventInbox>()
                .eq(PrcEventInbox::getTenantId, payload.getTenantId())
                .eq(PrcEventInbox::getEventId, payload.getEventId()));
        if (existed != null && existed > 0) {
            log.info("协议考核量事件已消费，幂等跳过: tenantId={}, eventId={}", payload.getTenantId(), payload.getEventId());
            return false;
        }

        PrcEventInbox inbox = new PrcEventInbox();
        inbox.setTenantId(payload.getTenantId());
        inbox.setEventId(payload.getEventId());
        inbox.setEventType(StringUtils.hasText(payload.getEventType()) ? payload.getEventType() : "booking.quota.usage");
        inbox.setPayloadSha256(sha256(payload.toString()));
        inbox.setProcessedTime(LocalDateTime.now());
        try {
            inboxMapper.insert(inbox);
        } catch (DuplicateKeyException duplicate) {
            log.info("协议考核量事件并发幂等命中: tenantId={}, eventId={}", payload.getTenantId(), payload.getEventId());
            return false;
        }

        LocalDate date = payload.getFlightDate() != null ? payload.getFlightDate() : LocalDate.now();
        List<PrcAgreementQuota> matched = findMatchingQuotas(
                payload.getAgentSixCode(), payload.getSalesPolicyCode(), payload.getOrigin(),
                payload.getDest(), date, payload.getFlightNo(), payload.getCommodityCode(), payload.getSplCode());
        if (matched.isEmpty()) {
            return false;
        }

        for (PrcAgreementQuota target : matched) {
            updateQuotaWithRetry(target.getId(), payload.getDeltaWeight());
        }
        return true;
    }

    private void updateQuotaWithRetry(Long quotaId, BigDecimal deltaWeight) {
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRIES; attempt++) {
            PrcAgreementQuota current = quotaMapper.selectById(quotaId);
            if (current == null) {
                return;
            }
            BigDecimal nextCompleted = safeZero(current.getCompletedWeight()).add(deltaWeight);
            if (nextCompleted.compareTo(BigDecimal.ZERO) < 0) {
                nextCompleted = BigDecimal.ZERO;
            }
            current.setCompletedWeight(nextCompleted.setScale(3, RoundingMode.HALF_UP));

            if ("03".equals(current.getCheckType())) {
                BigDecimal nextDaily = safeZero(current.getDailyActualWeight()).add(deltaWeight);
                if (nextDaily.compareTo(BigDecimal.ZERO) < 0) {
                    nextDaily = BigDecimal.ZERO;
                }
                current.setDailyActualWeight(nextDaily.setScale(3, RoundingMode.HALF_UP));
            }
            if (quotaMapper.updateById(current) > 0) {
                return;
            }
            log.warn("协议考核量乐观锁重试: quotaId={}, attempt={}", quotaId, attempt);
        }
        throw new BusinessException(409, "协议考核量更新并发冲突，请稍后重试: quotaId=" + quotaId);
    }

    private List<PrcAgreementQuota> findMatchingQuotas(String agentSix, String policyCode,
                                                       String origin, String dest, LocalDate date,
                                                       String flightNo, String commodityCode, String splCode) {
        if (!StringUtils.hasText(agentSix) || !StringUtils.hasText(policyCode)) {
            return List.of();
        }
        List<PrcAgreementQuota> list = quotaMapper.selectList(new LambdaQueryWrapper<PrcAgreementQuota>()
                .eq(PrcAgreementQuota::getAgentSixCode, upper(agentSix))
                .eq(PrcAgreementQuota::getSalesPolicyCode, upper(policyCode))
                .eq(PrcAgreementQuota::getStatus, "ACTIVE")
                .le(PrcAgreementQuota::getEffectiveDate, date)
                .and(w -> w.isNull(PrcAgreementQuota::getExpireDate).or().ge(PrcAgreementQuota::getExpireDate, date)));

        return list.stream()
                .filter(q -> csvContains(q.getOrigin(), origin))
                .filter(q -> csvContains(q.getDest(), dest))
                .filter(q -> !StringUtils.hasText(q.getFlightNo()) || csvContains(q.getFlightNo(), flightNo))
                .filter(q -> !StringUtils.hasText(q.getCommodityCode()) || csvContains(q.getCommodityCode(), commodityCode))
                .filter(q -> !StringUtils.hasText(q.getSplCode()) || csvContains(q.getSplCode(), splCode))
                .toList();
    }

    private boolean csvContains(String csv, String target) {
        if (!StringUtils.hasText(csv)) {
            return true;
        }
        if (!StringUtils.hasText(target)) {
            return false;
        }
        String norm = upper(target);
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .anyMatch(s -> s.equalsIgnoreCase(norm));
    }

    private PricingDtos.AgreementQuotaVO toVO(PrcAgreementQuota q) {
        BigDecimal agreed = safeZero(q.getAgreedWeight()).setScale(3, RoundingMode.HALF_UP);
        BigDecimal completed = safeZero(q.getCompletedWeight()).setScale(3, RoundingMode.HALF_UP);
        BigDecimal remPeriod = agreed.subtract(completed).setScale(3, RoundingMode.HALF_UP);
        BigDecimal dailyPlan = q.getDailyPlannedWeight() != null
                ? q.getDailyPlannedWeight().setScale(3, RoundingMode.HALF_UP) : null;
        BigDecimal dailyAct = safeZero(q.getDailyActualWeight()).setScale(3, RoundingMode.HALF_UP);
        BigDecimal remDaily = dailyPlan != null ? dailyPlan.subtract(dailyAct).setScale(3, RoundingMode.HALF_UP) : null;
        return new PricingDtos.AgreementQuotaVO(
                q.getId(), q.getAgreementNo(), q.getAgentSixCode(), q.getSalesPolicyCode(),
                q.getPeriodType(), q.getCheckType(),
                agreed.toPlainString(), completed.toPlainString(), remPeriod.toPlainString(),
                dailyPlan != null ? dailyPlan.toPlainString() : null,
                dailyAct.toPlainString(),
                remDaily != null ? remDaily.toPlainString() : null);
    }

    private BigDecimal safeZero(BigDecimal val) {
        return val != null ? val : BigDecimal.ZERO;
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
