package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.finance.client.InventoryInternalClient;
import com.omni.finance.client.ManufacturingInternalClient;
import com.omni.finance.dto.BankDtos;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.OpeningClosingDtos;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.entity.FinClosingBatch;
import com.omni.finance.entity.FinInboxEvent;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinOpeningBatch;
import com.omni.finance.entity.FinPeriod;
import com.omni.finance.entity.FinPostingException;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.entity.FinVoucherLine;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinClosingBalanceMapper;
import com.omni.finance.mapper.FinClosingBatchMapper;
import com.omni.finance.mapper.FinInboxEventMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinOpeningBatchMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinPostingExceptionMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.BankReconciliationService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.OpeningClosingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import feign.FeignException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 期初导入、关账与报表实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpeningClosingServiceImpl implements OpeningClosingService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> WIP_MOVEMENTS = Set.of("PROD_ISSUE", "PROD_RETURN", "FG_RECEIPT");
    private static final Set<String> CLOSING_DETAIL_ITEMS =
            Set.of("INVENTORY_GL", "WIP_CONTROL", "STOCKTAKE_CONTROL", "RECEIPT_ACCRUAL");
    private static final List<String> INVENTORY_CONSUMERS = List.of(
            InventoryPostingEvent.STOCK_CONSUMER, InventoryPostingEvent.STOCK_CONSUMER + "-conflict",
            InventoryPostingEvent.RETURN_CONSUMER, InventoryPostingEvent.RETURN_CONSUMER + "-conflict");
    private static final String WIP_BASIS = "business-date-v1";

    private final FinOpeningBatchMapper openingMapper;
    private final FinClosingBatchMapper closingMapper;
    private final FinLedgerMapper ledgerMapper;
    private final FinPeriodMapper periodMapper;
    private final FinAccountMapper accountMapper;
    private final FinVoucherMapper voucherMapper;
    private final FinVoucherLineMapper lineMapper;
    private final FinPostingExceptionMapper exceptionMapper;
    private final FinInboxEventMapper inboxMapper;
    private final FinClosingBalanceMapper closingBalanceMapper;
    private final LedgerPostingService ledgerPostingService;
    private final InventoryInternalClient inventoryInternalClient;
    private final ManufacturingInternalClient manufacturingInternalClient;
    private final TradeClosingSources tradeClosingSources;

    @Value("${omni.finance.inventory-warehouse-code:WH-PILOT-01}")
    private String inventoryWarehouseCode = "WH-PILOT-01";
    private final BankReconciliationService bankReconciliationService;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OpeningClosingDtos.OpeningBatchView importOpening(
            Long tenantId, OpeningClosingDtos.OpeningCmd command) {
        FinLedger ledger = requireLedger(tenantId);
        String sha = sha(command);
        FinOpeningBatch existing = findOpening(tenantId, ledger.getId(), command.getBatchKey());
        if (existing != null) {
            if (!sha.equals(existing.getPayloadSha256())) {
                throw new BusinessException(409, "相同期初批次提交了不同内容");
            }
            return openingView(existing);
        }
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("OPENING");
        posting.setSourceActionId(command.getBatchKey());
        posting.setPostingType("OPENING_BALANCE");
        posting.setBusinessDate(command.getOpeningDate());
        posting.setCurrencyCode(ledger.getBaseCurrency());
        posting.setMemo(command.getMemo());
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        BigDecimal totalDebit = ZERO;
        BigDecimal totalCredit = ZERO;
        for (OpeningClosingDtos.OpeningLine line : command.getLines()) {
            LedgerDtos.PostingLine postingLine = new LedgerDtos.PostingLine();
            postingLine.setAccountCode(line.getAccountCode());
            postingLine.setDebit(line.getDebit());
            postingLine.setCredit(line.getCredit());
            postingLine.setSourceDocumentId(command.getBatchKey());
            lines.add(postingLine);
            totalDebit = totalDebit.add(line.getDebit() == null ? ZERO : line.getDebit());
            totalCredit = totalCredit.add(line.getCredit() == null ? ZERO : line.getCredit());
        }
        posting.setLines(lines);
        LedgerDtos.VoucherView voucher = ledgerPostingService.postOpening(tenantId, posting);
        FinOpeningBatch batch = new FinOpeningBatch();
        batch.setTenantId(tenantId);
        batch.setLedgerId(ledger.getId());
        batch.setBatchKey(command.getBatchKey());
        batch.setPayloadSha256(sha);
        batch.setStatus("IMPORTED");
        batch.setTotalDebit(totalDebit.setScale(2, RoundingMode.HALF_UP));
        batch.setTotalCredit(totalCredit.setScale(2, RoundingMode.HALF_UP));
        batch.setVoucherId(voucher.getId());
        batch.setMemo(command.getMemo());
        batch.setVersion(0);
        batch.setDeleted(0);
        batch.setCreateBy("opening");
        batch.setUpdateBy("opening");
        try {
            openingMapper.insert(batch);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "期初批次已存在");
        }
        return openingView(batch);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public OpeningClosingDtos.InventoryOpeningView importInventoryOpening(
            Long tenantId, OpeningClosingDtos.InventoryOpeningCmd request) {
        if (!inventoryWarehouseCode.equals(request.warehouseCode())) {
            throw new BusinessException(409, "库存期初仓库超出当前试点账簿范围");
        }
        InventoryOpeningSource source = inventoryOpeningSource(tenantId, request.batchKey());
        BigDecimal stockValue = request.lines().stream().map(line -> new BigDecimal(line.value()))
                .reduce(ZERO, BigDecimal::add);
        if (stockValue.compareTo(source.stockAmount()) != 0) {
            throw new BusinessException(409, "同批库存期初金额与总账 1405 控制额不符");
        }
        FinVoucher voucher = source.voucher();
        // 库存只访问自己的 Schema 和 Master。等待其回执期间，本账簿不能并发进入关账。
        FinPeriod period = periodMapper.lockByDate(tenantId, voucher.getLedgerId(), voucher.getVoucherDate());
        source = inventoryOpeningSource(tenantId, request.batchKey());
        var guard = ledgerMapper.lockOpeningGuard(tenantId, voucher.getLedgerId(), voucher.getBusinessDate());
        boolean open = period != null && period.getId().equals(voucher.getPeriodId()) && "OPEN".equals(period.getStatus());
        boolean replayOnly = !open || guard != null && "ACTIVE".equals(guard.status());
        var command = new InventoryOpeningContracts.Command(source.batchKey(), voucher.getId(),
                voucher.getLegalEntityCode(), voucher.getCurrencyCode(), inventoryWarehouseCode,
                voucher.getBusinessDate(), replayOnly,
                request.lines().stream().map(OpeningClosingDtos.InventoryOpeningLine::toCommandLine).toList());
        R<InventoryOpeningContracts.Receipt> response;
        try {
            response = inventoryInternalClient.importOpening(tenantId, tenantId, command);
        } catch (FeignException exception) {
            throw new BusinessException(503, "库存期初响应暂不可用，请按原批次回查");
        }
        var result = inventoryOpeningView(source, requireInventoryOpeningResponse(response));
        if (!"MATCHED".equals(result.status())) {
            throw new BusinessException(409, "库存期初回执与原凭证不一致，请按原批次回查");
        }
        return result;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OpeningClosingDtos.InventoryOpeningView inventoryOpening(Long tenantId, String batchKey) {
        InventoryOpeningSource source = inventoryOpeningSource(tenantId, batchKey);
        R<InventoryOpeningContracts.Receipt> response;
        try {
            response = inventoryInternalClient.openingReceipt(tenantId, tenantId, source.batchKey());
        } catch (FeignException exception) {
            throw new BusinessException(503, "库存期初回执暂不可用");
        }
        return inventoryOpeningView(source, requireInventoryOpeningResponse(response));
    }

    private FinOpeningBatch findOpening(Long tenantId, Long ledgerId, String batchKey) {
        return openingMapper.findInLedger(tenantId, ledgerId, batchKey);
    }

    private InventoryOpeningSource inventoryOpeningSource(Long tenantId, String batchKey) {
        FinLedger ledger = requireLedger(tenantId);
        FinOpeningBatch batch = findOpening(tenantId, ledger.getId(), batchKey);
        if (batch == null || !"IMPORTED".equals(batch.getStatus()) || batch.getVoucherId() == null) {
            throw new BusinessException(404, "当前账簿未找到已过账的总账期初批次");
        }
        FinVoucher voucher = voucherMapper.usableOpening(ledger, batch, false);
        if (voucher == null) {
            throw new BusinessException(409, "总账期初凭证不可用于库存导入");
        }
        BigDecimal amount = lineMapper.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                        .eq(FinVoucherLine::getTenantId, tenantId).eq(FinVoucherLine::getVoucherId, voucher.getId())
                        .eq(FinVoucherLine::getAccountCode, "1405"))
                .stream().map(line -> line.getDebitAmount().subtract(line.getCreditAmount()))
                .reduce(ZERO, BigDecimal::add);
        return new InventoryOpeningSource(batch.getBatchKey(), voucher, amount);
    }

    private InventoryOpeningContracts.Receipt requireInventoryOpeningResponse(R<InventoryOpeningContracts.Receipt> response) {
        if (response == null) {
            throw new BusinessException(503, "库存期初回执暂不可用");
        }
        if (response.getCode() != 200) {
            if (Set.of(400, 404, 409, 423).contains(response.getCode())) {
                throw new BusinessException(response.getCode(), response.getMessage());
            }
            throw new BusinessException(503, "库存期初尚未确认，请按原批次回查");
        }
        return response.getData();
    }

    private OpeningClosingDtos.InventoryOpeningView inventoryOpeningView(InventoryOpeningSource source,
            InventoryOpeningContracts.Receipt receipt) {
        FinVoucher voucher = source.voucher();
        String amount = source.stockAmount().toPlainString();
        if (receipt == null) {
            return new OpeningClosingDtos.InventoryOpeningView("PENDING", voucher.getId(), amount, null);
        }
        boolean matched = source.batchKey().equals(receipt.batchKey()) && voucher.getId().equals(receipt.financeVoucherId())
                && voucher.getLegalEntityCode().equals(receipt.legalEntityCode())
                && voucher.getCurrencyCode().equals(receipt.currencyCode())
                && inventoryWarehouseCode.equals(receipt.warehouseCode())
                && voucher.getBusinessDate().equals(receipt.openingDate()) && amount.equals(receipt.totalValue());
        return new OpeningClosingDtos.InventoryOpeningView(matched ? "MATCHED" : "BLOCKED", voucher.getId(), amount, receipt);
    }

    private record InventoryOpeningSource(String batchKey, FinVoucher voucher, BigDecimal stockAmount) {
    }

    /** {@inheritDoc} */
    @Override
    public List<OpeningClosingDtos.OpeningBatchView> openings(Long tenantId) {
        FinLedger ledger = requireLedger(tenantId);
        return openingMapper.selectList(new LambdaQueryWrapper<FinOpeningBatch>()
                        .eq(FinOpeningBatch::getTenantId, tenantId)
                        .eq(FinOpeningBatch::getLedgerId, ledger.getId())
                        .orderByAsc(FinOpeningBatch::getId))
                .stream().map(this::openingView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public OpeningClosingDtos.TrialBalanceView trialBalance(Long tenantId, String periodCode) {
        FinLedger ledger = requireLedger(tenantId);
        List<FinVoucher> vouchers = voucherMapper.selectList(
                new LambdaQueryWrapper<FinVoucher>()
                        .eq(FinVoucher::getTenantId, tenantId)
                        .eq(FinVoucher::getLedgerId, ledger.getId())
                        .eq(FinVoucher::getPeriodCode, periodCode)
                        .in(FinVoucher::getStatus, "POSTED", "REVERSED"));
        Map<String, BigDecimal[]> sums = new LinkedHashMap<>();
        if (!vouchers.isEmpty()) {
            List<Long> ids = vouchers.stream().map(FinVoucher::getId).toList();
            for (FinVoucherLine line : lineMapper.selectList(
                    new LambdaQueryWrapper<FinVoucherLine>()
                            .eq(FinVoucherLine::getTenantId, tenantId)
                            .in(FinVoucherLine::getVoucherId, ids))) {
                BigDecimal[] pair = sums.computeIfAbsent(line.getAccountCode(),
                        key -> new BigDecimal[]{ZERO, ZERO});
                pair[0] = pair[0].add(line.getDebitAmount());
                pair[1] = pair[1].add(line.getCreditAmount());
            }
        }
        Map<String, FinAccount> accounts = ledgerAccounts(ledger);
        List<OpeningClosingDtos.AccountBalance> lines = new ArrayList<>();
        BigDecimal totalDebit = ZERO;
        BigDecimal totalCredit = ZERO;
        for (Map.Entry<String, BigDecimal[]> entry : sums.entrySet()) {
            FinAccount account = accounts.get(entry.getKey());
            OpeningClosingDtos.AccountBalance view = new OpeningClosingDtos.AccountBalance();
            view.setAccountCode(entry.getKey());
            view.setAccountName(account == null ? entry.getKey() : account.getAccountName());
            view.setAccountType(account == null ? "ASSET" : account.getAccountType());
            view.setDebit(entry.getValue()[0].toPlainString());
            view.setCredit(entry.getValue()[1].toPlainString());
            view.setBalance(entry.getValue()[0].subtract(entry.getValue()[1]).toPlainString());
            lines.add(view);
            totalDebit = totalDebit.add(entry.getValue()[0]);
            totalCredit = totalCredit.add(entry.getValue()[1]);
        }
        OpeningClosingDtos.TrialBalanceView result = new OpeningClosingDtos.TrialBalanceView();
        result.setPeriodCode(periodCode);
        result.setLines(lines);
        result.setTotalDebit(totalDebit.toPlainString());
        result.setTotalCredit(totalCredit.toPlainString());
        result.setBalanced(totalDebit.compareTo(totalCredit) == 0);
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public OpeningClosingDtos.ClosingView close(
            Long tenantId, OpeningClosingDtos.ClosingCmd command) {
        FinLedger ledger = requireLedger(tenantId);
        String requestHash = sha(command);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        FinClosingBatch attempt = transaction.execute(status -> beginClose(tenantId, ledger, command, requestHash));
        if (!"CHECKING".equals(attempt.getStatus())) {
            return closingView(attempt);
        }
        try {
            ClosingCheck check = confirmSources(tenantId, ledger, checkClosing(tenantId, ledger, command.getPeriodCode()));
            return transaction.execute(status -> finishClose(tenantId, ledger, attempt, check));
        } catch (RuntimeException failure) {
            try {
                transaction.executeWithoutResult(status -> releaseFailedClose(tenantId, ledger, attempt));
            } catch (RuntimeException recoveryFailure) {
                failure.addSuppressed(recoveryFailure);
            }
            throw failure;
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OpeningClosingDtos.PeriodClosingView closingStatus(Long tenantId, String periodCode) {
        FinLedger ledger = requireLedger(tenantId);
        FinPeriod period = requireReportPeriod(ledger, periodCode);
        String batchStatus = switch (period.getStatus()) {
            case "CLOSING" -> "CHECKING";
            case "CLOSED" -> "CLOSED";
            default -> "BLOCKED";
        };
        FinClosingBatch batch = closingMapper.selectOne(new LambdaQueryWrapper<FinClosingBatch>()
                .eq(FinClosingBatch::getTenantId, tenantId)
                .eq(FinClosingBatch::getLedgerId, ledger.getId())
                .eq(FinClosingBatch::getPeriodId, period.getId())
                .eq(FinClosingBatch::getStatus, batchStatus)
                .orderByDesc(FinClosingBatch::getUpdateTime, FinClosingBatch::getId)
                .last("LIMIT 1"));
        OpeningClosingDtos.PeriodClosingView result = new OpeningClosingDtos.PeriodClosingView();
        result.setPeriodCode(period.getPeriodCode());
        result.setPeriodStatus(period.getStatus());
        result.setEarliestClosingDate(period.getEndDate().plusDays(1).toString());
        result.setPeriodEnded(hasPeriodEnded(period));
        if (batch != null) {
            OpeningClosingDtos.ClosingView view = closingView(batch);
            if ("CLOSED".equals(batchStatus) && view.getClosingVoucherId() == null) {
                FinVoucher voucher = voucherMapper.selectOne(closingVoucherQuery(tenantId, ledger.getId(), batch.getBatchKey()));
                if (voucher != null) {
                    view.setClosingVoucherId(voucher.getId());
                }
            }
            result.setBatch(view);
        }
        return result;
    }

    private FinClosingBatch beginClose(Long tenantId, FinLedger ledger,
                                       OpeningClosingDtos.ClosingCmd command, String requestHash) {
        FinPeriod period = lockPeriod(tenantId, ledger.getId(), command.getPeriodCode());
        FinClosingBatch batch = lockClosingBatch(tenantId, ledger.getId(), command.getBatchKey());
        if (batch != null) {
            if (!period.getId().equals(batch.getPeriodId())
                    || batch.getRequestSha256() != null && !requestHash.equals(batch.getRequestSha256())) {
                throw new BusinessException(409, "相同关账批次提交了不同内容");
            }
            if ("CLOSED".equals(batch.getStatus())) {
                if (batch.getClosingVoucherId() == null) {
                    FinVoucher voucher = findClosingVoucher(tenantId, ledger.getId(), batch.getBatchKey());
                    if (voucher != null) {
                        batch.setClosingVoucherId(voucher.getId());
                    }
                }
                return batch;
            }
        }
        var opening = ledgerMapper.lockOpeningGuard(tenantId, ledger.getId(), period.getEndDate());
        if (opening != null && "FROZEN".equals(opening.status())) {
            throw new BusinessException(423, "账簿期初切换尚未启用，当前期间不能开始关账");
        }
        boolean closing = "CLOSING".equals(period.getStatus());
        if (closing && (batch == null || !"CHECKING".equals(batch.getStatus()))) {
            throw new BusinessException(409, "其他批次已在关闭本期间");
        }
        if (!closing && !"OPEN".equals(period.getStatus())) {
            throw new BusinessException(409, "会计期间不是开放状态");
        }
        if (!hasPeriodEnded(period)) {
            String reason = "会计期间尚未结束，最早可在 " + period.getEndDate().plusDays(1) + " 关账";
            if (closing) {
                blockClose(tenantId, ledger, period, batch, reason);
                return batch;
            }
            throw new BusinessException(409, reason);
        }
        if (closing) {
            return batch;
        }

        boolean newBatch = batch == null;
        if (newBatch) {
            batch = new FinClosingBatch();
            batch.setTenantId(tenantId);
            batch.setLedgerId(ledger.getId());
            batch.setPeriodId(period.getId());
            batch.setPeriodCode(period.getPeriodCode());
            batch.setBatchKey(command.getBatchKey());
            batch.setVersion(0);
            batch.setDeleted(0);
            batch.setCreateBy("closing");
            batch.setUpdateBy("closing");
        }
        batch.setRequestSha256(requestHash);
        batch.setStatus("CHECKING");
        batch.setWatermark(voucherMapper.closingWatermark(tenantId, ledger.getId(), period.getId()));
        batch.setCheckResult("已冻结期间，正在核对");
        if (newBatch) {
            requireClosingUpdate(closingMapper.insert(batch));
        } else {
            requireClosingUpdate(closingMapper.updateById(batch));
        }
        changePeriodStatus(period, "CLOSING");
        return batch;
    }

    private static boolean hasPeriodEnded(FinPeriod period) {
        return period.getEndDate().isBefore(LocalDate.now());
    }

    private ClosingCheck checkClosing(Long tenantId, FinLedger ledger, String periodCode) {
        OpeningClosingDtos.TrialBalanceView trial = trialBalance(tenantId, periodCode);
        long pending = pendingStandalonePostingExceptions(tenantId, ledger.getId());
        if (pending > 0) {
            return new ClosingCheck(trial, "存在未完成过账异常: " + pending, null);
        }
        if (!trial.isBalanced()) {
            return new ClosingCheck(trial, "试算不平衡", null);
        }
        BankDtos.CloseBlockerView bank = bankReconciliationService.closeBlockers(tenantId, periodCode);
        if (bank.getUnmatched() > 0 || bank.getDifferences() > 0) {
            return new ClosingCheck(trial, "银行未达或差异未处理: unmatched=" + bank.getUnmatched()
                    + ",differences=" + bank.getDifferences(), null);
        }
        ReconciliationRun run = reconcile(tenantId, ledger, periodCode);
        OpeningClosingDtos.ReconciliationView reconciliation = run.view();
        if (!reconciliation.isBalanced()) {
            return new ClosingCheck(trial, "跨域控制对账差异: " + reconciliation.getItems().stream()
                    .filter(item -> !"OK".equals(item.getStatus()))
                    .map(item -> item.getName() + "=" + item.getStatus() + " (" + item.getDifference() + ")"
                            + (CLOSING_DETAIL_ITEMS.contains(item.getName())
                                ? " " + item.getDetail() : ""))
                    .toList(), null);
        }
        return new ClosingCheck(trial, null, run);
    }

    private ClosingCheck confirmSources(Long tenantId, FinLedger ledger, ClosingCheck check) {
        if (check.blocker() != null) {
            return check;
        }
        WipSnapshot before = check.reconciliation().wipSnapshot();
        LocalDate cutoff = LocalDate.parse(before.asOfDate());
        var pending = pendingInventoryPostings(tenantId, ledger, cutoff);
        WipObservation current = readWip(tenantId, ledger, before.period(), cutoff, pending.wip());
        if (current.blocked() || !Objects.equals(before, current.snapshot())) {
            return new ClosingCheck(check.trial(), "WIP_CONTROL=BLOCKED 关账前在制范围、事实或在途状态变化，"
                    + current.detail(), null);
        }
        var trade = tradeClosingSources.observe(ledger, cutoff);
        if (trade.blocked() || !trade.equals(check.reconciliation().tradeSources())) {
            return new ClosingCheck(check.trial(), "INVENTORY_GL=BLOCKED 关账前购销来源范围或水位变化，"
                    + trade.detail(), null);
        }
        return check;
    }

    private OpeningClosingDtos.ClosingView finishClose(
            Long tenantId, FinLedger ledger, FinClosingBatch attempt, ClosingCheck check) {
        FinPeriod period = lockPeriod(tenantId, ledger.getId(), attempt.getPeriodCode());
        FinClosingBatch batch = lockClosingBatch(tenantId, ledger.getId(), attempt.getBatchKey());
        if (batch != null && "CLOSED".equals(batch.getStatus())) {
            return closingView(batch);
        }
        if (!ownsClose(period, batch, attempt)) {
            throw new BusinessException(409, "关账批次已变更，请重新核对");
        }
        if (!batch.getWatermark().equals(voucherMapper.closingWatermark(tenantId, ledger.getId(), period.getId()))) {
            throw new BusinessException(409, "期间凭证水位已变更，请重新核对");
        }
        String blocker = check.blocker();
        if (blocker == null && pendingStandalonePostingExceptions(tenantId, ledger.getId()) > 0) {
            blocker = "关账核对后发现未完成过账异常";
        }
        if (blocker == null) {
            WipSnapshot wip = check.reconciliation().wipSnapshot();
            var pending = pendingInventoryPostings(tenantId, ledger, period.getEndDate());
            if (pending.inventory() > 0) {
                blocker = "INVENTORY_GL=BLOCKED 关账核对后发现" + pending.inventoryDetail();
            } else if (!Objects.equals(check.reconciliation().tradeSources().openingDate(),
                    ledgerMapper.activeOpeningDate(tenantId, ledger.getId(), period.getEndDate()))) {
                blocker = "INVENTORY_GL=BLOCKED 关账核对后账簿期初范围变化";
            } else if (!period.getEndDate().toString().equals(wip.asOfDate())
                    || ledgerMapper.selectCount(new LambdaQueryWrapper<FinLedger>()
                        .eq(FinLedger::getTenantId, tenantId).eq(FinLedger::getId, ledger.getId())
                        .eq(FinLedger::getLegalEntityCode, wip.legalEntityCode())
                        .eq(FinLedger::getBaseCurrency, wip.baseCurrency()).eq(FinLedger::getStatus, 1)) != 1
                    || pending.wip() > 0) {
                blocker = "WIP_CONTROL=BLOCKED 在制截止、账簿范围或已登记过账状态变化，请重新核对";
            }
        }
        if (blocker != null) {
            blockClose(tenantId, ledger, period, batch, blocker);
            return closingView(batch);
        }

        Long voucherId = postClosingVoucher(tenantId, ledger, period, batch, check.trial());
        batch.setClosingVoucherId(voucherId);
        ReconciliationRun reconciliation = check.reconciliation();
        reconciliation.view().setWatermark(batch.getWatermark());
        batch.setReconciliationSnapshot(serializeClosingSnapshot(reconciliation.view()));
        batch.setWipSnapshot(serializeClosingSnapshot(reconciliation.wipSnapshot()));
        batch.setCheckResult(voucherId == null ? "balanced" : "balanced;closingVoucher=" + voucherId);
        batch.setStatus("CLOSED");
        batch.setClosedTime(LocalDateTime.now());
        requireClosingUpdate(closingMapper.updateById(batch));
        changePeriodStatus(period, "CLOSED");
        return closingView(batch);
    }

    private void releaseFailedClose(Long tenantId, FinLedger ledger, FinClosingBatch attempt) {
        FinPeriod period = lockPeriod(tenantId, ledger.getId(), attempt.getPeriodCode());
        FinClosingBatch batch = lockClosingBatch(tenantId, ledger.getId(), attempt.getBatchKey());
        if (ownsClose(period, batch, attempt)) {
            blockClose(tenantId, ledger, period, batch, "关账核对或结转执行失败，请按原批次重试");
        }
    }

    private void blockClose(Long tenantId, FinLedger ledger, FinPeriod period,
                            FinClosingBatch batch, String reason) {
        if (findClosingVoucher(tenantId, ledger.getId(), batch.getBatchKey()) != null) {
            throw new BusinessException(409, "存在关账凭证，请核对本批次后恢复");
        }
        batch.setStatus("BLOCKED");
        batch.setCheckResult(reason.length() <= 1000 ? reason : reason.substring(0, 997) + "...");
        requireClosingUpdate(closingMapper.updateById(batch));
        changePeriodStatus(period, "OPEN");
        log.warn("关账核对阻断: tenantId={}, ledgerId={}, period={}, reason={}",
                tenantId, ledger.getId(), period.getPeriodCode(), reason);
    }

    private FinPeriod lockPeriod(Long tenantId, Long ledgerId, String periodCode) {
        FinPeriod period = periodMapper.lockByCode(tenantId, ledgerId, periodCode);
        if (period == null) {
            throw new BusinessException(404, "期间不存在");
        }
        return period;
    }

    private FinClosingBatch lockClosingBatch(Long tenantId, Long ledgerId, String batchKey) {
        return closingMapper.selectOne(new LambdaQueryWrapper<FinClosingBatch>()
                .eq(FinClosingBatch::getTenantId, tenantId)
                .eq(FinClosingBatch::getLedgerId, ledgerId)
                .eq(FinClosingBatch::getBatchKey, batchKey)
                .last("FOR UPDATE"));
    }

    private FinVoucher findClosingVoucher(Long tenantId, Long ledgerId, String batchKey) {
        return voucherMapper.selectOne(closingVoucherQuery(tenantId, ledgerId, batchKey).last("FOR UPDATE"));
    }

    private LambdaQueryWrapper<FinVoucher> closingVoucherQuery(Long tenantId, Long ledgerId, String batchKey) {
        return new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, ledgerId)
                .eq(FinVoucher::getSourceDomain, "PERIOD_CLOSE")
                .eq(FinVoucher::getSourceActionId, batchKey)
                .eq(FinVoucher::getPostingType, "PERIOD_CLOSE");
    }

    private long pendingStandalonePostingExceptions(Long tenantId, Long ledgerId) {
        return exceptionMapper.selectCount(new LambdaQueryWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, tenantId)
                .eq(FinPostingException::getLedgerId, ledgerId)
                .isNull(FinPostingException::getInboxEventId)
                .in(FinPostingException::getStatus, List.of("PENDING", "FAILED")));
    }

    private static boolean ownsClose(FinPeriod period, FinClosingBatch batch, FinClosingBatch attempt) {
        return "CLOSING".equals(period.getStatus()) && batch != null && "CHECKING".equals(batch.getStatus())
                && period.getId().equals(batch.getPeriodId()) && attempt.getId().equals(batch.getId())
                && attempt.getVersion().equals(batch.getVersion());
    }

    private void changePeriodStatus(FinPeriod period, String status) {
        period.setStatus(status);
        requireClosingUpdate(periodMapper.updateById(period));
    }

    private static void requireClosingUpdate(int rows) {
        if (rows != 1) {
            throw new BusinessException(409, "关账状态已变更，请重查期间和批次");
        }
    }

    private Long postClosingVoucher(Long tenantId, FinLedger ledger, FinPeriod period,
                                    FinClosingBatch batch, OpeningClosingDtos.TrialBalanceView trial) {
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        BigDecimal profit = ZERO;
        for (OpeningClosingDtos.AccountBalance account : trial.getLines()) {
            if (!"REVENUE".equals(account.getAccountType()) && !"EXPENSE".equals(account.getAccountType())) {
                continue;
            }
            BigDecimal balance = new BigDecimal(account.getBalance());
            if (balance.signum() == 0) {
                continue;
            }

            LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
            line.setAccountCode(account.getAccountCode());
            if (balance.signum() > 0) {
                line.setCredit(balance);
            } else {
                line.setDebit(balance.negate());
            }
            lines.add(line);
            profit = profit.subtract(balance);
        }
        if (lines.isEmpty()) {
            return null;
        }

        lines.sort(Comparator.comparing(LedgerDtos.PostingLine::getAccountCode));
        if (profit.signum() != 0) {
            LedgerDtos.PostingLine profitLine = new LedgerDtos.PostingLine();
            profitLine.setAccountCode("4103");
            if (profit.signum() > 0) {
                profitLine.setCredit(profit);
            } else {
                profitLine.setDebit(profit.negate());
            }
            lines.add(profitLine);
        }

        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("PERIOD_CLOSE");
        posting.setSourceActionId(batch.getBatchKey());
        posting.setPostingType("PERIOD_CLOSE");
        posting.setBusinessDate(period.getEndDate());
        posting.setCurrencyCode(ledger.getBaseCurrency());
        posting.setMemo("期间损益结转 " + period.getPeriodCode());
        posting.setLines(lines);
        return ledgerPostingService.postPeriodClose(tenantId, batch.getId(), posting).getId();
    }

    private record ClosingCheck(OpeningClosingDtos.TrialBalanceView trial, String blocker, ReconciliationRun reconciliation) {
    }

    private record WipSnapshot(Long tenantId, Long ledgerId, String legalEntityCode, String baseCurrency,
                               String period, String asOfDate, String basis, String watermark,
                               String collected, String allocated, String ending, int pendingCost,
                               int sourceGaps, long registeredPosts) {
    }

    private record WipObservation(WipSnapshot snapshot, BigDecimal amount, boolean blocked, String detail) {
    }

    private record ReconciliationRun(OpeningClosingDtos.ReconciliationView view, WipSnapshot wipSnapshot,
                                     TradeClosingSources.Observation tradeSources) {
    }

    private record PendingInventoryPostings(long inventory, long wip, Long inventoryInboxId) {
        String inventoryDetail() {
            return "库存已登记待过账=" + inventory + "，首条收件 ID=" + inventoryInboxId;
        }
    }

    private enum InventoryPostingScope {
        OUTSIDE, INVENTORY, WIP, UNVERIFIED
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OpeningClosingDtos.ReportView report(Long tenantId, String periodCode) {
        FinLedger ledger = requireLedger(tenantId);
        FinPeriod period = requireReportPeriod(ledger, periodCode);
        Map<String, FinAccount> accounts = ledgerAccounts(ledger);
        List<FinVoucherLineMapper.StatementBalance> balances = lineMapper.statementBalances(tenantId, ledger.getId(),
                ledger.getBaseCurrency(), periodCode, period.getStartDate(), period.getEndDate());
        List<OpeningClosingDtos.AccountBalance> balanceSheet = new ArrayList<>();
        List<OpeningClosingDtos.AccountBalance> income = new ArrayList<>();
        BigDecimal assets = ZERO;
        BigDecimal liabilitiesEquity = ZERO;
        BigDecimal unclosedProfit = ZERO;
        BigDecimal revenue = ZERO;
        BigDecimal expense = ZERO;
        for (FinVoucherLineMapper.StatementBalance row : balances) {
            FinAccount account = accounts.get(row.accountCode());
            if (account == null) {
                throw new BusinessException(409, "报表缺少科目分类: " + row.accountCode());
            }
            BigDecimal netDebit = row.debitThrough().subtract(row.creditThrough());
            switch (account.getAccountType()) {
                case "ASSET" -> {
                    if (netDebit.signum() != 0) {
                        balanceSheet.add(statementLine(account, row.debitThrough(), row.creditThrough(), netDebit));
                        assets = assets.add(netDebit);
                    }
                }
                case "LIABILITY", "EQUITY" -> {
                    if (netDebit.signum() != 0) {
                        BigDecimal balance = netDebit.negate();
                        balanceSheet.add(statementLine(account, row.debitThrough(), row.creditThrough(), balance));
                        liabilitiesEquity = liabilitiesEquity.add(balance);
                    }
                }
                case "REVENUE", "EXPENSE" -> {
                    unclosedProfit = unclosedProfit.subtract(netDebit);
                    if (row.debitActivity().signum() == 0 && row.creditActivity().signum() == 0) {
                        continue;
                    }
                    BigDecimal balance = row.debitActivity().subtract(row.creditActivity());
                    if ("REVENUE".equals(account.getAccountType())) {
                        balance = balance.negate();
                        revenue = revenue.add(balance);
                    } else {
                        expense = expense.add(balance);
                    }
                    income.add(statementLine(account, row.debitActivity(), row.creditActivity(), balance));
                }
                default -> throw new BusinessException(409, "报表科目分类无效: " + row.accountCode());
            }
        }
        OpeningClosingDtos.ReportView report = new OpeningClosingDtos.ReportView();
        report.setPeriodCode(periodCode);
        report.setAsOfDate(period.getEndDate().toString());
        report.setPeriodStatus(period.getStatus());
        report.setLedgerCode(ledger.getLedgerCode());
        report.setLegalEntityCode(ledger.getLegalEntityCode());
        report.setCurrencyCode(ledger.getBaseCurrency());
        report.setBalanceSheet(balanceSheet);
        report.setIncomeStatement(income);
        report.setTotalAssets(assets.toPlainString());
        report.setTotalLiabilitiesEquity(liabilitiesEquity.add(unclosedProfit).toPlainString());
        report.setUnclosedProfit(unclosedProfit.toPlainString());
        report.setRevenue(revenue.toPlainString());
        report.setExpense(expense.toPlainString());
        report.setGrossProfit(revenue.subtract(expense).toPlainString());
        return report;
    }

    /** {@inheritDoc} */
    @Override
    public OpeningClosingDtos.ReconciliationView reconciliation(
            Long tenantId, String periodCode) {
        return reconcile(tenantId, requireLedger(tenantId), periodCode).view();
    }

    private ReconciliationRun reconcile(Long tenantId, FinLedger ledger, String periodCode) {
        FinPeriod period = requireReportPeriod(ledger, periodCode);
        LocalDate cutoff = period.getEndDate();
        var pending = pendingInventoryPostings(tenantId, ledger, cutoff);
        FinClosingBalanceMapper.Snapshot snapshot = closingBalanceMapper.throughPeriod(
                tenantId, ledger.getId(), ledger.getBaseCurrency(), periodCode, cutoff);
        OpeningClosingDtos.TrialBalanceView trial = trialBalance(tenantId, periodCode);
        BankDtos.CloseBlockerView bank = bankReconciliationService.closeBlockers(tenantId, periodCode);
        List<OpeningClosingDtos.ReconciliationItem> items = new ArrayList<>();
        String scope = "，截止 " + cutoff + "，本位币 " + ledger.getBaseCurrency();
        items.add(subledgerItem("AR_CONTROL", snapshot.arGl(), snapshot.arSubledger(),
                "应收控制 1122 与开票、核销、贷项" + scope, snapshot.arOpeningReference()));
        items.add(subledgerItem("AP_CONTROL", snapshot.apGl(), snapshot.apSubledger(),
                "应付控制 2202 与账单、付款分配" + scope, snapshot.apOpeningReference()));
        items.add(receiptAccrualItem(snapshot, scope));
        for (var recovery : closingBalanceMapper.supplierRecoveryThrough(
                tenantId, ledger.getId(), ledger.getBaseCurrency(), periodCode, cutoff)) {
            items.add(item("SUPPLIER_CREDIT_RECOVERY", recovery.glAmount(), recovery.subledgerAmount(),
                    "供应商待收科目 " + recovery.accountCode() + "，待处置 " + recovery.pendingCount() + " 笔" + scope));
        }
        OpeningClosingDtos.ReconciliationItem bankItem = new OpeningClosingDtos.ReconciliationItem();
        bankItem.setName("BANK_RECONCILIATION");
        bankItem.setGlAmount(netDebit(trial, "1002").toPlainString());
        bankItem.setSubledgerAmount("0.00");
        bankItem.setDifference("0.00");
        bankItem.setStatus(bank.getUnmatched() == 0 && bank.getDifferences() == 0 ? "OK" : "BLOCKED");
        bankItem.setDetail("unmatched=" + bank.getUnmatched() + ",differences=" + bank.getDifferences());
        items.add(bankItem);
        BigDecimal inventoryValue = ZERO;
        String inventoryCutoff = cutoff.toString();
        String legalEntity = ledger.getLegalEntityCode();
        String inventoryDetail = "warehouse=" + inventoryWarehouseCode
                + ",legalEntity=" + legalEntity
                + ",asOf=" + inventoryCutoff
                + "；ADJUST/TRANSFER 未过账口径按 C-11 basis 披露";
        String inventoryStatus = null;
        try {
            R<InventoryInternalClient.ValuationView> valuation =
                    inventoryInternalClient.valuation(tenantId, tenantId,
                            inventoryWarehouseCode, inventoryCutoff);
            if (valuation == null || valuation.getCode() != 200
                    || valuation.getData() == null) {
                inventoryStatus = "BLOCKED";
                inventoryDetail = inventoryDetail + "；估值服务不可用";
            } else if (!valuation.getData().matches(inventoryWarehouseCode, legalEntity, inventoryCutoff)) {
                inventoryStatus = "BLOCKED";
                inventoryDetail = inventoryDetail + "；仓库、法人、日期或估值完整性无法核对，实际法人="
                        + valuation.getData().getLegalEntityCode()
                        + "，实际日期=" + valuation.getData().getEffectiveAsOfDate();
            } else {
                inventoryValue = new BigDecimal(valuation.getData().getTotalValue());
                inventoryDetail = inventoryDetail + "；basis="
                        + valuation.getData().getBasis();
            }
        } catch (FeignException exception) {
            inventoryStatus = "BLOCKED";
            inventoryDetail = inventoryDetail + "；估值服务调用失败 HTTP "
                    + exception.status();
        } catch (NumberFormatException exception) {
            inventoryStatus = "BLOCKED";
            inventoryDetail = inventoryDetail + "；估值金额格式不合法";
        }
        if (pending.inventory() > 0) {
            inventoryStatus = "BLOCKED";
            inventoryDetail = inventoryDetail + "；" + pending.inventoryDetail();
        }
        var tradeSources = tradeClosingSources.observe(ledger, cutoff);
        inventoryDetail = inventoryDetail + "；" + tradeSources.detail();
        if (tradeSources.blocked()) {
            inventoryStatus = "BLOCKED";
        }
        OpeningClosingDtos.ReconciliationItem inventoryItem =
                item("INVENTORY_GL", snapshot.inventoryGl(), inventoryValue,
                        "库存总账 1405 与仓库估值（" + inventoryDetail + "）");
        if (inventoryStatus != null) {
            inventoryItem.setStatus(inventoryStatus);
        }
        items.add(inventoryItem);
        var stocktakeBalances = closingBalanceMapper.stocktakeThrough(
                tenantId, ledger.getId(), ledger.getBaseCurrency(), periodCode, cutoff);
        if (!stocktakeBalances.isEmpty()) {
            items.add(stocktakeItem(stocktakeBalances, scope));
        }
        WipObservation wip = readWip(tenantId, ledger, periodCode, cutoff, pending.wip());
        OpeningClosingDtos.ReconciliationItem wipItem =
                item("WIP_CONTROL", snapshot.wipGl(), wip.amount(),
                        "在制总账 5001 与 C-20 期末在制（" + wip.detail() + "）");
        if (wip.blocked()) {
            wipItem.setStatus("BLOCKED");
        }
        items.add(wipItem);
        OpeningClosingDtos.ReconciliationView view = new OpeningClosingDtos.ReconciliationView();
        view.setPeriodCode(periodCode);
        view.setWatermark("vouchers=" + trial.getLines().size() + ",debit=" + trial.getTotalDebit());
        view.setBalanced(trial.isBalanced()
                && items.stream().allMatch(item -> "OK".equals(item.getStatus())));
        view.setItems(items);
        return new ReconciliationRun(view, wip.snapshot(), tradeSources);
    }

    private OpeningClosingDtos.ReconciliationItem stocktakeItem(
            List<FinClosingBalanceMapper.StocktakeBalance> balances, String scope) {
        BigDecimal gl = balances.stream().map(FinClosingBalanceMapper.StocktakeBalance::glAmount)
                .reduce(ZERO, BigDecimal::add);
        BigDecimal subledger = balances.stream().map(FinClosingBalanceMapper.StocktakeBalance::subledgerAmount)
                .reduce(ZERO, BigDecimal::add);
        long unresolved = balances.stream().mapToLong(FinClosingBalanceMapper.StocktakeBalance::pendingCount).sum();
        boolean mismatch = balances.stream().anyMatch(row -> row.glAmount().compareTo(row.subledgerAmount()) != 0);
        String accounts = balances.stream().map(row -> row.accountCode() + " 总账=" + row.glAmount().toPlainString()
                + " 子账=" + row.subledgerAmount().toPlainString() + " 待处理=" + row.pendingCount()
                + (row.sourceActionId() == null ? "" : " 来源动作=" + row.sourceActionId()))
                .collect(Collectors.joining("，"));
        var item = item("STOCKTAKE_CONTROL", gl, subledger, "盘点待处理科目" + scope + "；" + accounts);
        if (mismatch || unresolved > 0) {
            item.setStatus("BLOCKED");
        }
        return item;
    }

    private WipObservation readWip(Long tenantId, FinLedger ledger, String periodCode, LocalDate cutoff, long registered) {
        String legalEntity = ledger.getLegalEntityCode();
        String asOfDate = cutoff.toString();
        String scope = "法人=" + legalEntity + "，截止=" + asOfDate + "，本位币=" + ledger.getBaseCurrency();
        try {
            R<ManufacturingInternalClient.WipSummaryView> response =
                    manufacturingInternalClient.wipSummary(tenantId, tenantId, periodCode, legalEntity, asOfDate);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                return unverifiedWip(scope, "在制服务不可用或无有效数据");
            }
            var data = response.getData();
            if (!tenantId.equals(data.getTenantId()) || !"LEGAL_ENTITY".equals(data.getScope())
                    || !legalEntity.equals(data.getLegalEntityCode()) || !periodCode.equals(data.getPeriod())
                    || !asOfDate.equals(data.getAsOfDate()) || !WIP_BASIS.equals(data.getBasis())
                    || data.getWatermark() == null || !data.getWatermark().matches("[0-9a-f]{64}")
                    || data.getSourceGapCount() == null || data.getSourceGapCount() < 0
                    || data.getPendingCostCount() == null || data.getPendingCostCount() < 0) {
                return unverifiedWip(scope, "在制应答的租户、法人、截止或来源范围无法核实");
            }
            BigDecimal collected = wipAmount(data.getTotalCollectedCost());
            BigDecimal allocated = wipAmount(data.getTotalAllocatedCost());
            BigDecimal ending = wipAmount(data.getTotalEndingWip());
            if (collected.subtract(allocated).compareTo(ending) != 0) {
                return unverifiedWip(scope, "期末在制无法从归集与分配复算");
            }
            int pending = data.getPendingCostCount();
            int gaps = data.getSourceGapCount();
            WipSnapshot source = new WipSnapshot(tenantId, ledger.getId(), legalEntity, ledger.getBaseCurrency(),
                    periodCode, asOfDate, data.getBasis(), data.getWatermark(), collected.toPlainString(),
                    allocated.toPlainString(), ending.toPlainString(), pending, gaps, registered);
            String detail = scope + "，待计=" + pending + "，来源缺口=" + gaps + "，已登记待过账=" + registered
                    + "，来源水位=" + source.watermark();
            return new WipObservation(source, ending, pending > 0 || gaps > 0 || registered > 0, detail);
        } catch (FeignException exception) {
            return unverifiedWip(scope, "在制服务调用失败 HTTP " + exception.status());
        } catch (NumberFormatException exception) {
            return unverifiedWip(scope, "在制金额格式无效");
        }
    }

    private WipObservation unverifiedWip(String scope, String reason) {
        return new WipObservation(null, ZERO, true, scope + "，金额未核实，" + reason);
    }

    private BigDecimal wipAmount(String value) {
        if (value == null || !value.matches("-?[0-9]+(\\.[0-9]{1,2})?")) {
            throw new NumberFormatException("在制金额缺少十进制值");
        }
        return new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
    }

    private PendingInventoryPostings pendingInventoryPostings(Long tenantId, FinLedger ledger, LocalDate cutoff) {
        long wip = exceptionMapper.selectCount(new LambdaQueryWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, tenantId).eq(FinPostingException::getLedgerId, ledger.getId())
                .isNull(FinPostingException::getInboxEventId)
                .in(FinPostingException::getStatus, List.of("PENDING", "FAILED"))
                .in(FinPostingException::getPostingType, List.of(
                        "PROD_MATERIAL_ISSUE", "PROD_MATERIAL_RETURN", "FG_RECEIPT", "PROD_SCRAP")));
        var inboxes = inboxMapper.selectList(new LambdaQueryWrapper<FinInboxEvent>()
                .select(FinInboxEvent::getId, FinInboxEvent::getTenantId, FinInboxEvent::getConsumerName,
                        FinInboxEvent::getLedgerId, FinInboxEvent::getEventPayload)
                .eq(FinInboxEvent::getTenantId, tenantId)
                .in(FinInboxEvent::getConsumerName, INVENTORY_CONSUMERS)
                .and(filter -> filter.eq(FinInboxEvent::getLedgerId, ledger.getId())
                        .or().isNull(FinInboxEvent::getLedgerId))
                .in(FinInboxEvent::getStatus, List.of("RECEIVED", "FAILED", "CONFLICT"))
                .orderByAsc(FinInboxEvent::getId));
        long inventory = 0;
        Long firstInventoryInbox = null;
        for (FinInboxEvent inbox : inboxes) {
            InventoryPostingScope scope = inventoryPostingScope(inbox, ledger, cutoff);
            if (scope == InventoryPostingScope.WIP || scope == InventoryPostingScope.UNVERIFIED) {
                wip++;
            }
            if (scope == InventoryPostingScope.INVENTORY || scope == InventoryPostingScope.UNVERIFIED) {
                inventory++;
                if (firstInventoryInbox == null) {
                    firstInventoryInbox = inbox.getId();
                }
            }
        }
        return new PendingInventoryPostings(inventory, wip, firstInventoryInbox);
    }

    private InventoryPostingScope inventoryPostingScope(FinInboxEvent inbox, FinLedger ledger, LocalDate cutoff) {
        try {
            if (inbox.getEventPayload() == null) {
                return InventoryPostingScope.UNVERIFIED;
            }
            String consumer = inbox.getConsumerName().replace("-conflict", "");
            InventoryPostingEvent event = InventoryPostingEvent.restore(
                    inbox.getEventPayload(), consumer, objectMapper);
            if (!inbox.getTenantId().equals(event.tenantId())) {
                return InventoryPostingScope.UNVERIFIED;
            }
            String entity = event.field("legalEntityCode");
            if (inbox.getLedgerId() == null && entity != null && !entity.equals(ledger.getLegalEntityCode())) {
                return InventoryPostingScope.OUTSIDE;
            }
            event.validateEnvelope();
            if (event.hasNoAccountingPosting() || event.businessDate().isAfter(cutoff)) {
                return InventoryPostingScope.OUTSIDE;
            }
            String currency = event.field("currencyCode");
            if (currency != null && !currency.equals(ledger.getBaseCurrency())) {
                return InventoryPostingScope.UNVERIFIED;
            }
            return WIP_MOVEMENTS.contains(event.movementType()) ? InventoryPostingScope.WIP : InventoryPostingScope.INVENTORY;
        } catch (BusinessException | IllegalStateException failure) {
            return InventoryPostingScope.UNVERIFIED;
        }
    }

    private String serializeClosingSnapshot(Object snapshot) {
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法保存关账对账快照", exception);
        }
    }

    private OpeningClosingDtos.ReconciliationView readReconciliationSnapshot(String snapshot) {
        if (snapshot == null) {
            return null;
        }
        try {
            return objectMapper.readValue(snapshot, OpeningClosingDtos.ReconciliationView.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法读取关账对账快照", exception);
        }
    }

    private OpeningClosingDtos.ReconciliationItem subledgerItem(
            String name, BigDecimal gl, BigDecimal subledger, String detail, String openingReference) {
        if (openingReference == null) {
            return item(name, gl, subledger, detail);
        }
        OpeningClosingDtos.ReconciliationItem result = item(name, gl, subledger,
                detail + "。期初批次或凭证 " + openingReference + " 缺少可追溯的未清明细");
        result.setStatus("BLOCKED");
        return result;
    }

    private OpeningClosingDtos.ReconciliationItem receiptAccrualItem(
            FinClosingBalanceMapper.Snapshot snapshot, String scope) {
        String detail = "收货暂估 2202.01 与合格收货、账单未税分摊及退货未开票部分" + scope;
        var item = item("RECEIPT_ACCRUAL", snapshot.receiptAccrualGl(), snapshot.receiptAccrualSubledger(), detail);
        if (snapshot.receiptAccrualMissingSource() != null) {
            item.setStatus("BLOCKED");
            item.setDetail(detail + "。凭证 " + snapshot.receiptAccrualMissingSource() + " 缺少可追溯的暂估明细");
        } else if (snapshot.receiptAccrualDifferentSource() != null) {
            item.setStatus("DIFFERENCE");
            item.setDetail(detail + "。凭证 " + snapshot.receiptAccrualDifferentSource() + " 与暂估明细金额不符");
        } else if (snapshot.receiptAccrualSubledger().signum() < 0) {
            item.setStatus("DIFFERENCE");
            item.setDetail(detail + "。暂估子账为借方余额，请核对期初、匹配及退货明细");
        }
        return item;
    }

    private OpeningClosingDtos.ReconciliationItem item(
            String name, BigDecimal gl, BigDecimal subledger, String detail) {
        BigDecimal difference = gl.subtract(subledger).setScale(2, RoundingMode.HALF_UP);
        OpeningClosingDtos.ReconciliationItem item = new OpeningClosingDtos.ReconciliationItem();
        item.setName(name);
        item.setGlAmount(gl.toPlainString());
        item.setSubledgerAmount(subledger.toPlainString());
        item.setDifference(difference.toPlainString());
        item.setStatus(difference.signum() == 0 ? "OK" : "DIFFERENCE");
        item.setDetail(detail);
        return item;
    }

    private BigDecimal netDebit(OpeningClosingDtos.TrialBalanceView trial, String accountCode) {
        for (OpeningClosingDtos.AccountBalance line : trial.getLines()) {
            if (accountCode.equals(line.getAccountCode())) {
                return new BigDecimal(line.getDebit()).subtract(new BigDecimal(line.getCredit()));
            }
        }
        return ZERO;
    }

    /** {@inheritDoc} */
    @Override
    public OpeningClosingDtos.DrillView drill(
            Long tenantId, String periodCode, String accountCode) {
        FinLedger ledger = requireLedger(tenantId);
        List<FinVoucher> vouchers = voucherMapper.selectList(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getPeriodCode, periodCode)
                .in(FinVoucher::getStatus, "POSTED", "REVERSED")
                .orderByAsc(FinVoucher::getId));
        Map<Long, FinVoucher> byId = new LinkedHashMap<>();
        for (FinVoucher voucher : vouchers) {
            byId.put(voucher.getId(), voucher);
        }
        List<OpeningClosingDtos.DrillLine> lines = new ArrayList<>();
        if (!byId.isEmpty()) {
            for (FinVoucherLine line : lineMapper.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                    .eq(FinVoucherLine::getTenantId, tenantId)
                    .in(FinVoucherLine::getVoucherId, byId.keySet())
                    .eq(FinVoucherLine::getAccountCode, accountCode)
                    .orderByAsc(FinVoucherLine::getVoucherId)
                    .orderByAsc(FinVoucherLine::getLineNo))) {
                FinVoucher voucher = byId.get(line.getVoucherId());
                OpeningClosingDtos.DrillLine view = new OpeningClosingDtos.DrillLine();
                view.setVoucherId(voucher.getId());
                view.setVoucherNo(voucher.getVoucherNo());
                view.setVoucherDate(voucher.getVoucherDate().toString());
                view.setPostingType(voucher.getPostingType());
                view.setSourceDomain(voucher.getSourceDomain());
                view.setSourceActionId(voucher.getSourceActionId());
                view.setSourceDocumentId(line.getSourceDocumentId());
                view.setSourceLineId(line.getSourceLineId());
                view.setDebit(line.getDebitAmount().toPlainString());
                view.setCredit(line.getCreditAmount().toPlainString());
                lines.add(view);
            }
        }
        OpeningClosingDtos.DrillView result = new OpeningClosingDtos.DrillView();
        result.setPeriodCode(periodCode);
        result.setAccountCode(accountCode);
        result.setLines(lines);
        return result;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<OpeningClosingDtos.DrillLine> statementEntries(Long tenantId, String periodCode, String accountCode,
                                                                    OpeningClosingDtos.Statement statement, int page, int size) {
        FinLedger ledger = requireLedger(tenantId);
        FinPeriod period = requireReportPeriod(ledger, periodCode);
        FinAccount account = accountMapper.selectOne(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, tenantId)
                .eq(FinAccount::getLedgerId, ledger.getId())
                .eq(FinAccount::getAccountCode, accountCode));
        if (account == null) {
            throw new BusinessException(404, "账簿科目不存在");
        }
        boolean incomeOnly = statement == OpeningClosingDtos.Statement.INCOME_STATEMENT;
        if (incomeOnly != Set.of("REVENUE", "EXPENSE").contains(account.getAccountType())) {
            throw new BusinessException(400, "科目与报表口径不匹配");
        }
        Page<OpeningClosingDtos.DrillLine> result = lineMapper.statementEntries(new Page<>(page, size), tenantId,
                ledger.getId(), ledger.getBaseCurrency(), periodCode, period.getStartDate(), period.getEndDate(),
                accountCode, incomeOnly);
        return new PageResult<>(result.getRecords(), result.getTotal(), result.getSize(), result.getCurrent());
    }

    private OpeningClosingDtos.AccountBalance statementLine(FinAccount account, BigDecimal debit, BigDecimal credit,
                                                              BigDecimal balance) {
        OpeningClosingDtos.AccountBalance view = new OpeningClosingDtos.AccountBalance();
        view.setAccountCode(account.getAccountCode());
        view.setAccountName(account.getAccountName());
        view.setAccountType(account.getAccountType());
        view.setDebit(debit.toPlainString());
        view.setCredit(credit.toPlainString());
        view.setBalance(balance.toPlainString());
        return view;
    }

    private Map<String, FinAccount> ledgerAccounts(FinLedger ledger) {
        Map<String, FinAccount> accounts = new LinkedHashMap<>();
        for (FinAccount account : accountMapper.selectList(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, ledger.getTenantId())
                .eq(FinAccount::getLedgerId, ledger.getId()))) {
            accounts.put(account.getAccountCode(), account);
        }
        return accounts;
    }

    private FinPeriod requireReportPeriod(FinLedger ledger, String periodCode) {
        FinPeriod period = periodMapper.selectOne(new LambdaQueryWrapper<FinPeriod>()
                .eq(FinPeriod::getTenantId, ledger.getTenantId())
                .eq(FinPeriod::getLedgerId, ledger.getId())
                .eq(FinPeriod::getPeriodCode, periodCode));
        if (period == null) {
            throw new BusinessException(404, "账簿会计期间不存在");
        }
        return period;
    }

    private FinLedger requireLedger(Long tenantId) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        return ledger;
    }

    private String sha(Object value) {
        try {
            byte[] bytes = objectMapper.writeValueAsString(value).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception exception) {
            throw new IllegalStateException("期初批次摘要失败", exception);
        }
    }

    private OpeningClosingDtos.OpeningBatchView openingView(FinOpeningBatch batch) {
        OpeningClosingDtos.OpeningBatchView view = new OpeningClosingDtos.OpeningBatchView();
        view.setId(batch.getId());
        view.setBatchKey(batch.getBatchKey());
        view.setStatus(batch.getStatus());
        view.setTotalDebit(batch.getTotalDebit().toPlainString());
        view.setTotalCredit(batch.getTotalCredit().toPlainString());
        view.setVoucherId(batch.getVoucherId());
        return view;
    }

    private OpeningClosingDtos.ClosingView closingView(FinClosingBatch batch) {
        OpeningClosingDtos.ClosingView view = new OpeningClosingDtos.ClosingView();
        view.setId(batch.getId());
        view.setBatchKey(batch.getBatchKey());
        view.setPeriodCode(batch.getPeriodCode());
        view.setStatus(batch.getStatus());
        view.setCheckResult(batch.getCheckResult());
        view.setWatermark(batch.getWatermark());
        view.setWipSnapshot(batch.getWipSnapshot());
        view.setReconciliationSnapshot(readReconciliationSnapshot(batch.getReconciliationSnapshot()));
        view.setClosedTime(batch.getClosedTime() == null ? null
                : batch.getClosedTime().format(DATE_TIME));
        view.setClosingVoucherId(batch.getClosingVoucherId());
        return view;
    }
}
