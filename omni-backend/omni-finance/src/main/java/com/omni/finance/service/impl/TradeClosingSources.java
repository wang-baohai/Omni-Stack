package com.omni.finance.service.impl;

import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.result.R;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.mapper.FinLedgerMapper;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Objects;
import java.util.function.Supplier;

/** 使用来源服务的权威单据核对截止前的库存与过账回执。 */
@Component
@RequiredArgsConstructor
class TradeClosingSources {

    private final FinLedgerMapper ledgers;
    private final ProcurementInternalClient procurement;
    private final SalesInternalClient sales;

    Observation observe(FinLedger ledger, LocalDate asOfDate) {
        Long tenantId = ledger.getTenantId();
        String legalEntity = ledger.getLegalEntityCode();
        LocalDate openingDate = ledgers.activeOpeningDate(tenantId, ledger.getId(), asOfDate);
        String from = openingDate == null ? null : openingDate.toString();
        return new Observation(openingDate,
                read("采购", tenantId, legalEntity, openingDate, asOfDate,
                        () -> procurement.closingStockActions(tenantId, tenantId, legalEntity, from, asOfDate.toString())),
                read("销售", tenantId, legalEntity, openingDate, asOfDate,
                        () -> sales.closingStockActions(tenantId, tenantId, legalEntity, from, asOfDate.toString())));
    }

    private Source read(String name, Long tenantId, String legalEntity, LocalDate fromDate, LocalDate asOfDate,
                        Supplier<R<StockClosingContracts.Summary>> request) {
        try {
            var response = request.get();
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                return new Source(name, null, "来源回执不可用");
            }
            var report = response.getData();
            var progress = report.progress();
            if (!tenantId.equals(report.tenantId()) || !legalEntity.equals(report.legalEntityCode())
                    || !Objects.equals(fromDate, report.fromDate()) || !asOfDate.equals(report.asOfDate())
                    || progress == null || progress.actionCount() < 0 || progress.pendingCount() < 0
                    || progress.pendingCount() > progress.actionCount()
                    || progress.watermark() == null || !progress.watermark().matches("[0-9a-f]{64}")
                    || progress.pendingCount() > 0 && (progress.firstPendingAction() == null
                        || progress.firstPendingAction().isBlank())) {
                return new Source(name, null, "来源范围或统计无法核实");
            }
            return new Source(name, progress, null);
        } catch (FeignException exception) {
            return new Source(name, null, "来源回执调用失败 HTTP " + exception.status());
        }
    }

    record Observation(LocalDate openingDate, Source procurement, Source sales) {
        boolean blocked() {
            return procurement.blocked() || sales.blocked();
        }

        String detail() {
            return procurement.detail() + "；" + sales.detail();
        }
    }

    private record Source(String name, StockClosingContracts.Progress progress, String problem) {
        boolean blocked() {
            return progress == null || progress.pendingCount() > 0;
        }

        String detail() {
            if (progress == null) {
                return name + problem;
            }
            return name + "源单动作=" + progress.actionCount() + "，待回执=" + progress.pendingCount()
                    + (progress.pendingCount() > 0 ? "，首条=" + progress.firstPendingAction() : "")
                    + "，来源水位=" + progress.watermark();
        }
    }
}
