package com.omni.pricing.service;

import com.omni.pricing.dto.PricingCalcV2Dtos;

import java.math.BigDecimal;

/**
 * 国内运单票面价比较扣减动态开关服务（Redis + Pub/Sub + 本地 AtomicBoolean 零开销读）。
 *
 * @author Omni-Stack Team
 */
public interface FaceChargeSwitchService {

    /** 当前是否开启国内票面价比较扣减（默认关闭） */
    boolean isEnabled();

    /** 查询开关状态视图 */
    PricingCalcV2Dtos.FaceChargeSwitchVO getStatus();

    /** 开启并广播全节点 */
    PricingCalcV2Dtos.FaceChargeSwitchVO enable();

    /** 关闭并广播全节点 */
    PricingCalcV2Dtos.FaceChargeSwitchVO disable();

    /** 翻转开关状态并广播全节点 */
    PricingCalcV2Dtos.FaceChargeSwitchVO toggle();

    /** 接收跨节点 Pub/Sub 同步消息更新本地 AtomicBoolean */
    void onSyncMessage(String payload);

    /**
     * 执行国内票面价比较扣减（修复原仓先覆写 charge 再取 scale 的缺陷，同时刷新 exchangeCharge）。
     */
    PricingCalcV2Dtos.FaceChargeDeductionResult applyDeductionIfEligible(
            String di,
            boolean bxlFlag,
            String pricingMeth,
            String salesPolicyCode,
            BigDecimal invoiceWeightCharge,
            BigDecimal mainCharge,
            BigDecimal addonCharge,
            BigDecimal billableWeight,
            BigDecimal currentUnitPrice,
            BigDecimal exchangeRate);
}
