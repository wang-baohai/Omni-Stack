package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.ProjectInternalClient;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinProjectCost;
import com.omni.finance.entity.FinRuleVersion;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinProjectCostMapper;
import com.omni.finance.mapper.FinRuleVersionMapper;
import com.omni.finance.mapper.ProjectProfitLedgerMapper;
import feign.FeignException;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** 按账簿的已批准生效期读取项目的当期凭证归集。 */
@Slf4j
@Component
@RequiredArgsConstructor
class ProjectProfitAccounting {
    static final String RULE_CODE = "PROJECT-PROFIT-ACCRUAL";
    private static final int MOVEMENT_PAGE_SIZE = 100;

    private final FinLedgerMapper ledgers;
    private final FinRuleVersionMapper rules;
    private final FinProjectCostMapper legacyCosts;
    private final ProjectProfitLedgerMapper entries;
    private final SalesInternalClient sales;
    private final ObjectMapper json;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    FinRuleVersion rule(FinLedger ledger, YearMonth period) {
        return rules.selectOne(new LambdaQueryWrapper<FinRuleVersion>()
                .eq(FinRuleVersion::getTenantId, ledger.getTenantId()).eq(FinRuleVersion::getLedgerId, ledger.getId())
                .eq(FinRuleVersion::getRuleCode, RULE_CODE).eq(FinRuleVersion::getStatus, "ACTIVE")
                .le(FinRuleVersion::getEffectiveFrom, period.atDay(1))
                .orderByDesc(FinRuleVersion::getEffectiveFrom, FinRuleVersion::getVersionNo).last("LIMIT 1"));
    }

    Report report(Long tenantId, Long projectId, String periodCode, ProjectInternalClient.PaymentScope scope,
                  boolean includeInventoryCost) {
        FinLedger ledger = ledgers.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId).eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1));
        FinRuleVersion rule = ledger == null ? null : rule(ledger, YearMonth.parse(periodCode));
        if (rule == null) {
            return null;
        }
        try {
            if (scope == null || !ledger.getLegalEntityCode().equals(scope.legalEntityCode())
                    || !ledger.getBaseCurrency().equals(scope.currencyCode())) {
                throw new BusinessException(409, "该项目缺少与已启用归集规则一致的法人、币种和账簿依据");
            }
            List<ProjectProfitLedgerMapper.Entry> source = new ArrayList<>(entries.financeEntries(tenantId,
                    ledger.getId(), projectId, periodCode));
            if (includeInventoryCost) {
                source.addAll(inventoryEntries(ledger, projectId, periodCode));
            }
            source.sort(Comparator.comparing(ProjectProfitLedgerMapper.Entry::voucherId));
            boolean review = hasLegacyRevenue(ledger, projectId, periodCode) || source.stream()
                    .anyMatch(item -> "UNASSIGNED_CREDIT".equals(item.sourceType()));
            metric(review ? "review" : "read");
            if (review) {
                log.warn("项目凭证归集需要核对旧收入或未分配贷项 projectId={}, period={}", projectId, periodCode);
            }
            return new Report(RULE_CODE + ":v" + rule.getVersionNo(), source, review);
        } catch (BusinessException exception) {
            metric("unavailable");
            log.warn("项目凭证归集暂不可用 projectId={}, period={}, code={}", projectId, periodCode, exception.getCode());
            throw exception;
        }
    }

    private boolean hasLegacyRevenue(FinLedger ledger, Long projectId, String period) {
        return legacyCosts.exists(new LambdaQueryWrapper<FinProjectCost>()
                .eq(FinProjectCost::getTenantId, ledger.getTenantId()).eq(FinProjectCost::getProjectId, projectId)
                .eq(FinProjectCost::getPeriod, period).eq(FinProjectCost::getSourceType, "REVENUE")
                .eq(FinProjectCost::getStatus, "ACTIVE"));
    }

    private List<ProjectProfitLedgerMapper.Entry> inventoryEntries(FinLedger ledger, Long projectId, String period) {
        Long tenantId = ledger.getTenantId();
        List<ProjectProfitLedgerMapper.Entry> result = new ArrayList<>();
        Long afterId = null;
        List<SalesInternalClient.FulfillmentView> batch;
        do {
            batch = movements(tenantId, projectId, afterId);
            if (batch.isEmpty()) {
                break;
            }
            List<Movement> facts = new ArrayList<>(batch.size());
            for (var row : batch) {
                if (row == null || row.getId() == null || row.getId() <= (afterId == null ? 0L : afterId)
                        || !Objects.equals(projectId, row.getProjectId()) || row.getInventoryRefId() == null
                        || row.getOrderId() == null || row.getOrderLineId() == null || row.getActionId() == null
                        || !"POSTED".equals(row.getStatus())) {
                    throw unusableSalesSource();
                }
                switch (row.getActionType()) {
                    case "DELIVER" -> facts.add(new Movement(row.getActionId(), row.getActionId(),
                            row.getOrderId(), row.getOrderLineId(), "SALES_COGS"));
                    case "RETURN" -> {
                        if (row.getOriginalActionId() == null) {
                            throw unusableSalesSource();
                        }
                        facts.add(new Movement(row.getActionId(), row.getOriginalActionId(),
                                row.getOrderId(), row.getOrderLineId(), "SALES_RETURN"));
                    }
                    case null, default -> throw unusableSalesSource();
                }
                afterId = row.getId();
            }
            result.addAll(entries.inventoryCost(tenantId, ledger.getId(), period, json.writeValueAsString(facts)));
        } while (batch.size() == MOVEMENT_PAGE_SIZE);
        return result;
    }

    private List<SalesInternalClient.FulfillmentView> movements(Long tenantId, Long projectId, Long afterId) {
        R<List<SalesInternalClient.FulfillmentView>> response;
        try {
            response = sales.projectMovements(tenantId, tenantId, projectId, afterId);
        } catch (FeignException exception) {
            throw unusableSalesSource();
        }
        if (response == null || response.getCode() != 200 || response.getData() == null
                || response.getData().size() > MOVEMENT_PAGE_SIZE) {
            throw unusableSalesSource();
        }
        return response.getData();
    }

    private static BusinessException unusableSalesSource() {
        return new BusinessException(503, "项目销售履约来源暂时无法核对");
    }

    private static void metric(String result) {
        Metrics.counter("omni.finance.project.profit.accounting", "result", result).increment();
    }

    record Report(String version, List<ProjectProfitLedgerMapper.Entry> entries, boolean needsReview) {
    }

    private record Movement(String actionId, String valuationAction, Long orderId, Long orderLineId, String postingType) {
    }
}
