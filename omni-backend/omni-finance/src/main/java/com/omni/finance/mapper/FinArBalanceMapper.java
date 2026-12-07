package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinArBalance;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/** 未清应收 Mapper。 */
public interface FinArBalanceMapper extends BaseMapper<FinArBalance> {

    /** 按伙伴锁定未清应收（固定顺序）。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM fin_ar_balance WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} "
            + "AND partner_id = #{partnerId} AND status = 'OPEN' AND outstanding_amount > 0 AND deleted = 0 "
            + "AND (opening_date IS NULL OR opening_date <= #{receiptDate}) "
            + "ORDER BY id FOR UPDATE")
    List<FinArBalance> selectOpenForUpdate(@Param("tenantId") Long tenantId,
                                           @Param("ledgerId") Long ledgerId,
                                           @Param("partnerId") Long partnerId,
                                           @Param("receiptDate") LocalDate receiptDate);

    /** 锁定单个未清应收。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM fin_ar_balance WHERE tenant_id = #{tenantId} AND id = #{id} FOR UPDATE")
    FinArBalance selectForUpdate(@Param("tenantId") Long tenantId, @Param("id") Long id);
}
