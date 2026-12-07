package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinPayment;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 付款 Mapper。 */
public interface FinPaymentMapper extends BaseMapper<FinPayment> {

    /**
     * 锁定付款记录。
     *
     * @param tenantId 租户 ID
     * @param id 付款 ID
     * @return 付款记录
     */
    @Select("SELECT * FROM fin_payment WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted = 0 FOR UPDATE")
    FinPayment selectForUpdate(@Param("tenantId") Long tenantId, @Param("id") Long id);
}
