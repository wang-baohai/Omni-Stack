package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinPeriod;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/** 期间 Mapper。 */
public interface FinPeriodMapper extends BaseMapper<FinPeriod> {

    /**
     * 锁定过账日所属的会计期间。在同一事务检查状态并完成过账。
     *
     * @param tenantId 租户
     * @param ledgerId 账簿
     * @param date 过账日
     * @return 匹配的期间
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT * FROM fin_period
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND deleted = 0
              AND start_date <= #{date} AND end_date >= #{date}
            ORDER BY id LIMIT 1 FOR UPDATE
            """)
    FinPeriod lockByDate(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                         @Param("date") LocalDate date);

    /** 按时间顺序锁住所选切换日及以后的所有既有账期。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT * FROM fin_period
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND deleted = 0 AND end_date >= #{date}
            ORDER BY start_date, id FOR UPDATE
            """)
    List<FinPeriod> lockFromDate(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                                 @Param("date") LocalDate date);

    /**
     * 锁定待关账或正在关账的会计期间。
     *
     * @param tenantId 租户
     * @param ledgerId 账簿
     * @param periodCode 期间代码
     * @return 匹配的期间
     */
    default FinPeriod lockByCode(Long tenantId, Long ledgerId, String periodCode) {
        return selectOne(new LambdaQueryWrapper<FinPeriod>()
                .eq(FinPeriod::getTenantId, tenantId)
                .eq(FinPeriod::getLedgerId, ledgerId)
                .eq(FinPeriod::getPeriodCode, periodCode)
                .last("FOR UPDATE"));
    }
}
