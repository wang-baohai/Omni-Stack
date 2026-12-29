package com.omni.pricing.service.impl;

import com.omni.pricing.dto.PricingCalcV2Dtos;
import com.omni.pricing.service.FaceChargeSwitchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 国内运单票面价比较扣减动态开关服务实现。
 * <p>
 * 触发条件：开关开启 && 国内单（D）&& 非 BXL && 非 {@code {BJMS, BCMS, DXLD, DBLJ}} && 非 {@code *BK} 闭口包量
 * && {@code invoiceWeightCharge > mainCharge + addonCharge}。
 * 执行扣减前先捕获原始 {@code chargeScale} 与 {@code priceScale}，再计算 {@code mainCharge = invoice - addon}
 * 并同步刷新 {@code exchangeCharge}，彻底修复原仓精度互换与漏刷换算额缺陷。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
public class FaceChargeSwitchServiceImpl implements FaceChargeSwitchService {

    public static final String REDIS_SWITCH_KEY = "prc:switch:face_charge";
    public static final String REDIS_SYNC_CHANNEL = "prc:switch:face_charge:sync";

    private static final Set<String> EXCLUDED_METHS = Set.of("BJMS", "BCMS", "DXLD", "DBLJ", "BJ", "BC");

    private final StringRedisTemplate redisTemplate;
    private final AtomicBoolean enabled = new AtomicBoolean(false);
    private volatile LocalDateTime updatedAt = LocalDateTime.now();

    public FaceChargeSwitchServiceImpl(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redisTemplate = redisProvider != null ? redisProvider.getIfAvailable() : null;
        loadInitialFromRedis();
    }

    /** 供单元测试直接注入可选 Redis 模板 */
    public static FaceChargeSwitchServiceImpl withRedisTemplate(StringRedisTemplate template) {
        return new FaceChargeSwitchServiceImpl(new ObjectProvider<>() {
            @Override
            public StringRedisTemplate getObject(Object... args) {
                return template;
            }

            @Override
            public StringRedisTemplate getIfAvailable() {
                return template;
            }

            @Override
            public StringRedisTemplate getIfUnique() {
                return template;
            }

            @Override
            public StringRedisTemplate getObject() {
                return template;
            }
        });
    }

    private void loadInitialFromRedis() {
        if (redisTemplate == null) {
            return;
        }
        try {
            String val = redisTemplate.opsForValue().get(REDIS_SWITCH_KEY);
            if ("true".equalsIgnoreCase(val) || "1".equals(val)) {
                enabled.set(true);
            }
        } catch (Exception ex) {
            log.warn("初始化读取国内票面价开关失败，默认保持关闭: {}", ex.getMessage());
        }
    }

    /** {@inheritDoc} */
    @Override
    public boolean isEnabled() {
        return enabled.get();
    }

    /** {@inheritDoc} */
    @Override
    public PricingCalcV2Dtos.FaceChargeSwitchVO getStatus() {
        return new PricingCalcV2Dtos.FaceChargeSwitchVO(
                enabled.get(),
                redisTemplate != null ? "REDIS_PUBSUB_ATOMIC" : "LOCAL_ATOMIC",
                updatedAt);
    }

    /** {@inheritDoc} */
    @Override
    public PricingCalcV2Dtos.FaceChargeSwitchVO enable() {
        return setAndBroadcast(true);
    }

    /** {@inheritDoc} */
    @Override
    public PricingCalcV2Dtos.FaceChargeSwitchVO disable() {
        return setAndBroadcast(false);
    }

    /** {@inheritDoc} */
    @Override
    public PricingCalcV2Dtos.FaceChargeSwitchVO toggle() {
        return setAndBroadcast(!enabled.get());
    }

    /** {@inheritDoc} */
    @Override
    public void onSyncMessage(String payload) {
        boolean next = "true".equalsIgnoreCase(payload) || "1".equals(payload);
        enabled.set(next);
        updatedAt = LocalDateTime.now();
        log.info("接收到国内票面价开关跨节点广播: enabled={}", next);
    }

    private PricingCalcV2Dtos.FaceChargeSwitchVO setAndBroadcast(boolean next) {
        enabled.set(next);
        updatedAt = LocalDateTime.now();
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(REDIS_SWITCH_KEY, String.valueOf(next));
                redisTemplate.convertAndSend(REDIS_SYNC_CHANNEL, String.valueOf(next));
            } catch (Exception ex) {
                log.warn("写入或广播国内票面价开关状态失败（本地已生效）: {}", ex.getMessage());
            }
        }
        return getStatus();
    }

    /** {@inheritDoc} */
    @Override
    public PricingCalcV2Dtos.FaceChargeDeductionResult applyDeductionIfEligible(
            String di,
            boolean bxlFlag,
            String pricingMeth,
            String salesPolicyCode,
            BigDecimal invoiceWeightCharge,
            BigDecimal mainCharge,
            BigDecimal addonCharge,
            BigDecimal billableWeight,
            BigDecimal currentUnitPrice,
            BigDecimal exchangeRate) {

        BigDecimal safeMain = mainCharge != null ? mainCharge : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal safeAddon = addonCharge != null ? addonCharge : BigDecimal.ZERO;
        BigDecimal safeFx = exchangeRate != null && exchangeRate.compareTo(BigDecimal.ZERO) > 0
                ? exchangeRate : BigDecimal.ONE;
        BigDecimal safePrice = currentUnitPrice != null ? currentUnitPrice : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        if (!enabled.get()) {
            return notAdjusted(safeMain, safePrice, safeFx, "国内票面价比较开关关闭");
        }
        if (!"D".equalsIgnoreCase(di)) {
            return notAdjusted(safeMain, safePrice, safeFx, "非国内单不适用票面价比较扣减");
        }
        if (bxlFlag) {
            return notAdjusted(safeMain, safePrice, safeFx, "BXL运单不适用票面价扣减");
        }
        if (pricingMeth != null && EXCLUDED_METHS.contains(pricingMeth.trim().toUpperCase())) {
            return notAdjusted(safeMain, safePrice, safeFx, "排除计价方式: " + pricingMeth);
        }
        if (salesPolicyCode != null && salesPolicyCode.trim().toUpperCase().endsWith("BK")) {
            return notAdjusted(safeMain, safePrice, safeFx, "闭口包量政策不适用票面价扣减");
        }
        if (invoiceWeightCharge == null) {
            return notAdjusted(safeMain, safePrice, safeFx, "未提供票面重量运费");
        }

        BigDecimal totalFreight = safeMain.add(safeAddon);
        if (invoiceWeightCharge.compareTo(totalFreight) <= 0) {
            return notAdjusted(safeMain, safePrice, safeFx, "票面价未高于算价结果，无需扣减");
        }

        // 关键修复：修改前先捕获原始 chargeScale 与 priceScale，杜绝原仓精度互换缺陷
        int chargeScale = Math.max(safeMain.scale(), 2);
        int priceScale = Math.max(safePrice.scale(), 4);

        BigDecimal deductedMain = invoiceWeightCharge.subtract(safeAddon).setScale(chargeScale, RoundingMode.HALF_UP);
        if (deductedMain.compareTo(BigDecimal.ZERO) < 0) {
            deductedMain = BigDecimal.ZERO.setScale(chargeScale, RoundingMode.HALF_UP);
        }
        BigDecimal recalculatedUnitPrice = (billableWeight != null && billableWeight.compareTo(BigDecimal.ZERO) > 0)
                ? deductedMain.divide(billableWeight, priceScale, RoundingMode.HALF_UP)
                : safePrice.setScale(priceScale, RoundingMode.HALF_UP);

        // 同步刷新换算后金额 exchangeCharge
        BigDecimal refreshedExchangeCharge = deductedMain.add(safeAddon)
                .multiply(safeFx).setScale(chargeScale, RoundingMode.HALF_UP);

        return new PricingCalcV2Dtos.FaceChargeDeductionResult(
                true,
                deductedMain,
                recalculatedUnitPrice,
                refreshedExchangeCharge,
                "触发国内票面价比较扣减: invoice=" + invoiceWeightCharge.toPlainString()
                        + ", main=" + deductedMain.toPlainString());
    }

    private PricingCalcV2Dtos.FaceChargeDeductionResult notAdjusted(
            BigDecimal main, BigDecimal price, BigDecimal fx, String note) {
        int chargeScale = Math.max(main.scale(), 2);
        return new PricingCalcV2Dtos.FaceChargeDeductionResult(
                false, main, price, main.multiply(fx).setScale(chargeScale, RoundingMode.HALF_UP), note);
    }
}
