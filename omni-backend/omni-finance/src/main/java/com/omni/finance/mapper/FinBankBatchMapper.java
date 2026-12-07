package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinBankBatch;

/** 银行批次 Mapper。 */
public interface FinBankBatchMapper extends BaseMapper<FinBankBatch> {
    /** 统计待处置的冲突文件。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT COUNT(*) FROM fin_bank_batch WHERE status = 'DIFFERENCE' AND deleted = 0")
    long countUnresolved();
}
