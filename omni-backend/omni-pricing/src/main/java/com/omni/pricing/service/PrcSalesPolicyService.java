package com.omni.pricing.service;

import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcSalesPolicy;

import java.util.List;
import java.util.Map;

/**
 * 销售政策服务接口。
 *
 * @author Omni-Stack Team
 */
public interface PrcSalesPolicyService {

    /** 查询销售政策列表 */
    List<PrcSalesPolicy> listPolicies(String applyType, String status);

    /** 保存销售政策 */
    PrcSalesPolicy savePolicy(Long id, PricingDtos.SalesPolicySaveRequest request);

    /** 删除销售政策 */
    void deletePolicy(Long id);

    /** 按 112 / SPA 分组返回有效基础销售政策 */
    Map<String, List<PricingDtos.SalesPolicyVO>> listBasePoliciesGrouped();
}
