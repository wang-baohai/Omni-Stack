package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.BankDtos;
import com.omni.finance.entity.FinBankLine;
import com.omni.finance.service.BankReconciliationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 银行回单导入与匹配控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance/bank")
@RequiredArgsConstructor
public class BankController {

    private final BankReconciliationService bankReconciliationService;

    /** 查询当前账簿的结算账户绑定。 */
    @GetMapping("/account")
    @PreAuthorize("hasAuthority('finance:bank:list')")
    public R<BankDtos.AccountView> account() {
        return R.ok(bankReconciliationService.account(ServiceIdentityContext.requireTenantId()));
    }

    /** 以批准后的脱敏标识设定试点结算账户。 */
    @PostMapping("/account")
    @PreAuthorize("hasAuthority('finance:bank:configure')")
    @OperLog(module = "银行对账", operType = OperType.UPDATE, recordParams = false, recordSnapshot = false)
    public R<BankDtos.AccountView> bindAccount(@Valid @RequestBody BankDtos.AccountCmd command) {
        return R.ok(bankReconciliationService.bindAccount(ServiceIdentityContext.requireTenantId(), command));
    }

    /** 查询账簿内与该回单相符的已确认现金动作。 */
    @GetMapping("/lines/{id}/candidates")
    @PreAuthorize("hasAuthority('finance:bank:match')")
    public R<List<BankDtos.CashCandidate>> candidates(@PathVariable @Positive Long id) {
        return R.ok(bankReconciliationService.candidates(ServiceIdentityContext.requireTenantId(), id));
    }

    /** 按批准依据处置冲突文件，原流水和凭证继续可核对。 */
    @PostMapping("/batches/{id}/discard-difference")
    @PreAuthorize("hasAuthority('finance:bank:match')")
    @OperLog(module = "银行对账", operType = OperType.UPDATE, idExpr = "#id",
            recordParams = false, recordSnapshot = false)
    public R<BankDtos.BatchView> discardDifference(@PathVariable @Positive Long id,
                                                   @Valid @RequestBody BankDtos.ResolveCmd command) {
        return R.ok(bankReconciliationService.discardDifference(ServiceIdentityContext.requireTenantId(), id, command));
    }

    /**
     * 导入银行回单 CSV。
     *
     * @param command 导入命令
     * @return 批次视图
     */
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('finance:bank:import')")
    @OperLog(module = "银行对账", operType = OperType.IMPORT, idExpr = "#result.data.id",
            recordParams = false, recordSnapshot = false)
    public R<BankDtos.BatchView> importCsv(@Valid @RequestBody BankDtos.ImportCmd command) {
        return R.ok(bankReconciliationService.importCsv(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 匹配回单行。
     *
     * @param id 回单行 ID
     * @param command 匹配命令
     * @return 回单行视图
     */
    @PostMapping("/lines/{id}/match")
    @PreAuthorize("hasAuthority('finance:bank:match')")
    @OperLog(module = "银行对账", operType = OperType.UPDATE,
            entityClass = FinBankLine.class, idExpr = "#id", excludeFields = {"externalKey", "counterparty"})
    public R<BankDtos.LineView> match(@PathVariable @Positive Long id,
                                      @Valid @RequestBody BankDtos.MatchCmd command) {
        return R.ok(bankReconciliationService.match(
                ServiceIdentityContext.requireTenantId(), id, command));
    }

    /**
     * 撤销匹配。
     *
     * @param id 回单行 ID
     * @return 回单行视图
     */
    @PostMapping("/lines/{id}/unmatch")
    @PreAuthorize("hasAuthority('finance:bank:match')")
    @OperLog(module = "银行对账", operType = OperType.UPDATE,
            entityClass = FinBankLine.class, idExpr = "#id", excludeFields = {"externalKey", "counterparty"})
    public R<BankDtos.LineView> unmatch(@PathVariable @Positive Long id) {
        return R.ok(bankReconciliationService.unmatch(
                ServiceIdentityContext.requireTenantId(), id));
    }

    /**
     * 查询回单批次。
     *
     * @return 批次列表
     */
    @GetMapping("/batches")
    @PreAuthorize("hasAuthority('finance:bank:list')")
    public R<List<BankDtos.BatchView>> batches() {
        return R.ok(bankReconciliationService.batches(
                ServiceIdentityContext.requireTenantId()));
    }

    /**
     * 查询回单行。
     *
     * @param status 状态，可空
     * @return 回单行
     */
    @GetMapping("/lines")
    @PreAuthorize("hasAuthority('finance:bank:list')")
    public R<List<BankDtos.LineView>> lines(@RequestParam(required = false) String status) {
        return R.ok(bankReconciliationService.lines(
                ServiceIdentityContext.requireTenantId(), status));
    }

    /**
     * 查询关账阻塞。
     *
     * @param periodCode 期间，可空
     * @return 阻塞统计
     */
    @GetMapping("/close-blockers")
    @PreAuthorize("hasAuthority('finance:bank:list')")
    public R<BankDtos.CloseBlockerView> closeBlockers(
            @RequestParam(required = false) @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String periodCode) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        bankReconciliationService.account(tenantId);
        return R.ok(bankReconciliationService.closeBlockers(tenantId, periodCode));
    }
}
