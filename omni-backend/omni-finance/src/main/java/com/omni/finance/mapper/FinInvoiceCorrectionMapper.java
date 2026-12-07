package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinInvoiceCorrection;
import org.apache.ibatis.annotations.Mapper;

/** 供应商账单更正留痕的数据访问。 */
@Mapper
public interface FinInvoiceCorrectionMapper extends BaseMapper<FinInvoiceCorrection> {
}
