package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.finance.dto.PartnerFinanceDtos;
import com.omni.finance.entity.FinPartnerSettlementRule;
import com.omni.finance.entity.FinPaymentTerm;
import com.omni.finance.service.PaymentTermService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 付款条件与三层继承账期配置控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class PaymentTermController {

    private final PaymentTermService paymentTermService;

    /** 查询付款条件模板。 */
    @GetMapping("/payment-terms")
    @PreAuthorize("hasAuthority('finance:payment-term:list')")
    public R<List<PartnerFinanceDtos.PaymentTermVO>> listTerms() {
        return R.ok(paymentTermService.listTerms());
    }

    /** 新建付款条件模板。 */
    @PostMapping("/payment-terms")
    @PreAuthorize("hasAuthority('finance:payment-term:manage')")
    @OperLog(module = "财务-付款条件", operType = OperType.CREATE,
            entityClass = FinPaymentTerm.class, idExpr = "#result.data.id")
    public R<PartnerFinanceDtos.PaymentTermVO> createTerm(
            @Valid @RequestBody PartnerFinanceDtos.PaymentTermRequest request) {
        return R.ok(paymentTermService.createTerm(request));
    }

    /** 更新付款条件模板。 */
    @PutMapping("/payment-terms/{id}")
    @PreAuthorize("hasAuthority('finance:payment-term:manage')")
    @OperLog(module = "财务-付款条件", operType = OperType.UPDATE,
            entityClass = FinPaymentTerm.class, idExpr = "#id")
    public R<PartnerFinanceDtos.PaymentTermVO> updateTerm(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PartnerFinanceDtos.PaymentTermRequest request) {
        return R.ok(paymentTermService.updateTerm(id, request));
    }

    /** 查询三层继承账期配置。 */
    @GetMapping("/partner-settlement-rules")
    @PreAuthorize("hasAuthority('finance:payment-term:list')")
    public R<List<PartnerFinanceDtos.SettlementRuleVO>> listRules() {
        return R.ok(paymentTermService.listRules());
    }

    /** 新建三层继承账期配置。 */
    @PostMapping("/partner-settlement-rules")
    @PreAuthorize("hasAuthority('finance:payment-term:manage')")
    @OperLog(module = "财务-客商账期", operType = OperType.CREATE,
            entityClass = FinPartnerSettlementRule.class, idExpr = "#result.data.id")
    public R<PartnerFinanceDtos.SettlementRuleVO> createRule(
            @Valid @RequestBody PartnerFinanceDtos.SettlementRuleRequest request) {
        return R.ok(paymentTermService.createRule(request));
    }

    /** 更新三层继承账期配置。 */
    @PutMapping("/partner-settlement-rules/{id}")
    @PreAuthorize("hasAuthority('finance:payment-term:manage')")
    @OperLog(module = "财务-客商账期", operType = OperType.UPDATE,
            entityClass = FinPartnerSettlementRule.class, idExpr = "#id")
    public R<PartnerFinanceDtos.SettlementRuleVO> updateRule(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PartnerFinanceDtos.SettlementRuleRequest request) {
        return R.ok(paymentTermService.updateRule(id, request));
    }
}
