package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcFxRate;
import com.omni.pricing.mapper.PrcFxRateMapper;
import com.omni.pricing.service.CurrencyExchangeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;

/**
 * 运价币种汇率服务实现（30 天回溯窗口：直兑 → 逆兑 → CNY 桥接，6 位 HALF_UP）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class CurrencyExchangeServiceImpl implements CurrencyExchangeService {

    private static final int LOOKBACK_DAYS = 30;
    private static final int RATE_SCALE = 6;
    private static final String BRIDGE_CURRENCY = "CNY";

    private final PrcFxRateMapper fxRateMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcFxRate> pageRates(int pageNum, int pageSize, String fromCurrency, String toCurrency, String status) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcFxRate> wrapper = new LambdaQueryWrapper<PrcFxRate>()
                .orderByDesc(PrcFxRate::getRateDate)
                .orderByAsc(PrcFxRate::getFromCurrency, PrcFxRate::getToCurrency);
        if (StringUtils.hasText(fromCurrency)) {
            wrapper.eq(PrcFxRate::getFromCurrency, upper(fromCurrency));
        }
        if (StringUtils.hasText(toCurrency)) {
            wrapper.eq(PrcFxRate::getToCurrency, upper(toCurrency));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcFxRate::getStatus, upper(status));
        }
        Page<PrcFxRate> page = fxRateMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcFxRate saveRate(Long id, PricingMasterDataDtos.FxRateSaveRequest request) {
        String from = upper(request.getFromCurrency());
        String to = upper(request.getToCurrency());
        if (from.equals(to)) {
            throw new BusinessException(400, "源币种与目标币种不能相同: " + from);
        }
        if (request.getExchangeRate().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(400, "汇率必须大于 0");
        }
        Long dup = fxRateMapper.selectCount(new LambdaQueryWrapper<PrcFxRate>()
                .eq(PrcFxRate::getFromCurrency, from)
                .eq(PrcFxRate::getToCurrency, to)
                .eq(PrcFxRate::getRateDate, request.getRateDate())
                .ne(id != null, PrcFxRate::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "同币种对当日汇率已存在: " + from + "->" + to + " @ " + request.getRateDate());
        }

        PrcFxRate entity;
        if (id != null) {
            entity = fxRateMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "汇率记录不存在");
            }
        } else {
            entity = new PrcFxRate();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setFromCurrency(from);
        entity.setToCurrency(to);
        entity.setRateDate(request.getRateDate());
        entity.setExchangeRate(request.getExchangeRate().setScale(RATE_SCALE, RoundingMode.HALF_UP));
        entity.setSourceType(StringUtils.hasText(request.getSourceType()) ? upper(request.getSourceType()) : "MANUAL");
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);

        if (id != null) {
            fxRateMapper.updateById(entity);
        } else {
            fxRateMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRate(Long id) {
        if (fxRateMapper.selectById(id) == null) {
            throw new BusinessException(404, "汇率记录不存在");
        }
        fxRateMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PricingMasterDataDtos.FxConvertResult convert(String fromCurrency, String toCurrency,
                                                         BigDecimal amount, LocalDate asOfDate) {
        if (!StringUtils.hasText(fromCurrency) || !StringUtils.hasText(toCurrency)) {
            throw new BusinessException(400, "源币种与目标币种不能为空");
        }
        String from = upper(fromCurrency);
        String to = upper(toCurrency);
        LocalDate targetDate = asOfDate != null ? asOfDate : LocalDate.now();
        LocalDate windowStart = targetDate.minusDays(LOOKBACK_DAYS);
        BigDecimal srcAmount = amount != null ? amount : BigDecimal.ONE;

        if (from.equals(to)) {
            BigDecimal rate = BigDecimal.ONE.setScale(RATE_SCALE, RoundingMode.HALF_UP);
            return buildResult(from, to, "SAME_CURRENCY", rate, srcAmount, targetDate);
        }

        // Hop 1: 直兑 from -> to
        PrcFxRate direct = findLatestActiveRate(from, to, windowStart, targetDate);
        if (direct != null) {
            BigDecimal rate = direct.getExchangeRate().setScale(RATE_SCALE, RoundingMode.HALF_UP);
            return buildResult(from, to, "DIRECT", rate, srcAmount, direct.getRateDate());
        }

        // Hop 2: 逆兑 to -> from，取倒数 6 位 HALF_UP
        PrcFxRate inverse = findLatestActiveRate(to, from, windowStart, targetDate);
        if (inverse != null && inverse.getExchangeRate().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal rate = BigDecimal.ONE.divide(inverse.getExchangeRate(), RATE_SCALE, RoundingMode.HALF_UP);
            return buildResult(from, to, "INVERSE", rate, srcAmount, inverse.getRateDate());
        }

        // Hop 3: CNY 桥接（from -> CNY 且 CNY -> to，任一段支持逆兑）
        if (!BRIDGE_CURRENCY.equals(from) && !BRIDGE_CURRENCY.equals(to)) {
            ResolvedLeg legToCny = resolveDirectOrInverse(from, BRIDGE_CURRENCY, windowStart, targetDate);
            ResolvedLeg legFromCny = resolveDirectOrInverse(BRIDGE_CURRENCY, to, windowStart, targetDate);
            if (legToCny != null && legFromCny != null) {
                BigDecimal bridgeRate = legToCny.rate.multiply(legFromCny.rate)
                        .setScale(RATE_SCALE, RoundingMode.HALF_UP);
                LocalDate oldestLegDate = legToCny.rateDate.isBefore(legFromCny.rateDate)
                        ? legToCny.rateDate : legFromCny.rateDate;
                return buildResult(from, to, "CNY_BRIDGE", bridgeRate, srcAmount, oldestLegDate);
            }
        }

        throw new BusinessException(404, "未找到 30 天内可用汇率: " + from + "->" + to + " (基准日 " + targetDate + ")");
    }

    private ResolvedLeg resolveDirectOrInverse(String from, String to, LocalDate windowStart, LocalDate targetDate) {
        PrcFxRate direct = findLatestActiveRate(from, to, windowStart, targetDate);
        if (direct != null) {
            return new ResolvedLeg(direct.getExchangeRate().setScale(RATE_SCALE, RoundingMode.HALF_UP), direct.getRateDate());
        }
        PrcFxRate inverse = findLatestActiveRate(to, from, windowStart, targetDate);
        if (inverse != null && inverse.getExchangeRate().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal invRate = BigDecimal.ONE.divide(inverse.getExchangeRate(), RATE_SCALE, RoundingMode.HALF_UP);
            return new ResolvedLeg(invRate, inverse.getRateDate());
        }
        return null;
    }

    private PrcFxRate findLatestActiveRate(String from, String to, LocalDate windowStart, LocalDate targetDate) {
        return fxRateMapper.selectOne(new LambdaQueryWrapper<PrcFxRate>()
                .eq(PrcFxRate::getFromCurrency, from)
                .eq(PrcFxRate::getToCurrency, to)
                .eq(PrcFxRate::getStatus, "ACTIVE")
                .ge(PrcFxRate::getRateDate, windowStart)
                .le(PrcFxRate::getRateDate, targetDate)
                .orderByDesc(PrcFxRate::getRateDate)
                .last("LIMIT 1"));
    }

    private PricingMasterDataDtos.FxConvertResult buildResult(String from, String to, String hopMode,
                                                              BigDecimal rate, BigDecimal sourceAmount,
                                                              LocalDate effectiveDate) {
        BigDecimal converted = sourceAmount.multiply(rate).setScale(4, RoundingMode.HALF_UP);
        return new PricingMasterDataDtos.FxConvertResult(
                from, to, hopMode, rate.toPlainString(),
                sourceAmount.setScale(4, RoundingMode.HALF_UP).toPlainString(),
                converted.toPlainString(), effectiveDate);
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }

    private record ResolvedLeg(BigDecimal rate, LocalDate rateDate) {
    }
}
