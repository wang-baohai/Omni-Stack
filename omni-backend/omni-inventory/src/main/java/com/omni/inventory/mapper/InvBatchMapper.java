package com.omni.inventory.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.inventory.entity.InvBatch;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 库存批次 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface InvBatchMapper extends BaseMapper<InvBatch> {

    /** 以固定顺序锁定已核验租户、法人和仓库中的领退料批次。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            <script>
            SELECT * FROM inv_batch
            WHERE tenant_id = #{tenantId} AND legal_entity_code = #{legalEntityCode}
              AND warehouse_id = #{warehouseId} AND sku_code = #{skuCode} AND deleted = 0
            <if test="batchNo != null">
              AND batch_no = #{batchNo}
            </if>
            <if test="batchIds != null">
              AND id IN
              <foreach collection="batchIds" item="batchId" open="(" separator="," close=")">
                #{batchId}
              </foreach>
            </if>
            ORDER BY id ASC FOR UPDATE
            </script>
            """)
    List<InvBatch> lockProductionBatches(@Param("tenantId") Long tenantId,
                                         @Param("legalEntityCode") String legalEntityCode,
                                         @Param("warehouseId") Long warehouseId,
                                         @Param("skuCode") String skuCode,
                                         @Param("batchNo") String batchNo,
                                         @Param("batchIds") List<Long> batchIds);
}
