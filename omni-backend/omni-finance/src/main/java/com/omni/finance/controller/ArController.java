package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.ArDtos;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.service.ArService;
import jakarta.validation.Valid;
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
 * 应收、回款与贷项控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance/ar")
@RequiredArgsConstructor
public class ArController {

    private final ArService arService;

    /**
     * 确认应收账单。
     *
     * @param command 命令
     * @return 账单视图
     */
    @PostMapping("/invoice")
    @PreAuthorize("hasAuthority('finance:ar:create')")
    @OperLog(module = "应收账单", operType = OperType.CREATE,
            entityClass = FinArInvoice.class, idExpr = "#result.data.id")
    public R<ArDtos.InvoiceView> invoice(@Valid @RequestBody ArDtos.CreateInvoiceCmd command) {
        return R.ok(arService.createInvoice(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 确认收款并核销。
     *
     * @param command 命令
     * @return 收款视图
     */
    @PostMapping("/receive")
    @PreAuthorize("hasAuthority('finance:receipt:create')")
    @OperLog(module = "收款", operType = OperType.CREATE,
            entityClass = FinReceipt.class, idExpr = "#result.data.id")
    public R<ArDtos.ReceiptView> receive(@Valid @RequestBody ArDtos.ReceiveCmd command) {
        return R.ok(arService.receive(ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 取消已确认收款并回滚应收核销、信控占用及总账凭证。
     *
     * @param id      收款 ID
     * @param command 取消命令
     * @return 收款视图
     */
    @PostMapping("/receipt/{id}/cancel")
    @PreAuthorize("hasAuthority('finance:receipt:cancel')")
    @OperLog(module = "收款", operType = OperType.UPDATE,
            entityClass = FinReceipt.class, idExpr = "#id")
    public R<ArDtos.ReceiptView> cancelReceipt(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ArDtos.CancelReceiptCmd command) {
        return R.ok(arService.cancelReceipt(ServiceIdentityContext.requireTenantId(), id, command));
    }

    /**
     * 查询收款单列表。
     *
     * @param partnerId 伙伴 ID，可空
     * @return 收款视图列表
     */
    @GetMapping("/receipts")
    @PreAuthorize("hasAuthority('finance:ar:list')")
    public R<List<ArDtos.ReceiptView>> receipts(
            @RequestParam(required = false) @Positive Long partnerId) {
        return R.ok(arService.listReceipts(ServiceIdentityContext.requireTenantId(), partnerId));
    }

    /**
     * 贷项冲减应收。
     *
     * @param command 命令
     * @return 受影响未清应收
     */
    @PostMapping("/credit")
    @PreAuthorize("hasAuthority('finance:credit:create')")
    public R<ArDtos.BalanceView> credit(@Valid @RequestBody ArDtos.CreditCmd command) {
        return R.ok(arService.creditNote(ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 查询未清应收。
     *
     * @param partnerId 伙伴 ID，可空
     * @return 未清应收
     */
    @GetMapping("/balances")
    @PreAuthorize("hasAuthority('finance:ar:list')")
    public R<List<ArDtos.BalanceView>> balances(
            @RequestParam(required = false) @Positive Long partnerId) {
        return R.ok(arService.balances(ServiceIdentityContext.requireTenantId(), partnerId));
    }
}
