package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.OpeningClosingDtos;
import com.omni.finance.dto.SubledgerOpeningDtos;
import com.omni.finance.entity.FinClosingBatch;
import com.omni.finance.entity.FinOpeningBatch;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.service.OpeningClosingService;
import com.omni.finance.service.SubledgerOpeningService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 期初、关账与报表控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class OpeningClosingController {

    private final OpeningClosingService openingClosingService;
    private final SubledgerOpeningService subledgerOpeningService;

    /**
     * 导入期初总账。
     *
     * @param command 期初命令
     * @return 期初批次
     */
    @PostMapping("/opening/import")
    @PreAuthorize("hasAuthority('finance:opening:import')")
    @OperLog(module = "期初导入", operType = OperType.CREATE,
            entityClass = FinOpeningBatch.class, idExpr = "#result.data.id")
    public R<OpeningClosingDtos.OpeningBatchView> importOpening(
            @Valid @RequestBody OpeningClosingDtos.OpeningCmd command) {
        return R.ok(openingClosingService.importOpening(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 查询期初批次。
     *
     * @return 批次列表
     */
    @GetMapping("/opening/batches")
    @PreAuthorize("hasAuthority('finance:opening:list')")
    public R<List<OpeningClosingDtos.OpeningBatchView>> openings() {
        return R.ok(openingClosingService.openings(
                ServiceIdentityContext.requireTenantId()));
    }

    /** 依据原总账期初凭证核准库存期初导入。 */
    @PostMapping("/opening/inventory")
    @PreAuthorize("hasAuthority('finance:opening:inventory')")
    @OperLog(module = "库存期初导入", operType = OperType.CREATE,
            entityClass = FinVoucher.class, idExpr = "#result.data.voucherId")
    public R<OpeningClosingDtos.InventoryOpeningView> importInventoryOpening(
            @Valid @RequestBody OpeningClosingDtos.InventoryOpeningCmd command) {
        return R.ok(openingClosingService.importInventoryOpening(ServiceIdentityContext.requireTenantId(), command));
    }

    /** 查询库存期初及与总账控制额的核对状态。 */
    @GetMapping("/opening/inventory")
    @PreAuthorize("hasAuthority('finance:opening:list')")
    public R<OpeningClosingDtos.InventoryOpeningView> inventoryOpening(
            @RequestParam @NotBlank @Size(max = 128) String batchKey) {
        return R.ok(openingClosingService.inventoryOpening(ServiceIdentityContext.requireTenantId(), batchKey));
    }

    /** 依据同批总账凭证导入应收应付未清原单。 */
    @PostMapping("/opening/subledger")
    @PreAuthorize("hasAuthority('finance:opening:subledger')")
    @OperLog(module = "往来期初导入", operType = OperType.CREATE,
            entityClass = FinVoucher.class, idExpr = "#result.data.voucherId")
    public R<SubledgerOpeningDtos.Receipt> importOpenItems(
            @Valid @RequestBody SubledgerOpeningDtos.ImportCmd command) {
        return R.ok(subledgerOpeningService.importOpenItems(command));
    }

    /** 查询同批总账期初与未清应收应付的控制核对结果。 */
    @GetMapping("/opening/subledger")
    @PreAuthorize("hasAuthority('finance:opening:subledger')")
    public R<SubledgerOpeningDtos.Receipt> openItems(
            @RequestParam @NotBlank @Size(max = 128) String batchKey) {
        return R.ok(subledgerOpeningService.receipt(batchKey));
    }

    /**
     * 试算平衡。
     *
     * @param periodCode 期间
     * @return 试算平衡
     */
    @GetMapping("/report/trial-balance")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<OpeningClosingDtos.TrialBalanceView> trialBalance(
            @RequestParam String periodCode) {
        return R.ok(openingClosingService.trialBalance(
                ServiceIdentityContext.requireTenantId(), periodCode));
    }

    /**
     * 关账并结转损益。
     *
     * @param command 关账命令
     * @return 关账视图
     */
    @PostMapping("/closing")
    @PreAuthorize("hasAuthority('finance:closing:execute')")
    @OperLog(module = "期间关账", operType = OperType.UPDATE,
            entityClass = FinClosingBatch.class, idExpr = "#result.data.id")
    public R<OpeningClosingDtos.ClosingView> close(
            @Valid @RequestBody OpeningClosingDtos.ClosingCmd command) {
        return R.ok(openingClosingService.close(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 查询期间的关账状态、核对原因及凭证。
     *
     * @param periodCode 会计期间
     * @return 期间状态和现有关账批次
     */
    @GetMapping("/closing")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<OpeningClosingDtos.PeriodClosingView> closingStatus(
            @RequestParam @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String periodCode) {
        return R.ok(openingClosingService.closingStatus(ServiceIdentityContext.requireTenantId(), periodCode));
    }

    /**
     * 财务报表。
     *
     * @param periodCode 期间
     * @return 报表
     */
    @GetMapping("/report")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<OpeningClosingDtos.ReportView> report(@RequestParam String periodCode) {
        return R.ok(openingClosingService.report(
                ServiceIdentityContext.requireTenantId(), periodCode));
    }

    /**
     * 按科目下钻期间凭证来源。
     *
     * @param periodCode 期间
     * @param accountCode 科目编码
     * @return 下钻分录
     */
    @GetMapping("/report/drill")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<OpeningClosingDtos.DrillView> drill(@RequestParam String periodCode,
                                                 @RequestParam String accountCode) {
        return R.ok(openingClosingService.drill(
                ServiceIdentityContext.requireTenantId(), periodCode, accountCode));
    }

    /**
     * 分页下钻报表中所选科目的凭证和来源分录。
     *
     * @param periodCode 会计期间
     * @param accountCode 科目编码
     * @param statement 报表口径
     * @param page 页码
     * @param size 每页记录数
     * @return 匹配报表口径的分录
     */
    @GetMapping("/report/statement-entries")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<PageResult<OpeningClosingDtos.DrillLine>> statementEntries(
            @RequestParam @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String periodCode,
            @RequestParam @NotBlank @Size(max = 32) String accountCode,
            @RequestParam OpeningClosingDtos.Statement statement,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return R.ok(openingClosingService.statementEntries(ServiceIdentityContext.requireTenantId(),
                periodCode, accountCode, statement, page, size));
    }

    /**
     * 期间控制对账。
     *
     * @param periodCode 期间
     * @return 对账结果
     */
    @GetMapping("/report/reconciliation")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<OpeningClosingDtos.ReconciliationView> reconciliation(
            @RequestParam String periodCode) {
        return R.ok(openingClosingService.reconciliation(
                ServiceIdentityContext.requireTenantId(), periodCode));
    }
}
