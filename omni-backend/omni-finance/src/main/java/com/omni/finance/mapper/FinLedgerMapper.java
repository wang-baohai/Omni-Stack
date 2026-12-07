package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinLedger;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/** 账簿 Mapper。 */
public interface FinLedgerMapper extends BaseMapper<FinLedger> {

    /** 在已有期间锁下读取生效的账簿切换状态。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT cutover_key, opening_date, status FROM fin_opening_cutover
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND opening_date <= #{date}
            FOR SHARE
            """)
    OpeningGuard lockOpeningGuard(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                                  @Param("date") LocalDate date);

    /** 读取已启用切换后的交易核对起点。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT opening_date FROM fin_opening_cutover
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND status = 'ACTIVE'
              AND opening_date <= #{date}
            """)
    LocalDate activeOpeningDate(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                                @Param("date") LocalDate date);

    /** 过账需要的切换状态和日期。 */
    record OpeningGuard(String cutoverKey, LocalDate openingDate, String status) {
    }
}
