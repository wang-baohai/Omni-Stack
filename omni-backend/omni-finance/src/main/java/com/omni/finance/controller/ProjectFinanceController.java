package com.omni.finance.controller;

import com.omni.common.core.result.R;
import com.omni.finance.dto.ProjectFinanceDtos;
import com.omni.finance.service.ProjectFinanceService;
import com.omni.finance.service.ProjectPaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 项目费控与盈利控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class ProjectFinanceController {

    private final ProjectFinanceService projectFinanceService;
    private final ProjectPaymentService projectPayments;

    /** 创建费用申请。 */
    @PostMapping("/project-expenses")
    @PreAuthorize("hasAuthority('finance:expense:create')")
    public R<ProjectFinanceDtos.ExpenseView> createExpense(
            @Valid @RequestBody ProjectFinanceDtos.ExpenseRequest request) {
        return R.ok(projectFinanceService.createExpense(request));
    }

    /** 查询项目费用。 */
    @GetMapping("/project-expenses")
    @PreAuthorize("hasAuthority('finance:read')")
    public R<List<ProjectFinanceDtos.ExpenseView>> expenses(
            @RequestParam @Positive Long projectId) {
        return R.ok(projectFinanceService.expenses(projectId));
    }

    /** 创建借支。 */
    @PostMapping("/project-advances")
    @PreAuthorize("hasAuthority('finance:advance:create')")
    public R<ProjectFinanceDtos.AdvanceView> createAdvance(
            @Valid @RequestBody ProjectFinanceDtos.AdvanceRequest request) {
        return R.ok(projectFinanceService.createAdvance(request));
    }

    /** 查询项目借支。 */
    @GetMapping("/project-advances")
    @PreAuthorize("hasAuthority('finance:read')")
    public R<List<ProjectFinanceDtos.AdvanceView>> advances(
            @RequestParam @Positive Long projectId) {
        return R.ok(projectFinanceService.advances(projectId));
    }

    /** 借支支付。 */
    @PostMapping("/project-advances/{id}/pay")
    @PreAuthorize("hasAuthority('finance:advance:pay')")
    public R<ProjectFinanceDtos.AdvanceView> payAdvance(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ProjectFinanceDtos.AdvancePayRequest request) {
        return R.ok(projectFinanceService.payAdvance(id, request));
    }

    /** 提交已核准借支的固定付款审批。 */
    @PostMapping("/project-advances/{id}/payment-approval")
    @PreAuthorize("hasAuthority('finance:project-payment:submit')")
    public R<ProjectFinanceDtos.PaymentView> submitAdvancePayment(
            @PathVariable @Positive Long id, @Valid @RequestBody ProjectFinanceDtos.PaymentSubmitRequest request) {
        return R.ok(projectPayments.submit(ProjectFinanceDtos.PaymentDocument.PROJECT_ADVANCE, id, request));
    }

    /** 创建报销。 */
    @PostMapping("/project-reimbursements")
    @PreAuthorize("hasAuthority('finance:reimbursement:create')")
    public R<ProjectFinanceDtos.ReimbursementView> createReimbursement(
            @Valid @RequestBody ProjectFinanceDtos.ReimbursementRequest request) {
        return R.ok(projectFinanceService.createReimbursement(request));
    }

    /** 查询项目报销。 */
    @GetMapping("/project-reimbursements")
    @PreAuthorize("hasAuthority('finance:read')")
    public R<List<ProjectFinanceDtos.ReimbursementView>> reimbursements(
            @RequestParam @Positive Long projectId) {
        return R.ok(projectFinanceService.reimbursements(projectId));
    }

    /** 提交核准及核销后的报销净额付款审批。 */
    @PostMapping("/project-reimbursements/{id}/payment-approval")
    @PreAuthorize("hasAuthority('finance:project-payment:submit')")
    public R<ProjectFinanceDtos.PaymentView> submitReimbursementPayment(
            @PathVariable @Positive Long id, @Valid @RequestBody ProjectFinanceDtos.PaymentSubmitRequest request) {
        return R.ok(projectPayments.submit(ProjectFinanceDtos.PaymentDocument.PROJECT_REIMBURSEMENT, id, request));
    }

    /** 登记已批准报销净额的实际出账。 */
    @PostMapping("/project-reimbursements/{id}/pay")
    @PreAuthorize("hasAuthority('finance:reimbursement:pay')")
    public R<ProjectFinanceDtos.PaymentView> payReimbursement(
            @PathVariable @Positive Long id, @Valid @RequestBody ProjectFinanceDtos.AdvancePayRequest request) {
        return R.ok(projectPayments.confirm(ProjectFinanceDtos.PaymentDocument.PROJECT_REIMBURSEMENT, id, request));
    }

    /** 查看项目付款、业务核准与现金凭证。 */
    @GetMapping("/project-payments")
    @PreAuthorize("hasAuthority('finance:project-payment:list')")
    public R<List<ProjectFinanceDtos.PaymentView>> projectPayments(@RequestParam @Positive Long projectId) {
        return R.ok(projectPayments.list(projectId));
    }

    /** 登记项目收入。 */
    @PostMapping("/project-revenues")
    @PreAuthorize("hasAuthority('finance:project-revenue:create')")
    public R<Void> registerRevenue(
            @Valid @RequestBody ProjectFinanceDtos.RevenueRequest request) {
        projectFinanceService.registerRevenue(request);
        return R.ok();
    }

    /** 项目盈利。 */
    @GetMapping("/project-profit")
    @PreAuthorize("hasAuthority('finance:project-profit:read')")
    public R<ProjectFinanceDtos.ProfitView> profit(
            @RequestParam @Positive Long projectId,
            @RequestParam String period) {
        return R.ok(projectFinanceService.profit(
                com.omni.common.service.identity.ServiceIdentityContext.requireTenantId(),
                projectId, period));
    }
}
