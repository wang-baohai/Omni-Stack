package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.ProcurementMatchDtos;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.entity.FinApBalance;
import com.omni.finance.entity.FinBankStatementAccount;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinMatchQuota;
import com.omni.finance.entity.FinSupplierCredit;
import com.omni.finance.entity.FinSupplierInvoice;
import com.omni.finance.entity.FinSupplierInvoiceLine;
import com.omni.finance.entity.FinTaxReceipt;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinApBalanceMapper;
import com.omni.finance.mapper.FinBankStatementAccountMapper;
import com.omni.finance.mapper.FinMatchQuotaMapper;
import com.omni.finance.mapper.FinPaymentAllocationMapper;
import com.omni.finance.mapper.FinSupplierCreditMapper;
import com.omni.finance.mapper.FinSupplierInvoiceLineMapper;
import com.omni.finance.mapper.FinSupplierInvoiceMapper;
import com.omni.finance.mapper.FinTaxReceiptMapper;
import com.omni.finance.service.InventoryFinanceService.SupplierReturnPosted;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.TaxPostingRuleService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 在原退货动作与 C-22 回执锁下同时更新往来、匹配额度和库存退货凭证。 */
@Component
@RequiredArgsConstructor
class SupplierReturnCreditPosting {
    static final String UNCLAIMED_INPUT_VAT = "UNCLAIMED_INPUT_VAT";
    private static final Set<String> OTHER_CONTROLS = Set.of("1001", "1002", "1122", "1221", "1222", "1405", "1601", "1901");

    private final FinTaxReceiptMapper receipts;
    private final FinSupplierInvoiceMapper invoices;
    private final FinSupplierInvoiceLineMapper invoiceLines;
    private final FinMatchQuotaMapper quotas;
    private final FinApBalanceMapper payables;
    private final FinSupplierCreditMapper credits;
    private final FinPaymentAllocationMapper paymentAllocations;
    private final FinAccountMapper accounts;
    private final FinBankStatementAccountMapper bankAccounts;
    private final ProcurementInternalClient procurement;
    private final InventoryPostingResolver resolver;
    private final TaxPostingRuleService rules;
    private final LedgerPostingService ledgerPosting;
    private final ObjectMapper json;

    SupplierReturnPosted post(FinLedger ledger, FinTaxReceipt row, TaxReceiptDtos.Import red,
                              InventoryPostingEvent event, TaxReceiptDtos.CreditRecoveryDecision recovery) {
        if (red.lines().size() != 1 || !"CONFIRMED".equals(event.field("status"))) {
            throw new BusinessException(409, "采购红字须对应一个已确认的库存退货及其采购行");
        }
        TaxReceiptDtos.Line redLine = red.lines().getFirst();
        BigDecimal returnedQuantity = event.supplierReturnQuantity();
        Amounts credit = Amounts.from(redLine);
        if (!redLine.sourceLineId().equals(event.requireId("purchaseOrderLineId"))
                || credit.quantity().compareTo(returnedQuantity) > 0 || credit.net().signum() <= 0) {
            throw new BusinessException(409, "红字采购行、正数退货数量或可贷未税金额与库存退货不符");
        }
        if (red.invoiceDate().isBefore(event.businessDate())
                || !YearMonth.from(event.businessDate()).equals(YearMonth.from(red.invoiceDate()))) {
            throw new BusinessException(409, "红字须按批准期间处理，库存退货与红字跨期时请核对调整依据");
        }
        resolver.requirePurchaseReturnAccrual(event, ledger);
        FinTaxReceipt original = originalReceipt(ledger, red);
        TaxReceiptDtos.Import blue = json.readValue(original.getContentJson(), TaxReceiptDtos.Import.class);
        TaxReceiptDtos.Line blueLine = originalLine(blue, red, redLine);
        FinSupplierInvoice invoice = sourceInvoice(ledger, original, red, redLine);
        FinSupplierInvoiceLine invoiceLine = invoiceLines.selectOne(new LambdaQueryWrapper<FinSupplierInvoiceLine>()
                .eq(FinSupplierInvoiceLine::getTenantId, ledger.getTenantId())
                .eq(FinSupplierInvoiceLine::getInvoiceId, invoice.getId())
                .eq(FinSupplierInvoiceLine::getMatchRevisionNo, invoice.getMatchRevisionNo())
                .eq(FinSupplierInvoiceLine::getPoLineId, redLine.sourceLineId()));
        if (invoiceLine == null || !"MATCHED".equals(invoiceLine.getStatus())
                || invoiceLine.getMatchedQty().compareTo(new BigDecimal(blueLine.quantity())) != 0
                || invoiceLine.getTotalAmount().compareTo(new BigDecimal(blueLine.netAmount())) != 0) {
            throw new BusinessException(409, "原供应商账单的已匹配分摊与原票行不一致");
        }
        var source = purchaseSource(ledger, red, redLine);
        FinMatchQuota quota = quotas.selectForUpdate(ledger.getTenantId(), ledger.getId(), redLine.sourceLineId());
        validateCredit(ledger, original, blueLine, invoiceLine, quota, credit,
                new BigDecimal(source.getTaxSnapshot().configuration().rate()));
        if (returnedQuantity.compareTo(new BigDecimal(source.getReturnedQty())) > 0) {
            throw new BusinessException(409, "待采购端确认并计入原订单行的退货数量");
        }
        BigDecimal unbilled = event.value().subtract(credit.net());
        if (unbilled.signum() < 0 || (returnedQuantity.compareTo(credit.quantity()) == 0 && unbilled.signum() != 0)) {
            throw new BusinessException(409, "红字未税金额与原库存退货计价不一致");
        }
        if (returnedQuantity.compareTo(credit.quantity()) > 0
                && (quota.getMatchedQty().subtract(credit.quantity()).compareTo(new BigDecimal(source.getInvoiceEligibleQty())) > 0
                    || unbilled.compareTo(returnedQuantity.subtract(credit.quantity()).multiply(invoiceLine.getUnitPrice())
                        .setScale(2, RoundingMode.HALF_UP)) != 0)) {
            throw new BusinessException(409, "已开票部分的红字数量不足，或未开票部分与原库存成本不符");
        }
        var rule = rules.frozenPurchase(ledger, red.providerCode(), original.getPostingRuleVersion(),
                original.getPostingApprovalRef());
        CreditApplication application = applyPayableCredit(ledger, invoice, credit.gross(), recovery, red.invoiceDate());
        quota.setMatchedQty(quota.getMatchedQty().subtract(credit.quantity()));
        quota.setMatchedAmount(quota.getMatchedAmount().subtract(credit.net()));
        if (quotas.updateById(quota) != 1) {
            throw new BusinessException(409, "原采购匹配额度已变化，请核对后重试");
        }
        var voucher = ledgerPosting.postPurchaseReturnCredit(ledger.getTenantId(),
                voucherRequest(ledger, row.getId(), red, event, credit, application, unbilled, rule.accountCode()), rule.version());
        storeCredit(ledger, row, event, original, invoiceLine, application, credit, voucher.getId());
        return new SupplierReturnPosted(voucher, rule.approvalRef());
    }

    private FinTaxReceipt originalReceipt(FinLedger ledger, TaxReceiptDtos.Import red) {
        List<FinTaxReceipt> found = receipts.selectList(new LambdaQueryWrapper<FinTaxReceipt>()
                .eq(FinTaxReceipt::getTenantId, ledger.getTenantId()).eq(FinTaxReceipt::getLedgerId, ledger.getId())
                .eq(FinTaxReceipt::getProviderCode, red.providerCode())
                .eq(FinTaxReceipt::getExternalReceiptNo, red.originalReceiptNo())
                .eq(FinTaxReceipt::getStatus, "MATCHED").isNotNull(FinTaxReceipt::getPostingVoucherId)
                .last("LIMIT 2"));
        if (found.size() != 1) {
            throw new BusinessException(409, "缺少唯一的已过账原采购票据版本");
        }
        return found.getFirst();
    }

    private static TaxReceiptDtos.Line originalLine(TaxReceiptDtos.Import blue, TaxReceiptDtos.Import red,
                                                    TaxReceiptDtos.Line redLine) {
        if (!"INVOICE".equals(blue.kind()) || !"PURCHASE".equals(blue.direction())
                || !blue.legalEntityCode().equals(red.legalEntityCode()) || !blue.currencyCode().equals(red.currencyCode())
                || !blue.partnerId().equals(red.partnerId()) || !blue.invoiceType().equals(red.invoiceType())
                || red.invoiceDate().isBefore(blue.invoiceDate())) {
            throw new BusinessException(409, "红字回执的方向、法人、币种、日期或往来方与原票据不符");
        }
        return blue.lines().stream().filter(line -> line.sourceOrderId().equals(redLine.sourceOrderId())
                && line.sourceLineId().equals(redLine.sourceLineId()) && line.taxCode().equals(redLine.taxCode()))
                .findFirst().orElseThrow(() -> new BusinessException(409, "红字回执未关联原发票的采购行或冻结税码"));
    }

    private FinSupplierInvoice sourceInvoice(FinLedger ledger, FinTaxReceipt original, TaxReceiptDtos.Import red,
                                              TaxReceiptDtos.Line redLine) {
        FinSupplierInvoice invoice = invoices.selectOne(new LambdaQueryWrapper<FinSupplierInvoice>()
                .eq(FinSupplierInvoice::getTenantId, ledger.getTenantId())
                .eq(FinSupplierInvoice::getLedgerId, ledger.getId())
                .eq(FinSupplierInvoice::getTaxReceiptId, original.getId())
                .eq(FinSupplierInvoice::getVoucherId, original.getPostingVoucherId())
                .eq(FinSupplierInvoice::getPoId, redLine.sourceOrderId())
                .eq(FinSupplierInvoice::getSupplierId, red.partnerId())
                .eq(FinSupplierInvoice::getCurrencyCode, red.currencyCode())
                .eq(FinSupplierInvoice::getLegalEntityCode, red.legalEntityCode())
                .eq(FinSupplierInvoice::getStatus, "MATCHED"));
        if (invoice == null) {
            throw new BusinessException(409, "原票缺少同账簿、同采购订单的有效应付子账");
        }
        return invoice;
    }

    private ProcurementMatchDtos.MatchLine purchaseSource(FinLedger ledger, TaxReceiptDtos.Import red, TaxReceiptDtos.Line line) {
        Long tenant = ledger.getTenantId();
        try {
            var response = procurement.matchContext(tenant, tenant, line.sourceOrderId());
            var order = response == null || response.getCode() != 200 ? null : response.getData();
            if (order == null || !red.partnerId().equals(order.getSupplierId())
                    || !red.legalEntityCode().equals(order.getLegalEntityCode())
                    || !red.currencyCode().equals(order.getCurrencyCode())) {
                throw new BusinessException(409, "采购来源暂不可核对或法人与往来对象已变化");
            }
            var source = order.getLines().stream().filter(item -> line.sourceLineId().equals(item.getPoLineId()))
                    .findFirst().orElseThrow(() -> new BusinessException(409, "采购订单缺少原票据关联行"));
            var config = source.getTaxSnapshot() == null ? null : source.getTaxSnapshot().configuration();
            if (config == null || !red.providerCode().equals(config.providerCode())
                    || !red.invoiceType().equals(config.invoiceType()) || !line.taxCode().equals(config.taxCode())) {
                throw new BusinessException(409, "采购行缺少与原票据一致的冻结税务配置");
            }
            return source;
        } catch (FeignException exception) {
            throw new BusinessException(409, "采购来源暂不可核对，请稍后按原红字票据重试");
        }
    }

    private void validateCredit(FinLedger ledger, FinTaxReceipt original, TaxReceiptDtos.Line blueLine,
                                FinSupplierInvoiceLine invoiceLine, FinMatchQuota quota, Amounts credit, BigDecimal rate) {
        if (quota == null || quota.getDeleted() != 0 || quota.getMatchedQty().compareTo(credit.quantity()) < 0
                || quota.getMatchedAmount().compareTo(credit.net()) < 0) {
            throw new BusinessException(409, "采购行的当前开票匹配额度不足");
        }
        List<FinSupplierCredit> earlier = credits.selectList(new LambdaQueryWrapper<FinSupplierCredit>()
                .eq(FinSupplierCredit::getTenantId, ledger.getTenantId()).eq(FinSupplierCredit::getLedgerId, ledger.getId())
                .eq(FinSupplierCredit::getOriginalReceiptId, original.getId())
                .eq(FinSupplierCredit::getPoLineId, blueLine.sourceLineId()));
        BigDecimal cumulativeQty = credit.quantity();
        BigDecimal cumulativeNet = credit.net();
        BigDecimal cumulativeTax = credit.tax();
        for (FinSupplierCredit entry : earlier) {
            cumulativeQty = cumulativeQty.add(entry.getQuantity());
            cumulativeNet = cumulativeNet.add(entry.getNetAmount());
            cumulativeTax = cumulativeTax.add(entry.getTaxAmount());
        }
        int quantityLimit = cumulativeQty.compareTo(new BigDecimal(blueLine.quantity()));
        BigDecimal expectedNet = quantityLimit == 0 ? new BigDecimal(blueLine.netAmount())
                : cumulativeQty.multiply(invoiceLine.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal expectedTax = quantityLimit == 0 ? new BigDecimal(blueLine.taxAmount())
                : expectedNet.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        if (quantityLimit > 0 || cumulativeNet.compareTo(expectedNet) != 0 || cumulativeTax.compareTo(expectedTax) != 0
                || cumulativeNet.compareTo(new BigDecimal(blueLine.netAmount())) > 0
                || cumulativeTax.compareTo(new BigDecimal(blueLine.taxAmount())) > 0) {
            throw new BusinessException(409, "累计贷项数量、未税金额或税额超出原票据可贷范围");
        }
    }

    private CreditApplication applyPayableCredit(FinLedger ledger, FinSupplierInvoice invoice, BigDecimal gross,
                       TaxReceiptDtos.CreditRecoveryDecision decision, LocalDate businessDate) {
        FinApBalance ap = payables.selectForUpdateByInvoice(ledger.getTenantId(), invoice.getId());
        if (ap == null || ap.getDeleted() != 0 || !ledger.getId().equals(ap.getLedgerId())
                || !invoice.getSupplierId().equals(ap.getSupplierId()) || !invoice.getCurrencyCode().equals(ap.getCurrencyCode())) {
            throw new BusinessException(409, "原账单缺少可核对的应付余额");
        }
        BigDecimal open = ap.getOutstandingAmount();
        if (open.signum() < 0 || !(open.signum() == 0 ? "PAID" : "OPEN").equals(ap.getStatus())
                || ap.getOriginalAmount().subtract(ap.getPaidAmount()).subtract(ap.getCreditedAmount()).compareTo(open) != 0) {
            throw new BusinessException(409, "原应付余额与原始金额、付款及历史贷项不符");
        }
        BigDecimal applied = open.min(gross);
        BigDecimal balanceToRecover = gross.subtract(applied);
        if (balanceToRecover.signum() == 0 && decision != null) {
            throw new BusinessException(409, "此贷项可全额冲减未清应付，无待追回款项");
        }
        Recovery recovery = balanceToRecover.signum() == 0 ? null
                : authorizeRecovery(ledger, ap, balanceToRecover, decision, businessDate);
        if (applied.signum() > 0) {
            BigDecimal outstanding = open.subtract(applied);
            ap.setCreditedAmount(ap.getCreditedAmount().add(applied));
            ap.setOutstandingAmount(outstanding);
            ap.setStatus(outstanding.signum() == 0 ? "PAID" : "OPEN");
            if (payables.updateById(ap) != 1) {
                throw new BusinessException(409, "应付余额已变化，请核对付款情况后重试");
            }
        }
        return new CreditApplication(ap.getId(), applied, recovery);
    }

    private Recovery authorizeRecovery(FinLedger ledger, FinApBalance ap, BigDecimal amount,
                        TaxReceiptDtos.CreditRecoveryDecision decision, LocalDate businessDate) {
        if (decision == null) {
            throw new BusinessException(409, "红字超过原未清应付，请提交已付款部分的退款或抵扣批准依据");
        }
        String code = decision.accountCode().strip();
        FinAccount account = accounts.selectOne(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, ledger.getTenantId()).eq(FinAccount::getLedgerId, ledger.getId())
                .eq(FinAccount::getAccountCode, code).eq(FinAccount::getStatus, 1)
                .eq(FinAccount::getAccountType, "ASSET"));
        if (account == null || OTHER_CONTROLS.contains(account.getAccountCode())
                || bankAccounts.exists(new LambdaQueryWrapper<FinBankStatementAccount>()
                    .eq(FinBankStatementAccount::getTenantId, ledger.getTenantId())
                    .eq(FinBankStatementAccount::getLedgerId, ledger.getId())
                    .eq(FinBankStatementAccount::getAccountCode, account.getAccountCode()))) {
            throw new BusinessException(409, "请使用同账簿已批准的非结算类供应商待收科目");
        }
        var payments = paymentAllocations.confirmedForCreditRecovery(ledger.getTenantId(), ledger.getId(),
                ap.getInvoiceId(), ap.getSupplierId(), ap.getId(), businessDate);
        BigDecimal paid = payments.stream().map(payment -> new BigDecimal(payment.amount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal priorRecovery = credits.selectList(new LambdaQueryWrapper<FinSupplierCredit>()
                .eq(FinSupplierCredit::getTenantId, ledger.getTenantId()).eq(FinSupplierCredit::getLedgerId, ledger.getId())
                .eq(FinSupplierCredit::getApBalanceId, ap.getId()).isNotNull(FinSupplierCredit::getRecoveryMethod))
                .stream().map(credit -> credit.getGrossAmount().subtract(credit.getApAppliedAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (paid.compareTo(ap.getPaidAmount()) != 0 || priorRecovery.add(amount).compareTo(paid) > 0) {
            throw new BusinessException(409, "缺少可核对的原付款分摊，或累计追回金额超过有效原付款");
        }
        return new Recovery(decision.method(), account.getAccountCode(), decision.approvalRef().strip(), amount, payments);
    }

    private static LedgerDtos.PostingRequest voucherRequest(FinLedger ledger, Long receiptId,
                 TaxReceiptDtos.Import red, InventoryPostingEvent event, Amounts credit,
                 CreditApplication application, BigDecimal unbilled, String taxAccount) {
        var request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(ledger.getLedgerCode());
        request.setLegalEntityCode(ledger.getLegalEntityCode());
        request.setCurrencyCode(ledger.getBaseCurrency());
        request.setBusinessDate(red.invoiceDate());
        request.setSourceDomain(event.sourceDomain());
        request.setSourceActionId(event.sourceAction());
        request.setPostingType(event.postingType());
        request.setMemo("库存退货红字贷项 " + receiptId);
        var lines = new ArrayList<LedgerDtos.PostingLine>();
        if (application.applied().signum() > 0) {
            lines.add(line("2202", application.applied(), true, receiptId, event));
        }
        if (application.recovery() != null) {
            lines.add(line(application.recovery().accountCode(), application.recovery().amount(), true, receiptId, event));
        }
        if (unbilled.signum() > 0) {
            lines.add(line("2202.01", unbilled, true, receiptId, event));
        }
        lines.add(line("1405", event.value(), false, receiptId, event));
        if (credit.tax().signum() > 0) {
            lines.add(line(taxAccount, credit.tax(), false, receiptId, event));
        }
        request.setLines(lines);
        return request;
    }

    private static LedgerDtos.PostingLine line(String account, BigDecimal amount, boolean debit, Long receiptId,
                                               InventoryPostingEvent event) {
        var line = new LedgerDtos.PostingLine();
        line.setAccountCode(account);
        line.setSourceDocumentId(receiptId.toString());
        line.setSourceLineId(event.requireField("sourceLineId", 64));
        if (debit) {
            line.setDebit(amount);
        } else {
            line.setCredit(amount);
        }
        return line;
    }

    private void storeCredit(FinLedger ledger, FinTaxReceipt receipt, InventoryPostingEvent event, FinTaxReceipt original,
                             FinSupplierInvoiceLine line, CreditApplication application, Amounts amount, Long voucherId) {
        var credit = new FinSupplierCredit();
        credit.setId(receipt.getId());
        credit.setTenantId(ledger.getTenantId());
        credit.setLedgerId(ledger.getId());
        credit.setOriginalReceiptId(original.getId());
        credit.setInvoiceId(line.getInvoiceId());
        credit.setApBalanceId(application.balanceId());
        credit.setPoLineId(line.getPoLineId());
        credit.setProjectId(line.getProjectId());
        credit.setReturnActionId(event.sourceAction());
        credit.setInventoryMovementId(event.requireId("movementId"));
        credit.setVoucherId(voucherId);
        credit.setProviderCode(receipt.getProviderCode());
        credit.setExternalReceiptNo(receipt.getExternalReceiptNo());
        credit.setTaxTreatment(UNCLAIMED_INPUT_VAT);
        credit.setQuantity(amount.quantity());
        credit.setNetAmount(amount.net());
        credit.setTaxAmount(amount.tax());
        credit.setGrossAmount(amount.gross());
        credit.setApAppliedAmount(application.applied());
        Recovery recovery = application.recovery();
        if (recovery != null) {
            credit.setRecoveryAccountCode(recovery.accountCode());
            credit.setRecoveryMethod(recovery.method());
            credit.setRecoveryApprovalRef(recovery.approvalRef());
            credit.setRecoveryPaymentRefs(json.writeValueAsString(recovery.payments()));
        }
        credit.setCreateBy(ServiceIdentityContext.require().username());
        credits.insert(credit);
    }

    private record Amounts(BigDecimal quantity, BigDecimal net, BigDecimal tax, BigDecimal gross) {
        private static Amounts from(TaxReceiptDtos.Line line) {
            return new Amounts(new BigDecimal(line.quantity()), new BigDecimal(line.netAmount()).negate(),
                    new BigDecimal(line.taxAmount()).negate(), new BigDecimal(line.grossAmount()).negate());
        }
    }

    private record CreditApplication(Long balanceId, BigDecimal applied, Recovery recovery) {
    }

    private record Recovery(String method, String accountCode, String approvalRef, BigDecimal amount,
                            List<TaxReceiptDtos.OriginalPayment> payments) {
    }
}
