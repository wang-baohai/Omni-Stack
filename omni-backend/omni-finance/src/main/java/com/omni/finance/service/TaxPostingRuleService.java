package com.omni.finance.service;

import com.omni.finance.dto.TaxPostingRuleDtos;
import com.omni.finance.entity.FinLedger;

import java.time.LocalDate;
import java.util.List;

/** 发布及读取外部票据过账的专用会计规则。 */
public interface TaxPostingRuleService {
    /** 获取当前授权账簿的最近发布版本。 */
    List<TaxPostingRuleDtos.View> list();

    /** 发布有批准引用的会计规则，同版本同内容重放返回原结果。 */
    TaxPostingRuleDtos.View publish(TaxPostingRuleDtos.Publish command);

    /** 核对账簿、平台及票据会计日的有效方向与科目。 */
    Effective effective(FinLedger ledger, String provider, LocalDate date, boolean purchase);

    /** 使用原采购凭证冻结的规则核实红字沿用的进项税科目。 */
    Effective frozenPurchase(FinLedger ledger, String provider, String ruleVersion, String approvalRef);

    /** 准许过账时使用的专用规则版本与税额科目。 */
    record Effective(int version, String accountCode, String approvalRef) {
    }
}
