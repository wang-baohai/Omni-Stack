package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinBankLine;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 银行回单行 Mapper。 */
public interface FinBankLineMapper extends BaseMapper<FinBankLine> {

    /** 锁定回单行。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM fin_bank_line WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND id = #{id} AND deleted = 0 FOR UPDATE")
    FinBankLine selectForUpdate(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId, @Param("id") Long id);

    /** 按固定状态统计对账积压。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT COUNT(*) FROM fin_bank_line WHERE status = #{status} AND deleted = 0")
    long countByStatus(@Param("status") String status);
}
