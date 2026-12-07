package com.omni.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.inventory.entity.InvStockBalance;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

/**
 * 库存余额 Mapper。
 *
 * @author Omni-Stack Team
 */
public interface InvStockBalanceMapper extends BaseMapper<InvStockBalance> {

    /** 锁定库存余额行。 */
    @Select("""
            SELECT * FROM inv_stock_balance
            WHERE tenant_id = #{tenantId} AND legal_entity_code = #{legalEntityCode}
              AND warehouse_id = #{warehouseId} AND sku_code = #{skuCode}
            FOR UPDATE
            """)
    InvStockBalance selectForUpdate(@Param("tenantId") Long tenantId,
                                    @Param("legalEntityCode") String legalEntityCode,
                                    @Param("warehouseId") Long warehouseId,
                                    @Param("skuCode") String skuCode);

    /** 占用可用量。 */
    @Update("""
            UPDATE inv_stock_balance
            SET reserved_qty = reserved_qty + #{quantity}, version = version + 1
            WHERE tenant_id = #{tenantId} AND legal_entity_code = #{legalEntityCode}
              AND warehouse_id = #{warehouseId} AND sku_code = #{skuCode}
              AND available_qty - reserved_qty >= #{quantity}
            """)
    int reserve(@Param("tenantId") Long tenantId,
                @Param("legalEntityCode") String legalEntityCode,
                @Param("warehouseId") Long warehouseId,
                @Param("skuCode") String skuCode,
                @Param("quantity") BigDecimal quantity);

    /** 释放占用量。 */
    @Update("""
            UPDATE inv_stock_balance
            SET reserved_qty = reserved_qty - #{quantity}, version = version + 1
            WHERE tenant_id = #{tenantId} AND legal_entity_code = #{legalEntityCode}
              AND warehouse_id = #{warehouseId} AND sku_code = #{skuCode}
              AND reserved_qty >= #{quantity}
            """)
    int releaseReserved(@Param("tenantId") Long tenantId,
                        @Param("legalEntityCode") String legalEntityCode,
                        @Param("warehouseId") Long warehouseId,
                        @Param("skuCode") String skuCode,
                        @Param("quantity") BigDecimal quantity);

    /** 出库扣减可用量与价值，并校验不超卖。 */
    @Update("""
            UPDATE inv_stock_balance
            SET available_qty = available_qty - #{quantity},
                value = value - #{cost},
                version = version + 1
            WHERE tenant_id = #{tenantId} AND legal_entity_code = #{legalEntityCode}
              AND warehouse_id = #{warehouseId} AND sku_code = #{skuCode}
              AND available_qty >= #{quantity} AND value >= #{cost}
            """)
    int issue(@Param("tenantId") Long tenantId,
              @Param("legalEntityCode") String legalEntityCode,
              @Param("warehouseId") Long warehouseId,
              @Param("skuCode") String skuCode,
              @Param("quantity") BigDecimal quantity,
              @Param("cost") BigDecimal cost);
}
