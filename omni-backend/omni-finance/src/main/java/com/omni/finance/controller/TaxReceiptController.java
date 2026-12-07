package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.dto.TaxReconciliationDtos;
import com.omni.finance.service.SupplierCreditSettlementService;
import com.omni.finance.service.TaxReconciliationService;
import com.omni.finance.service.TaxReceiptService;
import com.omni.finance.service.TaxReceiptPostingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

/** 接收已授权、已映射为 ERP 数据的外部票据。 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/finance/tax/receipts")
public class TaxReceiptController {
    private final TaxReceiptService receipts;
    private final TaxReceiptPostingService posting;
    private final SupplierCreditSettlementService settlement;
    private final TaxReconciliationService reconciliation;

    /** 按当前试点账簿读取核对结果。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:tax:read')")
    public R<PageResult<TaxReceiptDtos.View>> page(@RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size,
            @RequestParam(required = false) @Pattern(regexp = "MATCHED|DIFFERENCE|PENDING_SOURCE|PENDING_CREDIT|CREDIT_POSTED")
            String status) {
        return R.ok(receipts.page(page, size, status));
    }

    /** 读取与原版本不同的规范内容。 */
    @GetMapping("/{id}/conflicts")
    @PreAuthorize("hasAuthority('finance:tax:read')")
    public R<List<TaxReceiptDtos.View>> conflicts(@PathVariable @Positive Long id) {
        return R.ok(receipts.conflicts(id));
    }

    /** 以经过授权的外部清单核对当前账簿票据与入账凭证。 */
    @PostMapping("/reconciliation/preview")
    @PreAuthorize("hasAuthority('finance:tax:read')")
    public R<TaxReconciliationDtos.Report> reconcile(@Valid @RequestBody TaxReconciliationDtos.Preview batch) {
        return R.ok(reconciliation.preview(batch));
    }

    /** 接收规范票据，按原件和来源行核对。 */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:tax:import')")
    @OperLog(module = "外部票据核对", operType = OperType.IMPORT, recordParams = false, recordSnapshot = false)
    public R<TaxReceiptDtos.View> receive(@Valid @RequestBody TaxReceiptDtos.Import receipt) {
        return R.ok(receipts.receive(receipt));
    }

    /** 使用已复核的正向票据或采购红字生成往来子账及唯一凭证。 */
    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('finance:tax:post')")
    @OperLog(module = "外部票据过账", operType = OperType.UPDATE, recordParams = false, recordSnapshot = false)
    public R<TaxReceiptDtos.Posted> post(@PathVariable @Positive Long id, @Valid @RequestBody TaxReceiptDtos.Post command) {
        return R.ok(posting.post(id, command));
    }

    /** 以已导入入账回单完成已获批的供应商退款结算。 */
    @PostMapping("/{id}/refund")
    @PreAuthorize("hasAuthority('finance:tax:recover') and hasAuthority('finance:bank:match')")
    @OperLog(module = "供应商贷项结算", operType = OperType.UPDATE, recordParams = false, recordSnapshot = false)
    public R<TaxReceiptDtos.CreditSettlement> refund(@PathVariable @Positive Long id,
            @Valid @RequestBody TaxReceiptDtos.RefundSettlement command) {
        return R.ok(settlement.refund(id, command));
    }

    /** 以实际生效的依据冲减同供应商的目标应付。 */
    @PostMapping("/{id}/offset")
    @PreAuthorize("hasAuthority('finance:tax:recover')")
    @OperLog(module = "供应商贷项结算", operType = OperType.UPDATE, recordParams = false, recordSnapshot = false)
    public R<TaxReceiptDtos.CreditSettlement> offset(@PathVariable @Positive Long id,
            @Valid @RequestBody TaxReceiptDtos.OffsetSettlement command) {
        return R.ok(settlement.offset(id, command));
    }
}
