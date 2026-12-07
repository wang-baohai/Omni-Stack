package com.omni.manufacturing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.manufacturing.entity.ManufacturingWorkOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** {@link ManufacturingWorkOrder} 数据访问。 */
@Mapper
public interface ManufacturingWorkOrderMapper extends BaseMapper<ManufacturingWorkOrder> {

    /** 锁定工单行，串行化累计量校验。 */
    @Select("""
            SELECT * FROM manufacturing_work_order
            WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted = 0
            FOR UPDATE
            """)
    ManufacturingWorkOrder selectForUpdate(@Param("tenantId") Long tenantId,
                                           @Param("id") Long id);
}
