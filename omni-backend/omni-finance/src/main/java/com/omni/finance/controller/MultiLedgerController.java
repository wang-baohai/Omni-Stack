package com.omni.finance.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.MultiLedgerDtos;
import com.omni.finance.dto.OpeningClosingDtos;
import com.omni.finance.service.MultiLedgerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 多法人账簿、外币与内部往来控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/finance/multibook")
@RequiredArgsConstructor
public class MultiLedgerController {

    private final MultiLedgerService multiLedgerService;

    /**
     * 查询可用账簿。
     *
     * @return 账簿列表
     */
    @GetMapping("/books")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<List<MultiLedgerDtos.BookView>> books() {
        return R.ok(multiLedgerService.books(
                ServiceIdentityContext.requireTenantId()));
    }

    /**
     * 导入指定账簿期初。
     *
     * @param command 期初命令
     * @return 账簿状态
     */
    @PostMapping("/opening")
    @PreAuthorize("hasAuthority('finance:opening:import')")
    public R<MultiLedgerDtos.BookView> opening(
            @Valid @RequestBody MultiLedgerDtos.BookOpeningCmd command) {
        return R.ok(multiLedgerService.openBook(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 保存汇率快照。
     *
     * @param command 汇率命令
     * @return 汇率视图
     */
    @PostMapping("/rates")
    @PreAuthorize("hasAuthority('finance:invoice:create')")
    public R<MultiLedgerDtos.RateView> saveRate(
            @Valid @RequestBody MultiLedgerDtos.RateCmd command) {
        return R.ok(multiLedgerService.saveRate(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 查询汇率快照。
     *
     * @param ledgerCode 账簿编码
     * @return 汇率列表
     */
    @GetMapping("/rates")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<List<MultiLedgerDtos.RateView>> rates(
            @RequestParam(required = false) String ledgerCode) {
        return R.ok(multiLedgerService.rates(
                ServiceIdentityContext.requireTenantId(), ledgerCode));
    }

    /**
     * 指定账簿试算平衡。
     *
     * @param ledgerCode 账簿编码
     * @param periodCode 期间
     * @return 试算平衡
     */
    @GetMapping("/trial")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<OpeningClosingDtos.TrialBalanceView> trial(
            @RequestParam String ledgerCode,
            @RequestParam String periodCode) {
        return R.ok(multiLedgerService.trial(
                ServiceIdentityContext.requireTenantId(), ledgerCode, periodCode));
    }

    /**
     * 创建外币应收账单。
     *
     * @param command 账单命令
     * @return 账单视图
     */
    @PostMapping("/fx-invoice")
    @PreAuthorize("hasAuthority('finance:ar:create')")
    public R<MultiLedgerDtos.FxInvoiceView> fxInvoice(
            @Valid @RequestBody MultiLedgerDtos.FxInvoiceCmd command) {
        return R.ok(multiLedgerService.createFxInvoice(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 外币收款。
     *
     * @param command 收款命令
     * @return 收款视图
     */
    @PostMapping("/fx-receipt")
    @PreAuthorize("hasAuthority('finance:receipt:create')")
    public R<MultiLedgerDtos.FxReceiptView> fxReceipt(
            @Valid @RequestBody MultiLedgerDtos.FxReceiptCmd command) {
        return R.ok(multiLedgerService.receiveFx(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 内部往来双边过账。
     *
     * @param command 内部往来命令
     * @return 配对视图
     */
    @PostMapping("/intercompany")
    @PreAuthorize("hasAuthority('finance:closing:execute')")
    public R<MultiLedgerDtos.IntercompanyView> intercompany(
            @Valid @RequestBody MultiLedgerDtos.IntercompanyCmd command) {
        return R.ok(multiLedgerService.postIntercompany(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 查询内部往来配对。
     *
     * @return 配对列表
     */
    @GetMapping("/intercompany")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<List<MultiLedgerDtos.IntercompanyView>> intercompanyList() {
        return R.ok(multiLedgerService.intercompany(
                ServiceIdentityContext.requireTenantId()));
    }

    /**
     * 指定账簿现金流量表。
     *
     * @param ledgerCode 账簿编码
     * @param periodCode 期间
     * @return 现金流量表
     */
    @GetMapping("/cash-flow")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<MultiLedgerDtos.CashFlowView> cashFlow(
            @RequestParam String ledgerCode,
            @RequestParam String periodCode) {
        return R.ok(multiLedgerService.cashFlow(
                ServiceIdentityContext.requireTenantId(), ledgerCode, periodCode));
    }
}
