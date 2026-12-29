package com.omni.pricing.service;

import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcRateTemplateL1;
import com.omni.pricing.entity.PrcRateTemplateL2;

import java.util.List;

/**
 * 二级运价元数据模板服务接口。
 *
 * @author Omni-Stack Team
 */
public interface RateTemplateService {

    /** 查询一级/二级运价模板树 */
    List<PricingAgreementDtos.TemplateTreeVO> listTemplateTree(String di, String status);

    /** 保存一级模板 */
    PrcRateTemplateL1 saveL1(Long id, PricingAgreementDtos.TemplateL1SaveRequest request);

    /** 删除一级模板（若存在有效二级模板则拒绝） */
    void deleteL1(Long id);

    /** 保存二级计价模板 */
    PrcRateTemplateL2 saveL2(Long id, PricingAgreementDtos.TemplateL2SaveRequest request);

    /** 删除二级计价模板 */
    void deleteL2(Long id);
}
