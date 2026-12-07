package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinApBalance;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 未清应付 Mapper。 */
public interface FinApBalanceMapper extends BaseMapper<FinApBalance> {

    /**
     * 锁定指定账单的未清应付。
     *
     * @param tenantId 租户 ID
     * @param invoiceId 账单 ID
     * @return 未清应付
     */
    @Select("SELECT * FROM fin_ap_balance WHERE tenant_id = #{tenantId} "
            + "AND invoice_id = #{invoiceId} FOR UPDATE")
    FinApBalance selectForUpdateByInvoice(@Param("tenantId") Long tenantId,
                                          @Param("invoiceId") Long invoiceId);
}
