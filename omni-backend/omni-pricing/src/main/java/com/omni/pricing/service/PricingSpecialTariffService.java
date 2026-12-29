package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAdjustThreshold;
import com.omni.pricing.entity.PrcAwbAdditionalFee;
import com.omni.pricing.entity.PrcAwbAdjustRate;
import com.omni.pricing.entity.PrcExtraChargeRate;
import com.omni.pricing.entity.PrcGuideGenConfig;
import com.omni.pricing.entity.PrcGuideRate;
import com.omni.pricing.entity.PrcRuleBottomMatch;
import com.omni.pricing.entity.PrcRuleLinkage;
import com.omni.pricing.entity.PrcRuleMatchPriority;
import com.omni.pricing.entity.PrcRuleTactExtra;
import com.omni.pricing.entity.PrcSpecialCargoRate;
import com.omni.pricing.entity.PrcTactRate;

import java.time.LocalDate;
import java.util.List;

/**
 * TACT 公布运价、特货倍率、杂费服务费、运单账前账后调整、指导价与 4 类算价规则服务接口。
 *
 * @author Omni-Stack Team
 */
public interface PricingSpecialTariffService {

    // 1. TACT
    PageResult<PrcTactRate> pageTactRates(int pageNum, int pageSize, String di, String origin, String dest, String period);
    PrcTactRate saveTactRate(Long id, PricingSpecialDtos.TactRateSaveRequest request);
    void deleteTactRate(Long id);

    // 2. 特货 N/M 倍率
    PageResult<PrcSpecialCargoRate> pageSpecialCargoRates(int pageNum, int pageSize, String di, String splCode);
    PrcSpecialCargoRate saveSpecialCargoRate(Long id, PricingSpecialDtos.SpecialCargoSaveRequest request);
    void deleteSpecialCargoRate(Long id);

    // 3. 杂费与服务费
    PageResult<PrcExtraChargeRate> pageExtraChargeRates(int pageNum, int pageSize, String di, String extraCode, String chargeCategory);
    PrcExtraChargeRate saveExtraChargeRate(Long id, PricingSpecialDtos.ExtraChargeSaveRequest request);
    void deleteExtraChargeRate(Long id);

    // 4. 运单级账前/账后/额外费用调整 & 阈值
    PageResult<PrcAwbAdjustRate> pageAwbAdjusts(int pageNum, int pageSize, String adjustType, String awbNo);
    PrcAwbAdjustRate saveAwbAdjust(Long id, PricingSpecialDtos.AwbAdjustSaveRequest request);
    void deleteAwbAdjust(Long id);

    PageResult<PrcAwbAdditionalFee> pageAdditionalFees(int pageNum, int pageSize, String awbNo);
    PrcAwbAdditionalFee saveAdditionalFee(Long id, PricingSpecialDtos.AwbAdditionalFeeSaveRequest request);
    void deleteAdditionalFee(Long id);

    List<PrcAdjustThreshold> listAdjustThresholds(String di);
    PrcAdjustThreshold saveAdjustThreshold(Long id, PricingSpecialDtos.AdjustThresholdSaveRequest request);
    void deleteAdjustThreshold(Long id);

    // 5. 指导价与分位数滚动生成
    PageResult<PrcGuideRate> pageGuideRates(int pageNum, int pageSize, String di, String origin, String dest, String status);
    PrcGuideRate saveGuideRate(Long id, PricingSpecialDtos.GuideRateSaveRequest request);
    void deleteGuideRate(Long id);

    List<PrcGuideGenConfig> listGuideGenConfigs();
    PrcGuideGenConfig saveGuideGenConfig(Long id, PricingSpecialDtos.GuideGenConfigSaveRequest request);
    void deleteGuideGenConfig(Long id);

    /** 按分位数配置滚动生成新期次指导价并收口旧有效期（expireDate = effectiveDate - 1） */
    PricingSpecialDtos.GuideGenerateSummary generateGuideRates(LocalDate effectiveDate);

    // 6. 4 类算价规则
    List<PrcRuleMatchPriority> listMatchPriorities(String di);
    PrcRuleMatchPriority saveMatchPriority(Long id, PricingSpecialDtos.RuleMatchPrioritySaveRequest request);
    void deleteMatchPriority(Long id);

    List<PrcRuleBottomMatch> listBottomMatches(String di);
    PrcRuleBottomMatch saveBottomMatch(Long id, PricingSpecialDtos.RuleBottomMatchSaveRequest request);
    void deleteBottomMatch(Long id);

    List<PrcRuleTactExtra> listTactExtraRules(String di);
    PrcRuleTactExtra saveTactExtraRule(Long id, PricingSpecialDtos.RuleTactExtraSaveRequest request);
    void deleteTactExtraRule(Long id);

    List<PrcRuleLinkage> listLinkageRules(String di);
    PrcRuleLinkage saveLinkageRule(Long id, PricingSpecialDtos.RuleLinkageSaveRequest request);
    void deleteLinkageRule(Long id);
}
