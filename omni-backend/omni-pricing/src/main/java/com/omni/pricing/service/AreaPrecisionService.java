package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAreaPrecision;

import java.math.BigDecimal;

/**
 * 区域与币种计费精度服务接口（支持 PRICE/CHARGE/EXTRA/HANDLE 四类场景多级回退）。
 *
 * @author Omni-Stack Team
 */
public interface AreaPrecisionService {

    /** 分页查询区域精度配置 */
    PageResult<PrcAreaPrecision> pagePrecisions(int pageNum, int pageSize, String areaCode, String currencyCode, String sceneType);

    /** 保存区域精度配置 */
    PrcAreaPrecision savePrecision(Long id, PricingMasterDataDtos.AreaPrecisionSaveRequest request);

    /** 删除区域精度配置 */
    void deletePrecision(Long id);

    /** 按 (area, currency, scene) → (area, *, scene) → (GLOBAL, currency, scene) → (GLOBAL, *, scene) 解析精度规则 */
    PricingMasterDataDtos.PrecisionRule resolvePrecision(String areaCode, String currencyCode, String sceneType);

    /** 按解析后的精度规则对金额/单价执行精确舍入 */
    BigDecimal round(String areaCode, String currencyCode, String sceneType, BigDecimal value);
}
