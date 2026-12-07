package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinStocktakePending;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

/** 盘点待处理子账及运行侧汇总。 */
@Mapper
public interface FinStocktakePendingMapper extends BaseMapper<FinStocktakePending> {

    /** 运行指标仅汇总当前待处理笔数，业务查询另按租户和账簿约束。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT COUNT(*) FROM fin_stocktake_pending WHERE status = 'PENDING' AND direction = #{direction}")
    long countPending(@Param("direction") String direction);

    /** 运行指标严格按币种汇总待处理金额。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT COALESCE(SUM(pending_amount), 0)
              FROM fin_stocktake_pending
             WHERE status = 'PENDING' AND direction = #{direction} AND currency_code = #{currency}
            """)
    BigDecimal totalPending(@Param("direction") String direction, @Param("currency") String currency);
}
