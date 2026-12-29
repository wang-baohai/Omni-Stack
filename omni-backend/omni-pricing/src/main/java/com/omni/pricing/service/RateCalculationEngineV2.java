package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingCalcV2Dtos;
import com.omni.pricing.entity.PrcFreightCalcLog;
import com.omni.pricing.entity.PrcRateAbnormal;

/**
 * 新一代核心算价引擎 v2、批量重算、结构化追踪日志与异常队列服务接口。
 *
 * @author Omni-Stack Team
 */
public interface RateCalculationEngineV2 {

    /** 执行新一代 6 步短路算价引擎 v2（含多段 Add-on、杂费、佣金、票面开关、30 天三跳汇率与追踪落盘） */
    PricingCalcV2Dtos.RateCalcV2Result calculate(PricingCalcV2Dtos.RateCalcV2Request request);

    /** 批量/单票重算 */
    PricingCalcV2Dtos.BatchRecalcResult batchRecalculate(PricingCalcV2Dtos.BatchRecalcRequest request);

    /** 分页查询算价追踪日志（6 页签诊断器列表） */
    PageResult<PrcFreightCalcLog> pageCalcLogs(int pageNum, int pageSize, String awbNo, String matchedRateType, String calcStatus);

    /** 按 traceId 查询单条完整算价追踪日志 */
    PrcFreightCalcLog getCalcLogByTraceId(String traceId);

    /** 分页查询算价异常队列 */
    PageResult<PrcRateAbnormal> pageAbnormals(int pageNum, int pageSize, String abnormalType, String status, String awbNo);

    /** 手工消除/忽略异常 */
    PrcRateAbnormal resolveAbnormal(Long id, PricingCalcV2Dtos.AbnormalResolveRequest request);

    /** 一键重算异常（重放原始请求快照，成功后自动置 RESOLVED） */
    PricingCalcV2Dtos.RateCalcV2Result recalcAbnormal(Long id);
}
