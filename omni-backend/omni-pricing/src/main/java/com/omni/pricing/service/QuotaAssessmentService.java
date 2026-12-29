package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingQuotaEnhancedDtos;
import com.omni.pricing.entity.PrcPenaltyRecord;
import com.omni.pricing.entity.PrcPenaltyRule;
import com.omni.pricing.entity.PrcQuotaAdjust;
import com.omni.pricing.entity.PrcQuotaAwbDetail;
import com.omni.pricing.entity.PrcQuotaPeriodItem;
import com.omni.pricing.entity.PrcQuotaRelief;

import java.time.LocalDate;
import java.util.List;

/**
 * 考核量增强、三类调整池、空舱违约金与 EQ 清单合并导出服务接口。
 *
 * @author Omni-Stack Team
 */
public interface QuotaAssessmentService {

    List<PrcQuotaPeriodItem> listPeriodItems(Long quotaId);
    PrcQuotaPeriodItem savePeriodItem(Long id, PricingQuotaEnhancedDtos.PeriodItemSaveRequest request);

    List<PrcQuotaAwbDetail> listAwbDetails(Long quotaId, String fltId);
    /** 仅 SS 航段计入考核（带幂等防重） */
    PrcQuotaAwbDetail recordAwbUsage(PricingQuotaEnhancedDtos.QuotaAwbUsageInput input);

    List<PrcQuotaAdjust> listAdjusts(Long quotaId);
    PrcQuotaAdjust applyAdjust(PricingQuotaEnhancedDtos.QuotaAdjustRequest request);

    PageResult<PrcQuotaRelief> pageReliefs(int pageNum, int pageSize, String reliefType, String status);
    PrcQuotaRelief createRelief(PricingQuotaEnhancedDtos.QuotaReliefSaveRequest request);
    List<PrcQuotaRelief> batchActionReliefs(PricingQuotaEnhancedDtos.ReliefBatchActionRequest request);

    List<PrcPenaltyRule> listPenaltyRules();
    PrcPenaltyRule savePenaltyRule(Long id, PricingQuotaEnhancedDtos.PenaltyRuleSaveRequest request);
    void deletePenaltyRule(Long id);

    PageResult<PrcPenaltyRecord> pagePenaltyRecords(int pageNum, int pageSize, String batchNo, String status);
    /** 按 <=31 天批次生成到期空舱违约金账单 */
    List<PrcPenaltyRecord> generatePenaltyBills(PricingQuotaEnhancedDtos.PenaltyGenerateRequest request);

    /** 生成按 fltId 合并的 EQ 清单（同班闭口/开口/优选共显，剔除 IATA 参与 Pivot） */
    List<PricingQuotaEnhancedDtos.EqMergedRowVO> queryEqMergedRows(LocalDate startDate, LocalDate endDate, String policyType);
    byte[] exportEqCsv(LocalDate startDate, LocalDate endDate, String policyType);

    /** 供 XXL-JOB 调用：重算全部活跃周期达成率 */
    int recalculateAllPeriodAchievements();
}
