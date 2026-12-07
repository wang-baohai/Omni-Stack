package com.omni.inventory.mapper;

import com.omni.inventory.entity.InvStockBalance;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;

/**
 * 归零出库估值异常的首次证据。
 */
public interface InvIssueValuationExceptionMapper {

    /**
     * 保留该来源动作首次被拒绝时的账面值和预期值。
     *
     * @param balance 加锁读取的出库前库存余额
     * @param domain 出库业务来源
     * @param actionId 来源动作键
     * @param expectedValue 按移动加权成本计算的金额
     */
    @Insert("""
            INSERT INTO inv_issue_valuation_exception
              (tenant_id, legal_entity_code, warehouse_id, sku_code, source_domain, source_action_id,
               issue_quantity, average_cost, expected_value, booked_value)
            VALUES
              (#{balance.tenantId}, #{balance.legalEntityCode}, #{balance.warehouseId}, #{balance.skuCode},
               #{domain}, #{actionId}, #{balance.availableQty}, #{balance.avgCost}, #{expectedValue}, #{balance.value})
            ON DUPLICATE KEY UPDATE id = inv_issue_valuation_exception.id
            """)
    void retainRejection(@Param("balance") InvStockBalance balance,
                         @Param("domain") String domain, @Param("actionId") String actionId,
                         @Param("expectedValue") BigDecimal expectedValue);
}
