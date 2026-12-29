package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcFxRate;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 运价币种汇率服务接口（支持 30 天窗口直兑 → 逆兑 → CNY 桥接三跳解析，6 位 HALF_UP）。
 *
 * @author Omni-Stack Team
 */
public interface CurrencyExchangeService {

    /** 分页查询汇率列表 */
    PageResult<PrcFxRate> pageRates(int pageNum, int pageSize, String fromCurrency, String toCurrency, String status);

    /** 保存汇率 */
    PrcFxRate saveRate(Long id, PricingMasterDataDtos.FxRateSaveRequest request);

    /** 删除汇率 */
    void deleteRate(Long id);

    /**
     * 按 30 天回溯窗口执行三跳汇率解析与金额换算（直兑 → 逆兑 → CNY 桥接）。
     *
     * @param fromCurrency 源币种
     * @param toCurrency   目标币种
     * @param amount       待换算金额（可为空，默认按 1.0000 试算）
     * @param asOfDate     业务参考日期（可为空，默认当日）
     * @return 汇率解析与换算结果
     */
    PricingMasterDataDtos.FxConvertResult convert(String fromCurrency, String toCurrency,
                                                  BigDecimal amount, LocalDate asOfDate);
}
