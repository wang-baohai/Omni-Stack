package com.omni.finance.service;

import com.omni.finance.dto.PartnerFinanceDtos;

import java.util.List;

/**
 * 付款条件与三层继承账期配置服务。
 *
 * @author Omni-Stack Team
 */
public interface PaymentTermService {

    /** 查询付款条件模板。 */
    List<PartnerFinanceDtos.PaymentTermVO> listTerms();

    /** 新建付款条件模板。 */
    PartnerFinanceDtos.PaymentTermVO createTerm(PartnerFinanceDtos.PaymentTermRequest request);

    /** 更新付款条件模板。 */
    PartnerFinanceDtos.PaymentTermVO updateTerm(Long id, PartnerFinanceDtos.PaymentTermRequest request);

    /** 查询三层账期配置。 */
    List<PartnerFinanceDtos.SettlementRuleVO> listRules();

    /** 新建账期配置。 */
    PartnerFinanceDtos.SettlementRuleVO createRule(PartnerFinanceDtos.SettlementRuleRequest request);

    /** 更新账期配置。 */
    PartnerFinanceDtos.SettlementRuleVO updateRule(Long id, PartnerFinanceDtos.SettlementRuleRequest request);
}
