package com.omni.finance.service.impl;

import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.result.R;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.dto.ProcurementMatchDtos;
import com.omni.finance.dto.TaxReceiptDtos;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 用源域受控读取的原快照、计价和已交付数量核对归一化票据。 */
@Component
@RequiredArgsConstructor
class TaxReceiptMatcher {
    private static final Set<String> PURCHASE_CAN_MATCH = Set.of("CONFIRMED", "PARTIAL_RECEIVED", "RECEIVED", "CLOSED");
    private final ProcurementInternalClient procurement;
    private final SalesInternalClient sales;

    record Result(String status, String reason) {
    }

    Result evaluate(Long tenant, TaxReceiptDtos.Import receipt) {
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        for (TaxReceiptDtos.Line line : receipt.lines()) {
            var lineNet = decimal(line.netAmount());
            var lineTax = decimal(line.taxAmount());
            var lineGross = decimal(line.grossAmount());
            if (lineNet.add(lineTax).compareTo(lineGross) != 0) {
                return difference("来源行 " + line.sourceLineId() + " 的未税金额及税额之和与含税金额不一致");
            }
            net = net.add(lineNet);
            tax = tax.add(lineTax);
            gross = gross.add(lineGross);
        }
        if (net.compareTo(decimal(receipt.netAmount())) != 0 || tax.compareTo(decimal(receipt.taxAmount())) != 0
                || gross.compareTo(decimal(receipt.grossAmount())) != 0) {
            return difference("票据汇总的未税金额、税额或价税合计与行汇总不一致");
        }
        if ("CREDIT".equals(receipt.kind())) {
            return new Result("PENDING_CREDIT", "待核对原票据及实际退货凭据");
        }
        try {
            return "PURCHASE".equals(receipt.direction()) ? purchase(tenant, receipt) : sale(tenant, receipt);
        } catch (FeignException exception) {
            return pending();
        }
    }

    private Result purchase(Long tenant, TaxReceiptDtos.Import receipt) {
        Map<Long, ProcurementMatchDtos.MatchContext> orders = new HashMap<>();
        for (TaxReceiptDtos.Line line : receipt.lines()) {
            var order = orders.computeIfAbsent(line.sourceOrderId(),
                    id -> data(procurement.matchContext(tenant, tenant, id)));
            if (order == null) {
                return pending();
            }
            if (!Objects.equals(order.getSupplierId(), receipt.partnerId())
                    || !receipt.legalEntityCode().equals(order.getLegalEntityCode())
                    || !receipt.currencyCode().equals(order.getCurrencyCode())
                    || !PURCHASE_CAN_MATCH.contains(order.getStatus())) {
                return difference("采购订单 " + line.sourceOrderId() + " 的法人、往来方、币种或状态不符");
            }
            var source = order.getLines().stream().filter(item -> line.sourceLineId().equals(item.getPoLineId()))
                    .findFirst().orElse(null);
            if (source == null) {
                return difference("采购原订单不包含来源行 " + line.sourceLineId());
            }
            Result result = compare(receipt, line, source.getTaxSnapshot(),
                    decimal(source.getInvoiceEligibleQty()), decimal(source.getUnitPrice()));
            if (result != null) {
                return result;
            }
        }
        return new Result("MATCHED", null);
    }

    private Result sale(Long tenant, TaxReceiptDtos.Import receipt) {
        Map<Long, SalesInternalClient.OrderWithFulfillment> orders = new HashMap<>();
        for (TaxReceiptDtos.Line line : receipt.lines()) {
            var sourceOrder = orders.computeIfAbsent(line.sourceOrderId(), id -> data(sales.order(tenant, tenant, id)));
            if (sourceOrder == null || sourceOrder.getOrder() == null) {
                return pending();
            }
            var order = sourceOrder.getOrder();
            if (!Objects.equals(order.getPartnerId(), receipt.partnerId())
                    || !receipt.legalEntityCode().equals(order.getLegalEntityCode())
                    || !receipt.currencyCode().equals(order.getCurrencyCode())
                    || !"CONFIRMED".equals(order.getStatus())) {
                return difference("销售订单 " + line.sourceOrderId() + " 的法人、往来方、币种或状态不符");
            }
            var source = order.getLines().stream().filter(item -> line.sourceLineId().equals(item.getId()))
                    .findFirst().orElse(null);
            if (source == null) {
                return difference("销售原订单不包含来源行 " + line.sourceLineId());
            }
            BigDecimal netUnit = decimal(source.getUnitPrice())
                    .multiply(BigDecimal.ONE.subtract(decimal(source.getDiscountRate())));
            Result result = compare(receipt, line, source.getTaxSnapshot(),
                    decimal(source.getFulfilledQty()).subtract(decimal(source.getReturnedQty())), netUnit);
            if (result != null) {
                return result;
            }
        }
        return new Result("MATCHED", null);
    }

    private Result compare(TaxReceiptDtos.Import receipt, TaxReceiptDtos.Line line,
                           TaxConfigurationContracts.Snapshot snapshot, BigDecimal eligible, BigDecimal unit) {
        BigDecimal quantity = decimal(line.quantity());
        if (quantity.compareTo(eligible) > 0) {
            return new Result("PENDING_SOURCE", "来源行 " + line.sourceLineId() + " 的合格实收或交付净量不足");
        }
        if (snapshot == null) {
            return difference("来源行 " + line.sourceLineId() + " 没有可核对的税务快照");
        }
        var version = snapshot.configuration();
        if (!receipt.providerCode().equals(version.providerCode()) || !receipt.invoiceType().equals(version.invoiceType())
                || !line.taxCode().equals(version.taxCode())) {
            return difference("来源行 " + line.sourceLineId() + " 的外部平台、票种或税码不符");
        }
        var expected = snapshot.withNetAmount(quantity.multiply(unit));
        if (!expected.netAmount().equals(line.netAmount()) || !expected.estimatedTaxAmount().equals(line.taxAmount())
                || !expected.grossAmount().equals(line.grossAmount())) {
            return difference("来源行 " + line.sourceLineId() + " 的预期净额/税额/合计为 "
                    + expected.netAmount() + "/" + expected.estimatedTaxAmount() + "/" + expected.grossAmount());
        }
        return null;
    }

    private static <T> T data(R<T> result) {
        return result != null && result.getCode() == 200 ? result.getData() : null;
    }

    private static Result difference(String reason) {
        return new Result("DIFFERENCE", reason);
    }

    private static Result pending() {
        return new Result("PENDING_SOURCE", "来源单据暂不可核对，可按原票据重试");
    }

    private static BigDecimal decimal(String value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value);
    }
}
