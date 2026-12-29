package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAgreementQuota;

import java.util.List;

/**
 * 协议考核量台账与消费核销服务接口。
 *
 * @author Omni-Stack Team
 */
public interface AgreementQuotaService {

    /** 分页查询协议考核量台账 */
    PageResult<PrcAgreementQuota> pageQuotas(int pageNum, int pageSize,
                                             String agentSixCode, String salesPolicyCode, String status);

    /** 查询协议考核量台账 */
    List<PrcAgreementQuota> listQuotas(String agentSixCode, String salesPolicyCode);

    /** 保存协议考核量 */
    PrcAgreementQuota saveQuota(Long id, PricingDtos.AgreementQuotaSaveRequest request);

    /** 删除协议考核量 */
    void deleteQuota(Long id);

    /** 按订舱条件匹配可用协议考核量列表 */
    List<PricingDtos.AgreementQuotaVO> checkAgreementQuotas(PricingDtos.AgreementQuotaCheckQuery query);

    /**
     * 幂等消费订舱确认/取消/删除事件，扣减或回退协议考核已完成量。
     *
     * @param payload 事件载荷
     * @return {@code true} 表示实际执行了扣减/回退，{@code false} 表示重复事件跳过或未匹配协议
     */
    boolean applyQuotaUsageIdempotent(PricingDtos.BookingQuotaEventPayload payload);
}
