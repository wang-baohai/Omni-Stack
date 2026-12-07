package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinOpeningBatch;

/** 期初批次 Mapper。 */
public interface FinOpeningBatchMapper extends BaseMapper<FinOpeningBatch> {

    /** 查询同一租户账簿的原始总账期初批次。 */
    default FinOpeningBatch findInLedger(Long tenantId, Long ledgerId, String batchKey) {
        return selectOne(new LambdaQueryWrapper<FinOpeningBatch>()
                .eq(FinOpeningBatch::getTenantId, tenantId).eq(FinOpeningBatch::getLedgerId, ledgerId)
                .eq(FinOpeningBatch::getBatchKey, batchKey));
    }
}
