package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.dto.BankDtos;
import com.omni.finance.entity.FinBankBatch;
import com.omni.finance.entity.FinBankLine;
import com.omni.finance.entity.FinBankOutflow;
import com.omni.finance.entity.FinBankStatementAccount;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPayment;
import com.omni.finance.entity.FinPeriod;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.entity.FinSupplierCreditSettlement;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinBankBatchMapper;
import com.omni.finance.mapper.FinBankLineMapper;
import com.omni.finance.mapper.FinBankOutflowMapper;
import com.omni.finance.mapper.FinBankStatementAccountMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPaymentMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinReceiptMapper;
import com.omni.finance.mapper.FinSupplierCreditSettlementMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.BankReconciliationService;
import com.omni.finance.service.LedgerPostingService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 银行回单导入与匹配实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BankReconciliationServiceImpl implements BankReconciliationService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final FinBankBatchMapper batchMapper;
    private final FinBankLineMapper lineMapper;
    private final FinBankStatementAccountMapper accountMapper;
    private final FinBankOutflowMapper outflowMapper;
    private final FinLedgerMapper ledgerMapper;
    private final FinReceiptMapper receiptMapper;
    private final FinPaymentMapper paymentMapper;
    private final FinPeriodMapper periodMapper;
    private final FinVoucherMapper voucherMapper;
    private final FinSupplierCreditSettlementMapper settlements;
    private final PaymentBankAccount paymentBankAccount;
    private final MasterFinancialAccessClient master;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    /** {@inheritDoc} */
    @Override
    public BankDtos.AccountView account(Long tenantId) {
        FinLedger ledger = authorizedLedger(tenantId, false);
        return accountView(ledger, binding(ledger));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BankDtos.AccountView bindAccount(Long tenantId, BankDtos.AccountCmd command) {
        FinLedger ledger = authorizedLedger(tenantId, true);
        paymentBankAccount.require(tenantId, ledger.getId(), command.accountCode());
        FinBankStatementAccount configured = binding(ledger);
        if (configured != null) {
            if (!configured.getAccountCode().equals(command.accountCode())
                    || !configured.getAccountReference().equals(command.accountReference())
                    || !configured.getApprovalReference().equals(command.approvalReference())) {
                throw new BusinessException(409, "已有批准账户绑定，请按正式账户变更流程处理");
            }
            return accountView(ledger, configured);
        }
        FinBankStatementAccount account = new FinBankStatementAccount();
        account.setTenantId(tenantId);
        account.setLedgerId(ledger.getId());
        account.setAccountCode(command.accountCode());
        account.setAccountReference(command.accountReference());
        account.setApprovalReference(command.approvalReference());
        account.setCreateBy(actor());
        accountMapper.insert(account);
        return accountView(ledger, account);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BankDtos.BatchView importCsv(Long tenantId, BankDtos.ImportCmd command) {
        try {
            return importStatement(authorizedLedger(tenantId, true), command);
        } catch (DuplicateKeyException exception) {
            metric("import", "rejected");
            throw new BusinessException(409, "文件中存在冲突的流水键");
        } catch (BusinessException exception) {
            metric("import", "rejected");
            throw exception;
        }
    }

    private BankDtos.BatchView importStatement(FinLedger ledger, BankDtos.ImportCmd command) {
        paymentBankAccount.require(ledger.getTenantId(), ledger.getId(), command.getAccountCode());
        if (!ledger.getLegalEntityCode().equals(command.getLegalEntityCode())) {
            throw new BusinessException(409, "文件法人与当前账簿不一致");
        }
        FinBankBatch original = batchMapper.selectOne(batchScope(ledger).eq(FinBankBatch::getBatchKey, command.getBatchKey()));
        FinBankStatementAccount account = binding(ledger);
        if (account != null && !account.getAccountCode().equals(command.getAccountCode())) {
            throw new BusinessException(409, "文件账户与已批准账户不一致");
        }
        boolean legacyReplay = original != null && original.getStatementAccountId() == null;
        if (legacyReplay) {
            account = null;
        }
        BankStatementCsv.Statement content = BankStatementCsv.read(command, ledger.getBaseCurrency(),
                account == null ? null : account.getAccountReference());
        if (original != null) {
            requireSameBatch(ledger, original, command, content);
            return imported(ledger.getTenantId(), original, "duplicate");
        }
        FinBankBatch byDigest = batchMapper.selectOne(batchScope(ledger)
                .eq(FinBankBatch::getPayloadSha256, content.payloadSha256()));
        if (byDigest != null) {
            return imported(ledger.getTenantId(), byDigest, "duplicate");
        }

        List<BankStatementCsv.Row> newRows = new ArrayList<>();
        int duplicateRows = 0;
        String conflict = null;
        for (BankStatementCsv.Row row : content.rows()) {
            FinBankLine prior = lineMapper.selectOne(lineScope(ledger)
                    .eq(FinBankLine::getAccountCode, command.getAccountCode())
                    .eq(FinBankLine::getExternalKey, row.externalKey()));
            if (prior == null) {
                newRows.add(row);
            } else if (sameLine(prior, row, ledger.getLegalEntityCode())) {
                duplicateRows++;
            } else if (conflict == null) {
                conflict = "第 " + row.number() + " 行与已记录流水 " + prior.getId() + " 的内容不一致";
            }
        }
        if (conflict != null) {
            lockPeriods(ledger, content.rows());
            FinBankBatch difference = saveBatch(ledger, command, content, account, 0, duplicateRows, conflict);
            return imported(ledger.getTenantId(), difference, "difference");
        }
        lockPeriods(ledger, newRows);
        FinBankBatch batch = saveBatch(ledger, command, content, account, newRows.size(), duplicateRows, null);
        for (BankStatementCsv.Row row : newRows) {
            insertLine(ledger, batch, row);
        }
        return imported(ledger.getTenantId(), batch, "imported");
    }

    private void requireSameBatch(FinLedger ledger, FinBankBatch original, BankDtos.ImportCmd command,
                                  BankStatementCsv.Statement content) {
        if (!original.getAccountCode().equals(command.getAccountCode())) {
            throw new BusinessException(409, "原批次属于其他银行科目");
        }
        if (original.getPayloadSha256() != null) {
            if (!original.getPayloadSha256().equals(content.payloadSha256())) {
                throw new BusinessException(409, "原银行批次的内容已不同");
            }
            return;
        }
        List<FinBankLine> lines = batchLines(ledger.getTenantId(), original.getId());
        if (lines.size() != content.rows().size() || lines.stream().anyMatch(line ->
                content.rows().stream().noneMatch(row -> sameLine(line, row, ledger.getLegalEntityCode())))) {
            throw new BusinessException(409, "历史批次需按原流水复核");
        }
    }

    private boolean sameLine(FinBankLine prior, BankStatementCsv.Row row, String legalEntity) {
        return prior.getExternalKey().equals(row.externalKey())
                && prior.getDirection().equals(row.direction()) && prior.getAmount().compareTo(row.amount()) == 0
                && prior.getCurrencyCode().equals(row.currencyCode()) && prior.getTxnDate().equals(row.txnDate())
                && Objects.toString(prior.getCounterparty(), "").equals(row.counterparty())
                && prior.getLegalEntityCode().equals(legalEntity);
    }

    private FinBankBatch saveBatch(FinLedger ledger, BankDtos.ImportCmd command, BankStatementCsv.Statement content,
                                   FinBankStatementAccount account, int rows, int duplicates, String conflict) {
        FinBankBatch batch = new FinBankBatch();
        batch.setTenantId(ledger.getTenantId());
        batch.setLedgerId(ledger.getId());
        batch.setLegalEntityCode(ledger.getLegalEntityCode());
        batch.setBatchKey(command.getBatchKey());
        batch.setAccountCode(command.getAccountCode());
        batch.setFileName(command.getFileName());
        batch.setStatementAccountId(account == null ? null : account.getId());
        batch.setPayloadSha256(content.payloadSha256());
        batch.setFileSha256(content.fileSha256());
        batch.setOpeningBalance(content.opening());
        batch.setClosingBalance(content.closing());
        batch.setFromDate(content.rows().stream().map(BankStatementCsv.Row::txnDate).min(LocalDate::compareTo).orElseThrow());
        batch.setThroughDate(content.rows().stream().map(BankStatementCsv.Row::txnDate).max(LocalDate::compareTo).orElseThrow());
        batch.setStatus(conflict == null ? "IMPORTED" : "DIFFERENCE");
        batch.setDifferenceReason(conflict);
        batch.setRowCount(rows);
        batch.setDuplicateCount(duplicates);
        batch.setVersion(0);
        batch.setDeleted(0);
        batch.setCreateBy(actor());
        batch.setUpdateBy(actor());
        batchMapper.insert(batch);
        return batch;
    }

    private void insertLine(FinLedger ledger, FinBankBatch batch, BankStatementCsv.Row row) {
        FinBankLine line = new FinBankLine();
        line.setTenantId(ledger.getTenantId());
        line.setLedgerId(ledger.getId());
        line.setBatchId(batch.getId());
        line.setLineNo(row.number());
        line.setExternalKey(row.externalKey());
        line.setDirection(row.direction());
        line.setAmount(row.amount());
        line.setCurrencyCode(row.currencyCode());
        line.setTxnDate(row.txnDate());
        line.setCounterparty(row.counterparty());
        line.setAccountCode(batch.getAccountCode());
        line.setLegalEntityCode(ledger.getLegalEntityCode());
        line.setStatus("UNMATCHED");
        line.setVersion(0);
        line.setDeleted(0);
        line.setCreateBy(actor());
        line.setUpdateBy(actor());
        lineMapper.insert(line);
    }

    /** {@inheritDoc} */
    @Override
    public List<BankDtos.CashCandidate> candidates(Long tenantId, Long lineId) {
        FinLedger ledger = authorizedLedger(tenantId, false);
        FinBankLine line = requireLine(ledger, lineId, false);
        if (!"UNMATCHED".equals(line.getStatus())) {
            return List.of();
        }
        return cashActions(ledger, line, null).stream()
                .filter(action -> !sourceAlreadyMatched(ledger, action.matchType(), action.matchedId()))
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BankDtos.BatchView discardDifference(Long tenantId, Long batchId, BankDtos.ResolveCmd command) {
        FinLedger ledger = authorizedLedger(tenantId, true);
        FinBankBatch batch = batchMapper.selectOne(batchScope(ledger).eq(FinBankBatch::getId, batchId));
        if (batch == null) {
            throw new BusinessException(404, "银行导入批次不存在");
        }
        String reference = command.approvalReference().strip();
        if ("DISMISSED".equals(batch.getStatus()) && reference.equals(batch.getResolutionReference())) {
            return batchView(tenantId, batch);
        }
        if (!"DIFFERENCE".equals(batch.getStatus())) {
            throw new BusinessException(409, "该批次不能处置");
        }
        batch.setStatus("DISMISSED");
        batch.setResolutionReference(reference);
        batch.setUpdateBy(actor());
        if (batchMapper.updateById(batch) != 1) {
            throw new BusinessException(409, "批次已更新，请核对后重试");
        }
        afterCommit("discard", "committed", batch.getId());
        return batchView(tenantId, batch);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BankDtos.LineView match(Long tenantId, Long lineId, BankDtos.MatchCmd command) {
        FinLedger ledger = authorizedLedger(tenantId, true);
        FinBankLine line = requireLine(ledger, lineId, true);
        if ("MATCHED".equals(line.getStatus())) {
            if (command.getActionId().equals(line.getMatchActionId()) && command.getMatchType().equals(line.getMatchedType())
                    && command.getMatchedId().equals(line.getMatchedId())) {
                return lineView(line);
            }
            throw new BusinessException(409, "该回单已匹配，请先核对原动作");
        }
        if (!"UNMATCHED".equals(line.getStatus()) || !ledger.getLegalEntityCode().equals(line.getLegalEntityCode())) {
            throw new BusinessException(409, "差异行不能匹配");
        }
        requireOpenPeriod(ledger, YearMonth.from(line.getTxnDate()));
        if (cashActions(ledger, line, command.getMatchedId()).stream().noneMatch(candidate ->
                candidate.matchType().equals(command.getMatchType()))) {
            throw new BusinessException(409, "原现金动作与回单的账户、方向、金额或引用不符");
        }
        if (sourceAlreadyMatched(ledger, command.getMatchType(), command.getMatchedId())) {
            throw new BusinessException(409, "该现金动作已被其他回单行匹配");
        }
        updateMatch(line, "MATCHED", command.getMatchType(), command.getMatchedId(), command.getActionId());
        afterCommit("match", "committed", lineId);
        return lineView(line);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public FinBankLine lockSupplierRefundLine(FinLedger ledger, Long lineId) {
        FinBankLine line = requireLine(ledger, lineId, true);
        FinBankStatementAccount account = binding(ledger);
        FinBankBatch batch = batchMapper.selectOne(batchScope(ledger).eq(FinBankBatch::getId, line.getBatchId()));
        if (!"UNMATCHED".equals(line.getStatus()) || !"IN".equals(line.getDirection())
                || !ledger.getLegalEntityCode().equals(line.getLegalEntityCode())
                || !ledger.getBaseCurrency().equals(line.getCurrencyCode())
                || account == null || !account.getAccountCode().equals(line.getAccountCode())
                || batch == null || !"IMPORTED".equals(batch.getStatus())
                || !account.getId().equals(batch.getStatementAccountId())) {
            throw new BusinessException(409, "请选择同账簿获批账户的未匹配入账回单");
        }
        paymentBankAccount.require(ledger.getTenantId(), ledger.getId(), line.getAccountCode());
        if (!cashActions(ledger, line, null).isEmpty()) {
            throw new BusinessException(409, "该回单已有入账凭证，请使用原现金动作对账");
        }
        return line;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void matchSupplierRefund(FinBankLine line, Long settlementId, String actionId) {
        updateMatch(line, "MATCHED", LedgerPostingService.SUPPLIER_REFUND, settlementId, actionId);
        afterCommit("match", "committed", line.getId());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BankDtos.LineView unmatch(Long tenantId, Long lineId) {
        FinLedger ledger = authorizedLedger(tenantId, true);
        FinBankLine line = requireLine(ledger, lineId, true);
        if (!"MATCHED".equals(line.getStatus())) {
            return lineView(line);
        }
        requireOpenPeriod(ledger, YearMonth.from(line.getTxnDate()));
        updateMatch(line, "UNMATCHED", null, null, null);
        afterCommit("unmatch", "committed", lineId);
        return lineView(line);
    }

    private void updateMatch(FinBankLine line, String status, String type, Long sourceId, String actionId) {
        int changed = lineMapper.update(null, new LambdaUpdateWrapper<FinBankLine>()
                .eq(FinBankLine::getTenantId, line.getTenantId())
                .eq(FinBankLine::getLedgerId, line.getLedgerId())
                .eq(FinBankLine::getId, line.getId())
                .set(FinBankLine::getStatus, status)
                .set(FinBankLine::getMatchedType, type)
                .set(FinBankLine::getMatchedId, sourceId)
                .set(FinBankLine::getMatchActionId, actionId)
                .set(FinBankLine::getUpdateBy, actor())
                .setSql("version = version + 1"));
        if (changed != 1) {
            throw new BusinessException(409, "回单已更新，请核对后重试");
        }
        line.setStatus(status);
        line.setMatchedType(type);
        line.setMatchedId(sourceId);
        line.setMatchActionId(actionId);
    }

    private List<BankDtos.CashCandidate> cashActions(FinLedger ledger, FinBankLine line, Long id) {
        FinBankBatch batch = batchMapper.selectOne(batchScope(ledger).eq(FinBankBatch::getId, line.getBatchId()));
        if (batch == null) {
            throw new BusinessException(409, "原银行批次不存在");
        }
        boolean requireReference = batch.getStatementAccountId() != null;
        if ("IN".equals(line.getDirection())) {
            var refund = settlements.selectOne(new LambdaQueryWrapper<FinSupplierCreditSettlement>()
                    .eq(FinSupplierCreditSettlement::getTenantId, ledger.getTenantId())
                    .eq(FinSupplierCreditSettlement::getLedgerId, ledger.getId())
                    .eq(FinSupplierCreditSettlement::getBankLineId, line.getId()));
            if (refund != null) {
                FinVoucher voucher = postedVoucher(ledger, refund.getVoucherId());
                if ((id != null && !id.equals(refund.getId())) || voucher == null) {
                    return List.of();
                }
                return List.of(new BankDtos.CashCandidate(LedgerPostingService.SUPPLIER_REFUND, refund.getId(),
                        line.getExternalKey(), refund.getBusinessDate().toString(), voucher.getId()));
            }
            return receiptMapper.selectList(new LambdaQueryWrapper<FinReceipt>()
                            .eq(FinReceipt::getTenantId, ledger.getTenantId())
                            .eq(FinReceipt::getLedgerId, ledger.getId())
                            .eq(FinReceipt::getLegalEntityCode, line.getLegalEntityCode())
                            .eq(FinReceipt::getBankAccountCode, line.getAccountCode())
                            .eq(FinReceipt::getCurrencyCode, line.getCurrencyCode())
                            .eq(FinReceipt::getAmount, line.getAmount())
                            .eq(FinReceipt::getStatus, "CONFIRMED")
                            .eq(id != null, FinReceipt::getId, id)
                            .eq(requireReference, FinReceipt::getReferenceNo, line.getExternalKey())
                            .isNotNull(FinReceipt::getVoucherId))
                    .stream().map(receipt -> receiptCandidate(ledger, receipt)).filter(Objects::nonNull).toList();
        }
        return paymentMapper.selectList(new LambdaQueryWrapper<FinPayment>()
                        .eq(FinPayment::getTenantId, ledger.getTenantId())
                        .eq(FinPayment::getLedgerId, ledger.getId())
                        .eq(FinPayment::getLegalEntityCode, line.getLegalEntityCode())
                        .eq(FinPayment::getBankAccountCode, line.getAccountCode())
                        .eq(FinPayment::getCurrencyCode, line.getCurrencyCode())
                        .eq(FinPayment::getAmount, line.getAmount())
                        .eq(FinPayment::getStatus, "CONFIRMED")
                        .eq(id != null, FinPayment::getId, id)
                        .eq(requireReference, FinPayment::getReferenceNo, line.getExternalKey())
                        .isNotNull(FinPayment::getBankOutflowId))
                .stream().map(payment -> paymentCandidate(ledger, payment)).filter(Objects::nonNull).toList();
    }

    private BankDtos.CashCandidate receiptCandidate(FinLedger ledger, FinReceipt receipt) {
        FinVoucher voucher = postedVoucher(ledger, receipt.getVoucherId());
        return voucher == null ? null : new BankDtos.CashCandidate("CUSTOMER_RECEIPT", receipt.getId(),
                receipt.getReferenceNo(), voucher.getBusinessDate().toString(), voucher.getId());
    }

    private BankDtos.CashCandidate paymentCandidate(FinLedger ledger, FinPayment payment) {
        FinBankOutflow outflow = outflowMapper.selectOne(new LambdaQueryWrapper<FinBankOutflow>()
                .eq(FinBankOutflow::getTenantId, ledger.getTenantId())
                .eq(FinBankOutflow::getLedgerId, ledger.getId())
                .eq(FinBankOutflow::getId, payment.getBankOutflowId())
                .eq(FinBankOutflow::getPaymentId, payment.getId())
                .eq(FinBankOutflow::getPaymentSource, FinBankOutflow.SUPPLIER_PAYMENT)
                .eq(FinBankOutflow::getVoucherId, payment.getVoucherId())
                .eq(FinBankOutflow::getReferenceNo, payment.getReferenceNo())
                .eq(FinBankOutflow::getStatus, "POSTED")
                .eq(FinBankOutflow::getAmount, payment.getAmount())
                .eq(FinBankOutflow::getCurrencyCode, payment.getCurrencyCode()));
        if (outflow == null || postedVoucher(ledger, outflow.getVoucherId()) == null) {
            return null;
        }
        return new BankDtos.CashCandidate("SUPPLIER_PAYMENT", payment.getId(), outflow.getReferenceNo(),
                outflow.getOutflowDate().toString(), outflow.getVoucherId());
    }

    private FinVoucher postedVoucher(FinLedger ledger, Long id) {
        return voucherMapper.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, ledger.getTenantId())
                .eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getId, id)
                .eq(FinVoucher::getStatus, "POSTED"));
    }

    private boolean sourceAlreadyMatched(FinLedger ledger, String type, Long id) {
        return lineMapper.exists(lineScope(ledger)
                .eq(FinBankLine::getStatus, "MATCHED").eq(FinBankLine::getMatchedType, type).eq(FinBankLine::getMatchedId, id));
    }

    /** {@inheritDoc} */
    @Override
    public List<BankDtos.BatchView> batches(Long tenantId) {
        FinLedger ledger = authorizedLedger(tenantId, false);
        return batchMapper.selectList(batchScope(ledger).orderByDesc(FinBankBatch::getId))
                .stream().map(batch -> batchView(tenantId, batch)).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<BankDtos.LineView> lines(Long tenantId, String status) {
        LambdaQueryWrapper<FinBankLine> wrapper = lineScope(authorizedLedger(tenantId, false));
        if (status != null && !status.isBlank()) {
            wrapper.eq(FinBankLine::getStatus, status);
        }
        wrapper.orderByAsc(FinBankLine::getId);
        return lineMapper.selectList(wrapper).stream().map(this::lineView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public BankDtos.CloseBlockerView closeBlockers(Long tenantId, String periodCode) {
        FinLedger ledger = requireLedger(tenantId, false);
        LambdaQueryWrapper<FinBankLine> unmatchedQuery = lineScope(ledger).eq(FinBankLine::getStatus, "UNMATCHED");
        LambdaQueryWrapper<FinBankLine> differenceQuery = lineScope(ledger).eq(FinBankLine::getStatus, "DIFFERENCE");
        LambdaQueryWrapper<FinBankBatch> unresolvedImport = batchScope(ledger).eq(FinBankBatch::getStatus, "DIFFERENCE");
        if (periodCode != null && !periodCode.isBlank()) {
            YearMonth month = YearMonth.parse(periodCode);
            unmatchedQuery.le(FinBankLine::getTxnDate, month.atEndOfMonth());
            differenceQuery.le(FinBankLine::getTxnDate, month.atEndOfMonth());
            unresolvedImport.le(FinBankBatch::getFromDate, month.atEndOfMonth());
        }
        BankDtos.CloseBlockerView view = new BankDtos.CloseBlockerView();
        view.setUnmatched(lineMapper.selectCount(unmatchedQuery));
        view.setDifferences(lineMapper.selectCount(differenceQuery) + batchMapper.selectCount(unresolvedImport));
        return view;
    }

    private FinBankLine requireLine(FinLedger ledger, Long lineId, boolean lock) {
        FinBankLine line = lock ? lineMapper.selectForUpdate(ledger.getTenantId(), ledger.getId(), lineId)
                : lineMapper.selectOne(lineScope(ledger).eq(FinBankLine::getId, lineId));
        if (line == null) {
            throw new BusinessException(404, "银行回单行不存在");
        }
        return line;
    }

    private FinLedger authorizedLedger(Long tenantId, boolean lock) {
        var identity = ServiceIdentityContext.require();
        FinLedger ledger = requireLedger(tenantId, lock);
        master.requireScope(tenantId, identity.userId(), ledger.getLegalEntityCode());
        return ledger;
    }

    private FinLedger requireLedger(Long tenantId, boolean lock) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1)
                .last(lock, "FOR UPDATE"));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        return ledger;
    }

    private void requireOpenPeriod(FinLedger ledger, YearMonth month) {
        FinPeriod period = periodMapper.lockByCode(ledger.getTenantId(), ledger.getId(), month.toString());
        if (period == null || !"OPEN".equals(period.getStatus())) {
            throw new BusinessException(409, "银行回单所属会计期间未开放或已锁定");
        }
    }

    private void lockPeriods(FinLedger ledger, List<BankStatementCsv.Row> rows) {
        rows.stream().map(BankStatementCsv.Row::txnDate).map(YearMonth::from).distinct().sorted()
                .forEach(month -> requireOpenPeriod(ledger, month));
    }

    private FinBankStatementAccount binding(FinLedger ledger) {
        return accountMapper.selectOne(new LambdaQueryWrapper<FinBankStatementAccount>()
                .eq(FinBankStatementAccount::getTenantId, ledger.getTenantId())
                .eq(FinBankStatementAccount::getLedgerId, ledger.getId()));
    }

    private BankDtos.AccountView accountView(FinLedger ledger, FinBankStatementAccount account) {
        return new BankDtos.AccountView(ledger.getLegalEntityCode(), account == null ? null : account.getAccountCode(),
                ledger.getBaseCurrency(), account == null ? null : account.getAccountReference(),
                account == null ? null : account.getApprovalReference());
    }

    private LambdaQueryWrapper<FinBankBatch> batchScope(FinLedger ledger) {
        return new LambdaQueryWrapper<FinBankBatch>()
                .eq(FinBankBatch::getTenantId, ledger.getTenantId()).eq(FinBankBatch::getLedgerId, ledger.getId());
    }

    private LambdaQueryWrapper<FinBankLine> lineScope(FinLedger ledger) {
        return new LambdaQueryWrapper<FinBankLine>()
                .eq(FinBankLine::getTenantId, ledger.getTenantId()).eq(FinBankLine::getLedgerId, ledger.getId());
    }

    private String actor() {
        return ServiceIdentityContext.require().username();
    }

    private BankDtos.BatchView imported(Long tenantId, FinBankBatch batch, String result) {
        afterCommit("import", result, batch.getId());
        return batchView(tenantId, batch);
    }

    private void afterCommit(String operation, String result, Long id) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                metric(operation, result);
                log.info("银行对账动作 {}，结果 {}，记录 {}", operation, result, id);
            }
        });
    }

    private void metric(String operation, String result) {
        Metrics.counter("omni.finance.bank.reconciliation", "operation", operation, "result", result).increment();
    }

    private BankDtos.BatchView batchView(Long tenantId, FinBankBatch batch) {
        BankDtos.BatchView view = new BankDtos.BatchView();
        view.setId(batch.getId());
        view.setBatchKey(batch.getBatchKey());
        view.setAccountCode(batch.getAccountCode());
        view.setStatus(batch.getStatus());
        view.setRowCount(batch.getRowCount());
        view.setDuplicateCount(batch.getDuplicateCount());
        view.setFileSha256(batch.getFileSha256());
        view.setOpeningBalance(decimal(batch.getOpeningBalance()));
        view.setClosingBalance(decimal(batch.getClosingBalance()));
        view.setFromDate(Objects.toString(batch.getFromDate(), null));
        view.setThroughDate(Objects.toString(batch.getThroughDate(), null));
        view.setDifferenceReason(batch.getDifferenceReason());
        view.setResolutionReference(batch.getResolutionReference());
        view.setLines(batchLines(tenantId, batch.getId()).stream().map(this::lineView).toList());
        return view;
    }

    private List<FinBankLine> batchLines(Long tenantId, Long batchId) {
        return lineMapper.selectList(new LambdaQueryWrapper<FinBankLine>()
                .eq(FinBankLine::getTenantId, tenantId).eq(FinBankLine::getBatchId, batchId)
                .orderByAsc(FinBankLine::getLineNo));
    }

    private String decimal(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private BankDtos.LineView lineView(FinBankLine line) {
        BankDtos.LineView view = new BankDtos.LineView();
        view.setId(line.getId());
        view.setBatchId(line.getBatchId());
        view.setLineNo(line.getLineNo());
        view.setExternalKey(line.getExternalKey());
        view.setDirection(line.getDirection());
        view.setAmount(line.getAmount().toPlainString());
        view.setCurrencyCode(line.getCurrencyCode());
        view.setTxnDate(line.getTxnDate().format(DATE));
        view.setCounterparty(line.getCounterparty());
        view.setAccountCode(line.getAccountCode());
        view.setLegalEntityCode(line.getLegalEntityCode());
        view.setStatus(line.getStatus());
        view.setMatchedType(line.getMatchedType());
        view.setMatchedId(line.getMatchedId());
        view.setMatchActionId(line.getMatchActionId());
        view.setDifferenceReason(line.getDifferenceReason());
        return view;
    }
}
