package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.dto.StocktakeAccountingView;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPeriod;
import com.omni.finance.entity.FinStocktakePending;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinStocktakePendingMapper;
import com.omni.finance.service.StocktakeAccountingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** 将库存来源及首证关联呈现给获授权的财务岗位。 */
@Service
@RequiredArgsConstructor
public class StocktakeAccountingServiceImpl implements StocktakeAccountingService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final FinStocktakePendingMapper pending;
    private final FinLedgerMapper ledgers;
    private final FinPeriodMapper periods;
    private final MasterFinancialAccessClient financialAccess;

    /** {@inheritDoc} */
    @Override
    public PageResult<StocktakeAccountingView> page(ServiceRequestIdentity actor, String ledgerCode, String periodCode,
                                                   String throughPeriod, String sourceActionId, int page, int size) {
        if (StringUtils.hasText(periodCode) && StringUtils.hasText(throughPeriod)) {
            throw new BusinessException(400, "请选择发生期间或期末待处理查询");
        }
        FinLedger ledger = ledgers.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, actor.tenantId())
                .eq(FinLedger::getLedgerCode, ledgerCode)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(404, "账簿不存在");
        }
        financialAccess.requireScope(actor.tenantId(), actor.userId(), ledger.getLegalEntityCode());
        LocalDate cutoff = StringUtils.hasText(throughPeriod) ? cutoff(ledger, throughPeriod) : null;
        Page<FinStocktakePending> result = pending.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<FinStocktakePending>()
                        .eq(FinStocktakePending::getTenantId, actor.tenantId())
                        .eq(FinStocktakePending::getLedgerId, ledger.getId())
                        .eq(StringUtils.hasText(periodCode), FinStocktakePending::getPeriodCode, periodCode)
                        .eq(StringUtils.hasText(sourceActionId), FinStocktakePending::getSourceActionId, sourceActionId)
                        .le(cutoff != null, FinStocktakePending::getBusinessDate, cutoff)
                        .and(cutoff != null, scope -> scope.isNull(FinStocktakePending::getResolutionDate)
                                .or().gt(FinStocktakePending::getResolutionDate, cutoff))
                        .orderByDesc(FinStocktakePending::getId));
        return new PageResult<>(result.getRecords().stream().map(row -> view(row, cutoff != null)).toList(),
                result.getTotal(), result.getSize(), result.getCurrent());
    }

    private LocalDate cutoff(FinLedger ledger, String periodCode) {
        FinPeriod period = periods.selectOne(new LambdaQueryWrapper<FinPeriod>()
                .eq(FinPeriod::getTenantId, ledger.getTenantId())
                .eq(FinPeriod::getLedgerId, ledger.getId())
                .eq(FinPeriod::getPeriodCode, periodCode));
        if (period == null) {
            throw new BusinessException(404, "账簿会计期间不存在");
        }
        return period.getEndDate();
    }

    private StocktakeAccountingView view(FinStocktakePending row, boolean asOf) {
        return new StocktakeAccountingView(
                row.getId(), row.getStocktakeId(), row.getMovementId(), row.getVoucherId(),
                row.getWarehouseCode(), row.getSkuCode(), row.getBatchNo(), row.getSourceDocumentId(),
                row.getSourceActionId(), row.getLegalEntityCode(), row.getBusinessDate(), row.getPeriodCode(),
                row.getDirection(), row.getBookQty().toPlainString(), row.getActualQty().toPlainString(),
                row.getReason(), row.getConfirmedByUserId(), row.getConfirmedBy(), row.getConfirmedAt().format(DATE_TIME),
                row.getInventoryAccountCode(), row.getPendingAccountCode(), row.getRuleVersion(), row.getApprovalRef(),
                row.getCurrencyCode(), row.getAmount().toPlainString(),
                (asOf ? row.getAmount() : row.getPendingAmount()).toPlainString(),
                asOf ? "PENDING" : row.getStatus(), row.getVersion(), row.getActiveResolutionId(),
                row.getResolutionVoucherId(), row.getResolutionDate());
    }
}
