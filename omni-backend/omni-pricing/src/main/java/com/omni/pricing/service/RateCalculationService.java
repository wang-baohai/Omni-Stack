package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcRateTariff;

import java.util.List;

/**
 * 阶梯运价管理与试算服务接口。
 *
 * @author Omni-Stack Team
 */
public interface RateCalculationService {

    /** 分页查询阶梯运价 */
    PageResult<PrcRateTariff> pageTariffs(int pageNum, int pageSize, String origin, String dest,
                                          String salesPolicyCode, String agentSixCode);

    /** 保存阶梯运价 */
    PrcRateTariff saveTariff(Long id, PricingDtos.RateTariffSaveRequest request);

    /** 删除阶梯运价 */
    void deleteTariff(Long id);

    /** 阶梯运价试算与多航段分摊 */
    PricingDtos.RateCalcResult calculateRate(PricingDtos.RateCalcQuery query);

    /** 匹配当前航线与条件下所有有效销售政策代码 */
    List<String> matchSalesPolicies(PricingDtos.SalesPolicyMatchQuery query);
}
