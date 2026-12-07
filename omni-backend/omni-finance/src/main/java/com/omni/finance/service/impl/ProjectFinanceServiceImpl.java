package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.ProjectInternalClient;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.ProjectFinanceDtos;
import com.omni.finance.entity.FinAdvance;
import com.omni.finance.entity.FinAdvanceWriteOff;
import com.omni.finance.entity.FinExpenseRequest;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinProjectCost;
import com.omni.finance.entity.FinReimbursement;
import com.omni.finance.mapper.FinAdvanceMapper;
import com.omni.finance.mapper.FinAdvanceWriteOffMapper;
import com.omni.finance.mapper.FinExpenseRequestMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinProjectCostMapper;
import com.omni.finance.mapper.FinReimbursementMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.ProjectFinanceService;
import com.omni.finance.service.ProjectPaymentService;
import com.omni.finance.service.ProjectProfitAccess;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 项目费控与盈利实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectFinanceServiceImpl implements ProjectFinanceService {

    private static final String EXPENSE_TYPE = "PROJECT_EXPENSE";
    private static final String ADVANCE_TYPE = "PROJECT_ADVANCE";
    private static final String REIMBURSEMENT_TYPE = "PROJECT_REIMBURSEMENT";

    private final FinExpenseRequestMapper expenseMapper;
    private final FinAdvanceMapper advanceMapper;
    private final FinReimbursementMapper reimbursementMapper;
    private final FinAdvanceWriteOffMapper writeOffMapper;
    private final FinProjectCostMapper projectCostMapper;
    private final FinLedgerMapper ledgerMapper;
    private final LedgerPostingService ledgerPostingService;
    private final WorkflowStartClient workflowStartClient;
    private final ProjectInternalClient projectInternalClient;
    private final ProjectProfitAccess projectProfitAccess;
    private final ProjectPaymentAccess projectPaymentAccess;
    private final ProjectPaymentService projectPayments;
    private final ProjectProfitAccounting profitAccounting;

    @Value("${omni.finance.project-expense-model-version-id:2}")
    private Long expenseModelVersionId = 2L;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectFinanceDtos.ExpenseView createExpense(
            ProjectFinanceDtos.ExpenseRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinExpenseRequest existing = expenseMapper.selectOne(
                new LambdaQueryWrapper<FinExpenseRequest>()
                        .eq(FinExpenseRequest::getTenantId, tenantId)
                        .eq(FinExpenseRequest::getSourceActionId, request.getActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return expenseView(existing);
        }
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        FinExpenseRequest expense = new FinExpenseRequest();
        expense.setTenantId(tenantId);
        expense.setLegalEntityCode("LE-PILOT-01");
        expense.setProjectId(request.getProjectId());
        expense.setExpenseNo("EXP-" + trimKey(request.getActionId()));
        expense.setApplicantUserId(identity.userId());
        expense.setExpenseType(request.getExpenseType());
        expense.setAmount(positive(request.getAmount(), "费用金额"));
        expense.setCurrencyCode(request.getCurrencyCode() == null
                ? "CNY" : request.getCurrencyCode());
        expense.setDescription(request.getDescription());
        expense.setStatus("SUBMITTED");
        expense.setSourceActionId(request.getActionId());
        expense.setVersion(0);
        expense.setDeleted(0);
        expense.setCreateBy(identity.username());
        expense.setUpdateBy(identity.username());
        expenseMapper.insert(expense);
        expense.setApprovalRef(startWorkflow(tenantId, identity, request.getActionId(),
                EXPENSE_TYPE, expense.getExpenseNo(), "项目费用 " + expense.getExpenseNo(),
                request.getProjectId(), expense.getAmount()));
        expenseMapper.updateById(expense);
        return expenseView(expense);
    }

    /** {@inheritDoc} */
    @Override
    public List<ProjectFinanceDtos.ExpenseView> expenses(Long projectId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return expenseMapper.selectList(new LambdaQueryWrapper<FinExpenseRequest>()
                        .eq(FinExpenseRequest::getTenantId, tenantId)
                        .eq(FinExpenseRequest::getProjectId, projectId)
                        .orderByDesc(FinExpenseRequest::getId))
                .stream().map(this::expenseView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectFinanceDtos.AdvanceView createAdvance(
            ProjectFinanceDtos.AdvanceRequest request) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        ProjectPaymentAccess.Scope project = projectPaymentAccess.require(identity, request.getProjectId());
        String currency = projectCurrency(project, request.getCurrencyCode());
        BigDecimal amount = positive(request.getAmount(), "借支金额");
        FinAdvance existing = advanceMapper.selectOne(new LambdaQueryWrapper<FinAdvance>()
                .eq(FinAdvance::getTenantId, tenantId)
                .eq(FinAdvance::getSourceActionId, request.getActionId())
                .last("LIMIT 1"));
        if (existing != null) {
            if (!request.getProjectId().equals(existing.getProjectId()) || !identity.userId().equals(existing.getApplicantUserId())
                    || !project.legalEntityCode().equals(existing.getLegalEntityCode())
                    || !currency.equals(existing.getCurrencyCode()) || amount.compareTo(existing.getAmount()) != 0) {
                throw new BusinessException(409, "相同借支申请动作已绑定其他原单内容");
            }
            return advanceView(existing);
        }
        project.requireActive();
        FinAdvance advance = new FinAdvance();
        advance.setTenantId(tenantId);
        advance.setLegalEntityCode(project.legalEntityCode());
        advance.setProjectId(request.getProjectId());
        advance.setAdvanceNo("ADV-" + trimKey(request.getActionId()));
        advance.setApplicantUserId(identity.userId());
        advance.setAmount(amount);
        advance.setOutstandingAmount(advance.getAmount());
        advance.setCurrencyCode(currency);
        advance.setStatus("SUBMITTED");
        advance.setSourceActionId(request.getActionId());
        advance.setVersion(0);
        advance.setDeleted(0);
        advance.setCreateBy(identity.username());
        advance.setUpdateBy(identity.username());
        advanceMapper.insert(advance);
        advance.setApprovalRef(startWorkflow(tenantId, identity, request.getActionId(),
                ADVANCE_TYPE, advance.getAdvanceNo(), "项目借支 " + advance.getAdvanceNo(),
                request.getProjectId(), advance.getAmount()));
        advanceMapper.updateById(advance);
        return advanceView(advance);
    }

    /** {@inheritDoc} */
    @Override
    public List<ProjectFinanceDtos.AdvanceView> advances(Long projectId) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        ProjectPaymentAccess.Scope project = projectPaymentAccess.require(identity, projectId);
        return advanceMapper.selectList(new LambdaQueryWrapper<FinAdvance>()
                        .eq(FinAdvance::getTenantId, tenantId)
                        .eq(FinAdvance::getProjectId, projectId)
                        .eq(FinAdvance::getLegalEntityCode, project.legalEntityCode())
                        .orderByDesc(FinAdvance::getId))
                .stream().map(this::advanceView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public ProjectFinanceDtos.AdvanceView payAdvance(
            Long id, ProjectFinanceDtos.AdvancePayRequest request) {
        projectPayments.confirm(ProjectFinanceDtos.PaymentDocument.PROJECT_ADVANCE, id, request);
        return advanceView(requireAdvance(ServiceIdentityContext.requireTenantId(), id, false));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectFinanceDtos.ReimbursementView createReimbursement(
            ProjectFinanceDtos.ReimbursementRequest request) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        ProjectPaymentAccess.Scope project = projectPaymentAccess.require(identity, request.getProjectId());
        String currency = projectCurrency(project, request.getCurrencyCode());
        BigDecimal amount = positive(request.getAmount(), "报销金额");
        BigDecimal writeOff = nonNegative(request.getWriteOffAmount(), "核销金额");
        FinReimbursement existing = reimbursementMapper.selectOne(
                new LambdaQueryWrapper<FinReimbursement>()
                        .eq(FinReimbursement::getTenantId, tenantId)
                        .eq(FinReimbursement::getSourceActionId, request.getActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            if (!request.getProjectId().equals(existing.getProjectId()) || !identity.userId().equals(existing.getApplicantUserId())
                    || !project.legalEntityCode().equals(existing.getLegalEntityCode()) || !currency.equals(existing.getCurrencyCode())
                    || !Objects.equals(request.getAdvanceId(), existing.getAdvanceId())
                    || amount.compareTo(existing.getAmount()) != 0 || writeOff.compareTo(existing.getWriteOffAmount()) != 0) {
                throw new BusinessException(409, "相同报销申请动作已绑定其他原单内容");
            }
            return reimbursementView(existing);
        }
        project.requireActive();
        if (writeOff.compareTo(amount) > 0) {
            throw new BusinessException(409, "核销金额不能超过报销金额");
        }
        FinAdvance advance = null;
        if (request.getAdvanceId() != null) {
            advance = requireAdvance(tenantId, request.getAdvanceId(), false);
            requireWriteOff(advance, request.getProjectId(), identity.userId(), project.legalEntityCode(), currency, writeOff);
            if (writeOff.signum() == 0) {
                throw new BusinessException(400, "引用借支时必须填写核销金额");
            }
        } else if (writeOff.signum() > 0) {
            throw new BusinessException(400, "未引用借支不能核销");
        }
        FinReimbursement reimbursement = new FinReimbursement();
        reimbursement.setTenantId(tenantId);
        reimbursement.setLegalEntityCode(project.legalEntityCode());
        reimbursement.setProjectId(request.getProjectId());
        reimbursement.setReimbursementNo("RMB-" + trimKey(request.getActionId()));
        reimbursement.setApplicantUserId(identity.userId());
        reimbursement.setAdvanceId(advance == null ? null : advance.getId());
        reimbursement.setAmount(amount);
        reimbursement.setWriteOffAmount(writeOff);
        reimbursement.setPayableAmount(amount.subtract(writeOff));
        reimbursement.setCurrencyCode(currency);
        reimbursement.setStatus("SUBMITTED");
        reimbursement.setSourceActionId(request.getActionId());
        reimbursement.setVersion(0);
        reimbursement.setDeleted(0);
        reimbursement.setCreateBy(identity.username());
        reimbursement.setUpdateBy(identity.username());
        reimbursementMapper.insert(reimbursement);
        reimbursement.setApprovalRef(startWorkflow(tenantId, identity, request.getActionId(),
                REIMBURSEMENT_TYPE, reimbursement.getReimbursementNo(),
                "项目报销 " + reimbursement.getReimbursementNo(),
                request.getProjectId(), amount));
        reimbursementMapper.updateById(reimbursement);
        return reimbursementView(reimbursement);
    }

    /** {@inheritDoc} */
    @Override
    public List<ProjectFinanceDtos.ReimbursementView> reimbursements(Long projectId) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        ProjectPaymentAccess.Scope project = projectPaymentAccess.require(identity, projectId);
        return reimbursementMapper.selectList(new LambdaQueryWrapper<FinReimbursement>()
                        .eq(FinReimbursement::getTenantId, tenantId)
                        .eq(FinReimbursement::getProjectId, projectId)
                        .eq(FinReimbursement::getLegalEntityCode, project.legalEntityCode())
                        .orderByDesc(FinReimbursement::getId))
                .stream().map(this::reimbursementView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void registerRevenue(ProjectFinanceDtos.RevenueRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireProfitPeriod(request.getPeriod());
        FinProjectCost existing = projectCostMapper.selectOne(
                new LambdaQueryWrapper<FinProjectCost>()
                        .eq(FinProjectCost::getTenantId, tenantId)
                        .eq(FinProjectCost::getSourceType, "REVENUE")
                        .eq(FinProjectCost::getSourceActionId, request.getActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        BigDecimal amount = positive(request.getAmount(), "收入金额");
        FinLedger ledger = requireLedger(tenantId, "LE-PILOT-01");
        YearMonth period = YearMonth.parse(request.getPeriod());
        if (profitAccounting.rule(ledger, period) != null) {
            throw new BusinessException(409, "该期间项目收入沿源销售及生效凭证归集");
        }
        LocalDate businessDate = period.atDay(1);
        LedgerDtos.PostingRequest posting = posting(ledger, "PROJECT_REVENUE",
                request.getActionId() + ":REV", "PROJECT_REVENUE", businessDate,
                "项目收入 " + request.getProjectId());
        posting.setLines(List.of(
                line("1002", amount, null, request.getActionId()),
                line("6001", null, amount, request.getActionId())));
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        FinProjectCost cost = new FinProjectCost();
        cost.setTenantId(tenantId);
        cost.setProjectId(request.getProjectId());
        cost.setSourceType("REVENUE");
        cost.setSourceActionId(request.getActionId());
        cost.setAmount(amount);
        cost.setPeriod(request.getPeriod());
        cost.setStatus("ACTIVE");
        cost.setMemo(request.getMemo());
        cost.setVoucherId(voucher.getId());
        cost.setVersion(0);
        cost.setDeleted(0);
        cost.setCreateBy(ServiceIdentityContext.require().username());
        cost.setUpdateBy(ServiceIdentityContext.require().username());
        projectCostMapper.insert(cost);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleCompletion(WorkflowStartClient.ProcessCompletedEvent event) {
        if (event == null || event.getTenantId() == null) {
            return;
        }
        Long tenantId = event.getTenantId();
        ServiceIdentityContext.set(new ServiceRequestIdentity(
                0L, tenantId, "workflow-event"));
        try {
            boolean approved = "APPROVED".equals(event.getResult());
            if (EXPENSE_TYPE.equals(event.getBusinessType())) {
                FinExpenseRequest expense = expenseMapper.selectOne(
                        new LambdaQueryWrapper<FinExpenseRequest>()
                                .eq(FinExpenseRequest::getTenantId, tenantId)
                                .eq(FinExpenseRequest::getExpenseNo, event.getBusinessKey())
                                .last("LIMIT 1"));
                if (expense == null || !"SUBMITTED".equals(expense.getStatus())) {
                    return;
                }
                if (!approved) {
                    expense.setStatus("REJECTED");
                    expenseMapper.updateById(expense);
                    return;
                }
                approveExpense(tenantId, expense);
            } else if (ADVANCE_TYPE.equals(event.getBusinessType())) {
                FinAdvance advance = advanceMapper.selectOne(
                        new LambdaQueryWrapper<FinAdvance>()
                                .eq(FinAdvance::getTenantId, tenantId)
                                .eq(FinAdvance::getAdvanceNo, event.getBusinessKey())
                                .last("FOR UPDATE"));
                if (advance == null || !"SUBMITTED".equals(advance.getStatus())
                        || !Objects.equals(event.getProcessInstanceId(), advance.getApprovalRef())) {
                    return;
                }
                advance.setStatus(approved ? "APPROVED" : "REJECTED");
                advanceMapper.updateById(advance);
            } else if (REIMBURSEMENT_TYPE.equals(event.getBusinessType())) {
                FinReimbursement reimbursement = reimbursementMapper.selectOne(
                        new LambdaQueryWrapper<FinReimbursement>()
                                .eq(FinReimbursement::getTenantId, tenantId)
                                .eq(FinReimbursement::getReimbursementNo,
                                        event.getBusinessKey())
                                .last("FOR UPDATE"));
                if (reimbursement == null
                        || !"SUBMITTED".equals(reimbursement.getStatus())
                        || !Objects.equals(event.getProcessInstanceId(), reimbursement.getApprovalRef())) {
                    return;
                }
                if (!approved) {
                    reimbursement.setStatus("REJECTED");
                    reimbursementMapper.updateById(reimbursement);
                    return;
                }
                approveReimbursement(tenantId, reimbursement);
            }
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private void approveExpense(Long tenantId, FinExpenseRequest expense) {
        FinLedger ledger = requireLedger(tenantId, expense.getLegalEntityCode());
        LedgerDtos.PostingRequest posting = posting(ledger, "PROJECT_EXPENSE",
                expense.getSourceActionId() + ":POST", "PROJECT_EXPENSE", LocalDate.now(),
                "项目费用 " + expense.getExpenseNo());
        posting.setLines(List.of(
                line("6601", expense.getAmount(), null, expense.getExpenseNo()),
                line("2211", null, expense.getAmount(), expense.getExpenseNo())));
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        expense.setStatus("APPROVED");
        expense.setVoucherId(voucher.getId());
        expense.setPeriod(periodOf(LocalDate.now()));
        expenseMapper.updateById(expense);
        recordProjectCost(tenantId, expense.getProjectId(), "EXPENSE",
                expense.getSourceActionId(), expense.getAmount(), expense.getPeriod(),
                "项目费用 " + expense.getExpenseNo(), voucher.getId());
    }

    private void approveReimbursement(Long tenantId, FinReimbursement reimbursement) {
        FinLedger ledger = requireLedger(tenantId, reimbursement.getLegalEntityCode(), reimbursement.getCurrencyCode());
        FinAdvance advance = reimbursement.getAdvanceId() == null ? null
                : requireAdvance(tenantId, reimbursement.getAdvanceId(), true);
        if (advance != null) {
            requireWriteOff(advance, reimbursement.getProjectId(), reimbursement.getApplicantUserId(),
                    reimbursement.getLegalEntityCode(), reimbursement.getCurrencyCode(), reimbursement.getWriteOffAmount());
        }
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        lines.add(line("6601", reimbursement.getAmount(), null,
                reimbursement.getReimbursementNo()));
        if (reimbursement.getWriteOffAmount().signum() > 0) {
            lines.add(line("1222", null, reimbursement.getWriteOffAmount(),
                    reimbursement.getReimbursementNo()));
        }
        if (reimbursement.getPayableAmount().signum() > 0) {
            lines.add(line("2211", null, reimbursement.getPayableAmount(),
                    reimbursement.getReimbursementNo()));
        }
        LedgerDtos.PostingRequest posting = posting(ledger, "PROJECT_REIMBURSEMENT",
                reimbursement.getSourceActionId() + ":POST", "PROJECT_REIMBURSEMENT",
                LocalDate.now(), "项目报销 " + reimbursement.getReimbursementNo());
        posting.setLines(lines);
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        if (advance != null && reimbursement.getWriteOffAmount().signum() > 0) {
            BigDecimal outstanding = advance.getOutstandingAmount()
                    .subtract(reimbursement.getWriteOffAmount());
            advance.setOutstandingAmount(outstanding);
            advance.setStatus(outstanding.signum() == 0 ? "WRITTEN_OFF" : "PAID");
            advance.setUpdateBy("workflow-event");
            if (advanceMapper.updateById(advance) != 1) {
                throw new BusinessException(409, "借支核销状态更新冲突");
            }
            FinAdvanceWriteOff writeOff = new FinAdvanceWriteOff();
            writeOff.setTenantId(tenantId);
            writeOff.setAdvanceId(advance.getId());
            writeOff.setReimbursementId(reimbursement.getId());
            writeOff.setAmount(reimbursement.getWriteOffAmount());
            writeOff.setStatus("POSTED");
            writeOff.setVoucherId(voucher.getId());
            writeOff.setSourceActionId(reimbursement.getSourceActionId() + ":WO");
            writeOff.setVersion(0);
            writeOff.setDeleted(0);
            writeOff.setCreateBy("workflow-event");
            writeOff.setUpdateBy("workflow-event");
            writeOffMapper.insert(writeOff);
        }
        reimbursement.setStatus("APPROVED");
        reimbursement.setVoucherId(voucher.getId());
        reimbursement.setPeriod(periodOf(LocalDate.now()));
        if (reimbursementMapper.updateById(reimbursement) != 1) {
            throw new BusinessException(409, "项目报销核准状态更新冲突");
        }
        recordProjectCost(tenantId, reimbursement.getProjectId(), "REIMBURSEMENT",
                reimbursement.getSourceActionId(), reimbursement.getAmount(),
                reimbursement.getPeriod(), "项目报销 " + reimbursement.getReimbursementNo(),
                voucher.getId());
    }

    private void recordProjectCost(Long tenantId, Long projectId, String sourceType,
                                   String sourceActionId, BigDecimal amount, String period,
                                   String memo, Long voucherId) {
        FinProjectCost existing = projectCostMapper.selectOne(
                new LambdaQueryWrapper<FinProjectCost>()
                        .eq(FinProjectCost::getTenantId, tenantId)
                        .eq(FinProjectCost::getSourceType, sourceType)
                        .eq(FinProjectCost::getSourceActionId, sourceActionId)
                        .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        FinProjectCost cost = new FinProjectCost();
        cost.setTenantId(tenantId);
        cost.setProjectId(projectId);
        cost.setSourceType(sourceType);
        cost.setSourceActionId(sourceActionId);
        cost.setAmount(amount);
        cost.setPeriod(period);
        cost.setStatus("ACTIVE");
        cost.setMemo(memo);
        cost.setVoucherId(voucherId);
        cost.setVersion(0);
        cost.setDeleted(0);
        cost.setCreateBy("workflow-event");
        cost.setUpdateBy("workflow-event");
        try {
            projectCostMapper.insert(cost);
        } catch (DuplicateKeyException ignored) {
            // 同一来源只归集一次
        }
    }

    /** {@inheritDoc} */
    @Override
    public ProjectFinanceDtos.ProfitView profit(Long tenantId, Long projectId, String period) {
        return profitFor(projectProfitAccess.gatewayUser(tenantId), projectId, period);
    }

    /** {@inheritDoc} */
    @Override
    public ProjectFinanceDtos.ProfitView delegatedProfit(Long tenantId, Long projectId, String period,
                                                          String delegation) {
        ServiceRequestIdentity user = projectProfitAccess.delegatedUser(delegation, tenantId, projectId, period);
        ServiceIdentityContext.set(user);
        try {
            return profitFor(user, projectId, period);
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private ProjectFinanceDtos.ProfitView profitFor(ServiceRequestIdentity user, Long projectId, String period) {
        requireProfitPeriod(period);
        var scope = projectProfitAccess.requireScope(user, projectId, period);
        ProfitVisibility visibility = profitVisibility(user);
        Long tenantId = user.tenantId();
        var report = profitAccounting.report(tenantId, projectId, period, scope, visibility.financeRead());
        if (report != null) {
            return postedProfit(tenantId, projectId, period, visibility, report);
        }
        List<FinProjectCost> costs = projectCostMapper.selectList(
                new LambdaQueryWrapper<FinProjectCost>()
                        .eq(FinProjectCost::getTenantId, tenantId)
                        .eq(FinProjectCost::getProjectId, projectId)
                        .eq(FinProjectCost::getPeriod, period)
                        .eq(FinProjectCost::getStatus, "ACTIVE")
                        .in(FinProjectCost::getSourceType, visibility.financeRead()
                                ? List.of("REVENUE", "EXPENSE", "REIMBURSEMENT", "PROCUREMENT")
                                : List.of("REVENUE"))
                        .orderByAsc(FinProjectCost::getId));
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal expenseCost = BigDecimal.ZERO;
        BigDecimal procurementCost = BigDecimal.ZERO;
        List<ProjectFinanceDtos.ProfitLine> lines = new ArrayList<>();
        for (FinProjectCost cost : costs) {
            switch (cost.getSourceType()) {
                case "REVENUE" -> revenue = revenue.add(cost.getAmount());
                case "EXPENSE", "REIMBURSEMENT" ->
                        expenseCost = expenseCost.add(cost.getAmount());
                case "PROCUREMENT" -> procurementCost = procurementCost.add(cost.getAmount());
                default -> {
                }
            }
            if (sourceVisible(cost, visibility)) {
                ProjectFinanceDtos.ProfitLine line = new ProjectFinanceDtos.ProfitLine();
                line.setSourceType(cost.getSourceType());
                line.setSourceActionId(cost.getSourceActionId());
                line.setAmount(cost.getAmount().toPlainString());
                line.setVoucherId(visibility.voucherRead() ? cost.getVoucherId() : null);
                lines.add(line);
            }
        }
        ProjectFinanceDtos.ProfitView view = new ProjectFinanceDtos.ProfitView();
        view.setProjectId(projectId);
        view.setPeriod(period);
        view.setRevenue(revenue.toPlainString());
        BigDecimal timesheetCost = null;
        if (visibility.projectRead()) {
            timesheetCost = timesheetCost(tenantId, projectId, period, lines);
            view.setTimesheetCost(timesheetCost.toPlainString());
        }
        if (visibility.financeRead()) {
            view.setExpenseCost(expenseCost.toPlainString());
            view.setProcurementCost(procurementCost.toPlainString());
        }
        if (timesheetCost != null && visibility.financeRead()) {
            BigDecimal totalCost = expenseCost.add(procurementCost).add(timesheetCost);
            view.setTotalCost(totalCost.toPlainString());
            view.setProfit(revenue.subtract(totalCost).toPlainString());
        }
        if (visibility.detail()) {
            view.setLines(lines);
        }
        view.setDisclosure("工时人工成本尚未过账至总账（Q-07/Q-13）；采购成本项目归属未接入（Q-16）；"
                + "项目收入为受控登记（现金基础），销售发票项目维度待接入");
        return view;
    }

    private ProjectFinanceDtos.ProfitView postedProfit(Long tenantId, Long projectId, String period,
            ProfitVisibility visibility, ProjectProfitAccounting.Report report) {
        BigDecimal revenue = BigDecimal.ZERO.setScale(2);
        BigDecimal expense = revenue;
        BigDecimal procurement = revenue;
        BigDecimal inventory = revenue;
        List<ProjectFinanceDtos.ProfitLine> lines = new ArrayList<>();
        for (var entry : report.entries()) {
            switch (entry.sourceType()) {
                case "SALES_INVOICE", "SALES_CREDIT" -> revenue = revenue.add(entry.amount());
                case "EXPENSE", "REIMBURSEMENT" -> expense = expense.add(entry.amount());
                case "PROCUREMENT" -> procurement = procurement.add(entry.amount());
                case "INVENTORY_COST" -> inventory = inventory.add(entry.amount());
                default -> { continue; }
            }
            boolean expenseDetail = "EXPENSE".equals(entry.sourceType()) || "REIMBURSEMENT".equals(entry.sourceType());
            boolean revenueDetail = "SALES_INVOICE".equals(entry.sourceType()) || "SALES_CREDIT".equals(entry.sourceType());
            if (revenueDetail ? visibility.voucherRead()
                    : visibility.financeRead() && (expenseDetail || visibility.voucherRead())) {
                var line = new ProjectFinanceDtos.ProfitLine();
                line.setSourceType(entry.sourceType());
                line.setSourceActionId(entry.sourceActionId());
                line.setAmount(entry.amount().toPlainString());
                if (visibility.voucherRead()) {
                    line.setSourceLineId(entry.sourceLineId());
                    line.setVoucherId(entry.voucherId());
                }
                lines.add(line);
            }
        }
        var view = new ProjectFinanceDtos.ProfitView();
        view.setProjectId(projectId);
        view.setPeriod(period);
        view.setAccountingVersion(report.version());
        view.setReconciliationStatus(report.needsReview() ? "REVIEW" : "READY");
        view.setRevenue(revenue.toPlainString());
        BigDecimal timesheet = null;
        if (visibility.projectRead()) {
            timesheet = timesheetCost(tenantId, projectId, period, lines);
            view.setTimesheetCost(timesheet.toPlainString());
        }
        if (visibility.financeRead()) {
            view.setExpenseCost(expense.toPlainString());
            view.setProcurementCost(procurement.toPlainString());
            view.setInventoryCost(inventory.toPlainString());
            if (timesheet != null) {
                BigDecimal total = timesheet.add(expense).add(procurement).add(inventory);
                view.setTotalCost(total.toPlainString());
                if (!report.needsReview()) {
                    view.setProfit(revenue.subtract(total).toPlainString());
                }
            }
        }
        if (visibility.detail()) {
            view.setLines(lines);
        }
        view.setDisclosure(report.needsReview() ? "本期旧收入或销售贷项归属待核对"
                : "凭证收入、销退及结转成本按本期生效来源归集。工时为管理成本。");
        return view;
    }

    private ProfitVisibility profitVisibility(ServiceRequestIdentity user) {
        if (!projectProfitAccess.granted(user, "finance:project-profit:detail")) {
            return new ProfitVisibility(false, false, false, false);
        }
        return new ProfitVisibility(true, projectProfitAccess.granted(user, "project:read"),
                projectProfitAccess.granted(user, "finance:read"),
                projectProfitAccess.granted(user, "finance:voucher:list"));
    }

    private boolean sourceVisible(FinProjectCost cost, ProfitVisibility visibility) {
        return switch (cost.getSourceType()) {
            case "EXPENSE", "REIMBURSEMENT" -> visibility.financeRead();
            case "REVENUE" -> visibility.voucherRead() && cost.getVoucherId() != null;
            // 采购尚无可验证项目原单授权，工时来源由 Project 提供。
            default -> false;
        };
    }

    private record ProfitVisibility(boolean detail, boolean projectRead, boolean financeRead, boolean voucherRead) {}

    private void requireProfitPeriod(String period) {
        if (period == null || !period.matches("\\d{4}-\\d{2}")) {
            throw new BusinessException(400, "期间格式必须为 yyyy-MM");
        }
        try {
            YearMonth.parse(period);
        } catch (DateTimeParseException exception) {
            throw new BusinessException(400, "期间格式必须为 yyyy-MM");
        }
    }

    private BigDecimal timesheetCost(Long tenantId, Long projectId, String period,
                                     List<ProjectFinanceDtos.ProfitLine> lines) {
        BigDecimal total = BigDecimal.ZERO;
        Long afterId = null;
        boolean more = true;
        while (more) {
            R<ProjectInternalClient.ConfirmedTimesheets> response;
            try {
                response = projectInternalClient.confirmedTimesheets(tenantId, tenantId, period, afterId);
            } catch (FeignException exception) {
                throw new BusinessException(503, "项目工时服务暂时不可用");
            }
            if (response == null || response.getCode() != 200 || response.getData() == null
                    || !period.equals(response.getData().getPeriod()) || response.getData().getItems() == null) {
                throw new BusinessException(503, "项目工时服务暂时不可用");
            }
            List<ProjectInternalClient.ConfirmedLine> items = response.getData().getItems();
            for (ProjectInternalClient.ConfirmedLine item : items) {
                if (!projectId.equals(item.getProjectId())) {
                    continue;
                }
                BigDecimal amount;
                try {
                    if (item.getId() == null || item.getAmount() == null) {
                        throw new NumberFormatException();
                    }
                    amount = new BigDecimal(item.getAmount());
                } catch (NumberFormatException exception) {
                    throw new BusinessException(503, "项目工时成本响应不完整");
                }
                total = total.add(amount);
                ProjectFinanceDtos.ProfitLine line = new ProjectFinanceDtos.ProfitLine();
                line.setSourceType("TIMESHEET");
                line.setSourceActionId("TS:" + item.getId());
                line.setAmount(amount.toPlainString());
                lines.add(line);
            }
            more = items.size() == 200;
            if (more) {
                Long nextId = items.getLast().getId();
                if (nextId == null || afterId != null && nextId <= afterId) {
                    throw new BusinessException(503, "项目工时分页游标不可用");
                }
                afterId = nextId;
            }
        }
        return total;
    }

    private String startWorkflow(Long tenantId, ServiceRequestIdentity identity,
                                 String actionId, String businessType, String businessKey,
                                 String title, Long projectId, BigDecimal amount) {
        WorkflowStartClient.StartRequest start = new WorkflowStartClient.StartRequest();
        start.setRequestId(actionId);
        start.setTenantId(tenantId);
        start.setModelVersionId(expenseModelVersionId);
        start.setBusinessType(businessType);
        start.setBusinessKey(businessKey);
        start.setStartUserId(identity.userId());
        start.setStartUserName(identity.username());
        start.setTitle(title);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("projectId", projectId);
        variables.put("amount", amount.toPlainString());
        start.setVariables(variables);
        R<WorkflowStartClient.StartResponse> response =
                workflowStartClient.start(tenantId, start);
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "工作流启动失败");
        }
        return response.getData().getProcessInstanceId();
    }

    private FinLedger requireLedger(Long tenantId, String legalEntityCode) {
        return requireLedger(tenantId, legalEntityCode, null);
    }

    private FinLedger requireLedger(Long tenantId, String legalEntityCode, String currencyCode) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLegalEntityCode, legalEntityCode)
                .eq(currencyCode != null, FinLedger::getBaseCurrency, currencyCode)
                .eq(FinLedger::getStatus, 1)
                .orderByAsc(FinLedger::getId)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "账簿不存在或已停用");
        }
        return ledger;
    }

    private LedgerDtos.PostingRequest posting(FinLedger ledger, String sourceDomain,
                                              String sourceActionId, String postingType,
                                              LocalDate businessDate, String memo) {
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain(sourceDomain);
        posting.setSourceActionId(sourceActionId);
        posting.setPostingType(postingType);
        posting.setBusinessDate(businessDate);
        posting.setCurrencyCode(ledger.getBaseCurrency());
        posting.setMemo(memo);
        return posting;
    }

    private LedgerDtos.PostingLine line(String accountCode, BigDecimal debit,
                                        BigDecimal credit, String documentId) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(accountCode);
        line.setDebit(debit);
        line.setCredit(credit);
        line.setSourceDocumentId(documentId);
        return line;
    }

    private FinAdvance requireAdvance(Long tenantId, Long id, boolean lock) {
        FinAdvance advance = advanceMapper.selectOne(new LambdaQueryWrapper<FinAdvance>()
                .eq(FinAdvance::getTenantId, tenantId)
                .eq(FinAdvance::getId, id)
                .last(lock, "FOR UPDATE"));
        if (advance == null) {
            throw new BusinessException(404, "借支不存在");
        }
        return advance;
    }

    private void requireWriteOff(FinAdvance advance, Long projectId, Long applicantId, String legalEntityCode,
                                 String currencyCode, BigDecimal amount) {
        if (!projectId.equals(advance.getProjectId()) || !applicantId.equals(advance.getApplicantUserId())
                || !legalEntityCode.equals(advance.getLegalEntityCode()) || !currencyCode.equals(advance.getCurrencyCode())) {
            throw new BusinessException(409, "借支与报销的申请人、项目、法人或币种不一致");
        }
        if (!"PAID".equals(advance.getStatus()) || amount.compareTo(advance.getOutstandingAmount()) > 0) {
            throw new BusinessException(409, "借支未支付或核销金额超过实际未清余额");
        }
    }

    private String projectCurrency(ProjectPaymentAccess.Scope project, String requestedCurrency) {
        if (requestedCurrency != null && !project.currencyCode().equals(requestedCurrency)) {
            throw new BusinessException(409, "付款原单币种须与项目币种一致");
        }
        return project.currencyCode();
    }

    private ProjectFinanceDtos.ExpenseView expenseView(FinExpenseRequest expense) {
        ProjectFinanceDtos.ExpenseView view = new ProjectFinanceDtos.ExpenseView();
        view.setId(expense.getId());
        view.setExpenseNo(expense.getExpenseNo());
        view.setProjectId(expense.getProjectId());
        view.setExpenseType(expense.getExpenseType());
        view.setAmount(expense.getAmount().toPlainString());
        view.setStatus(expense.getStatus());
        view.setApprovalRef(expense.getApprovalRef());
        view.setVoucherId(expense.getVoucherId());
        return view;
    }

    private ProjectFinanceDtos.AdvanceView advanceView(FinAdvance advance) {
        ProjectFinanceDtos.AdvanceView view = new ProjectFinanceDtos.AdvanceView();
        view.setId(advance.getId());
        view.setAdvanceNo(advance.getAdvanceNo());
        view.setProjectId(advance.getProjectId());
        view.setAmount(advance.getAmount().toPlainString());
        view.setOutstandingAmount(advance.getOutstandingAmount().toPlainString());
        view.setStatus(advance.getStatus());
        view.setPaymentRef(advance.getPaymentRef());
        view.setVoucherId(advance.getVoucherId());
        view.setVersion(advance.getVersion());
        view.setApprovalRef(advance.getApprovalRef());
        return view;
    }

    private ProjectFinanceDtos.ReimbursementView reimbursementView(
            FinReimbursement reimbursement) {
        ProjectFinanceDtos.ReimbursementView view =
                new ProjectFinanceDtos.ReimbursementView();
        view.setId(reimbursement.getId());
        view.setReimbursementNo(reimbursement.getReimbursementNo());
        view.setProjectId(reimbursement.getProjectId());
        view.setAdvanceId(reimbursement.getAdvanceId());
        view.setAmount(reimbursement.getAmount().toPlainString());
        view.setWriteOffAmount(reimbursement.getWriteOffAmount().toPlainString());
        view.setPayableAmount(reimbursement.getPayableAmount().toPlainString());
        view.setStatus(reimbursement.getStatus());
        view.setVoucherId(reimbursement.getVoucherId());
        view.setVersion(reimbursement.getVersion());
        view.setApprovalRef(reimbursement.getApprovalRef());
        return view;
    }

    private String trimKey(String value) {
        String key = value.replaceAll("[^A-Za-z0-9_-]", "-");
        return key.length() > 56 ? key.substring(0, 56) : key;
    }

    private String periodOf(LocalDate date) {
        return date.toString().substring(0, 7);
    }

    private BigDecimal positive(String value, String label) {
        BigDecimal parsed = decimal(value, label);
        if (parsed.signum() <= 0) {
            throw new BusinessException(400, label + "必须为正数");
        }
        return parsed.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal nonNegative(String value, String label) {
        BigDecimal parsed = decimal(value, label);
        if (parsed.signum() < 0) {
            throw new BusinessException(400, label + "不能为负数");
        }
        return parsed.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal decimal(String value, String label) {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, label + "格式无效");
        }
    }
}
