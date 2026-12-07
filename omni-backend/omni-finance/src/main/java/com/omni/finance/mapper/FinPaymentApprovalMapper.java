package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinPaymentApproval;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 本地付款审批记录 Mapper。 */
public interface FinPaymentApprovalMapper extends BaseMapper<FinPaymentApproval> {

    /**
     * 在锁定源付款后读取并锁定该申请。
     *
     * @param tenantId 租户 ID
     * @param requestId 付款审批请求 ID
     * @return 冻结审批记录
     */
    @Select("SELECT * FROM fin_payment_approval WHERE tenant_id = #{tenantId} AND request_id = #{requestId} FOR UPDATE")
    FinPaymentApproval selectForUpdate(@Param("tenantId") Long tenantId, @Param("requestId") String requestId);
}
