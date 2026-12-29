package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAwbStockRange;

import java.util.List;

/**
 * 112 运单票证池服务接口。
 *
 * @author Omni-Stack Team
 */
public interface AwbStockService {

    /** 分页查询票证号段列表 */
    PageResult<PrcAwbStockRange> pageRanges(int pageNum, int pageSize, String agentSixCode, String di, String status);

    /** 查询票证号段列表 */
    List<PrcAwbStockRange> listRanges(String agentSixCode, String di);

    /** 保存票证号段（含号段重叠防冲突校验） */
    PrcAwbStockRange saveRange(Long id, PricingDtos.AwbStockRangeSaveRequest request);

    /** 删除票证号段 */
    void deleteRange(Long id);

    /** 校验 8 位运单号 Mod7、代理归属、DI 属性与启用状态 */
    PricingDtos.AwbValidateResult validateAwb(PricingDtos.AwbValidateRequest request);
}
