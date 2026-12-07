package com.omni.finance.service.impl;

import com.omni.finance.entity.FinDepreciationPlan;
import com.omni.finance.entity.FinFixedAsset;
import com.omni.finance.mapper.FinDepreciationPlanMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;

/** 按既有直线法产生固定资产的期间计划。 */
@Component
@RequiredArgsConstructor
class FixedAssetPlanWriter {

    private final FinDepreciationPlanMapper plans;

    void write(FinFixedAsset asset, YearMonth start, int periods, BigDecimal depreciable) {
        BigDecimal monthly = depreciable.divide(BigDecimal.valueOf(periods), 2, RoundingMode.HALF_UP);
        BigDecimal remaining = depreciable.setScale(2, RoundingMode.UNNECESSARY);
        for (int index = 0; index < periods; index++) {
            YearMonth period = start.plusMonths(index);
            BigDecimal amount = index == periods - 1 ? remaining : monthly.min(remaining);
            FinDepreciationPlan plan = new FinDepreciationPlan();
            plan.setTenantId(asset.getTenantId());
            plan.setLedgerId(asset.getLedgerId());
            plan.setFixedAssetId(asset.getId());
            plan.setPeriodCode(period.toString());
            plan.setAmount(amount);
            plan.setStatus("PLANNED");
            plan.setActionKey("DEP:" + asset.getAssetNo() + ":" + period);
            plan.setVersion(0);
            plan.setDeleted(0);
            plan.setCreateBy(asset.getCreateBy());
            plan.setUpdateBy(asset.getCreateBy());
            plans.insert(plan);
            remaining = remaining.subtract(amount);
        }
    }
}
