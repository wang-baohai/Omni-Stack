package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinBudget;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

/**
 * 预算额度 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FinBudgetMapper extends BaseMapper<FinBudget> {

    /** 原子占用预算。 */
    @Update("""
            UPDATE fin_budget
            SET occupied_amount = occupied_amount + #{amount}, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{budgetId}
              AND amount - occupied_amount >= #{amount} AND deleted = 0
            """)
    int occupy(@Param("tenantId") Long tenantId,
               @Param("budgetId") Long budgetId,
               @Param("amount") BigDecimal amount);

    /** 原子释放预算。 */
    @Update("""
            UPDATE fin_budget
            SET occupied_amount = occupied_amount - #{amount}, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{budgetId}
              AND occupied_amount >= #{amount} AND deleted = 0
            """)
    int release(@Param("tenantId") Long tenantId,
                @Param("budgetId") Long budgetId,
                @Param("amount") BigDecimal amount);
}
