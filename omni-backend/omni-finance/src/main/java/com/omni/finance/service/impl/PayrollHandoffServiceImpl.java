package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.ApprovedPayrollNet;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPayrollHandoff;
import com.omni.finance.entity.FinPostingException;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPayrollHandoffMapper;
import com.omni.finance.mapper.FinPostingExceptionMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.PayrollHandoffService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 工资批次过账实现。
 *
 * @author Omni-Stack Team
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PayrollHandoffServiceImpl implements PayrollHandoffService {

    private static final String PAYROLL = "PAYROLL";
    private static final String EXPENSE_ACCOUNT = "6601";
    private static final String PAYABLE_ACCOUNT = "2211";

    private final FinLedgerMapper ledgerMapper;
    private final FinPayrollHandoffMapper handoffMapper;
    private final FinVoucherMapper voucherMapper;
    private final FinPostingExceptionMapper exceptionMapper;
    private final LedgerPostingService ledgerPostingService;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    public Long post(Long tenantId, String legalEntityCode, String batchKey, String handoffActionId, String period,
                     String currencyCode, BigDecimal totalAmount) {
        return post(tenantId, legalEntityCode, batchKey, handoffActionId, period, currencyCode, totalAmount, null);
    }

    /** {@inheritDoc} */
    @Override
    public Long post(Long tenantId, String legalEntityCode, String batchKey, String handoffActionId, String period,
                     String currencyCode, BigDecimal totalAmount, ApprovedPayrollNet approvedNet) {
        if (period == null || !period.matches("[0-9]{4}-(0[1-9]|1[0-2])")) {
            throw new BusinessException(400, "期间格式必须为 yyyy-MM");
        }
        if (totalAmount == null || totalAmount.signum() <= 0) {
            throw new BusinessException(400, "工资汇总金额必须为正数");
        }
        BigDecimal amount;
        try {
            amount = totalAmount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new BusinessException(400, "工资汇总金额最多支持两位小数");
        }
        if (amount.precision() > 19) {
            throw new BusinessException(400, "工资汇总金额超出凭证精度");
        }
        BigDecimal net = approvedNet == null ? null : approvedNet.checkedAmount(amount);
        var input = new PayrollInput(legalEntityCode, batchKey, handoffActionId, period, currencyCode, amount, net, approvedNet);
        FinPayrollHandoff handoff = transact(() -> reserve(tenantId, input));
        return complete(tenantId, handoff.getId()).getId();
    }

    /** {@inheritDoc} */
    @Override
    public Optional<LedgerDtos.VoucherView> retryIfPayroll(Long tenantId, Long exceptionId) {
        FinPostingException failure = exceptionMapper.selectOne(new LambdaQueryWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, tenantId)
                .eq(FinPostingException::getId, exceptionId)
                .eq(FinPostingException::getSourceDomain, PAYROLL)
                .eq(FinPostingException::getPostingType, PAYROLL)
                .isNull(FinPostingException::getInboxEventId));
        if (failure == null) {
            return Optional.empty();
        }
        FinPayrollHandoff handoff = handoffMapper.selectOne(new LambdaQueryWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, tenantId)
                .eq(FinPayrollHandoff::getHandoffActionId, failure.getSourceActionId()));
        if (handoff == null || !handoff.getHandoffActionId().equals(failure.getSourceActionId())
                || !handoff.getLedgerId().equals(failure.getLedgerId())
                || !handoff.getPayloadSha256().equals(failure.getPayloadSha256())) {
            throw new BusinessException(409, "工资过账异常缺少可核实的原交接记录");
        }
        return Optional.of(complete(tenantId, handoff.getId()));
    }

    private FinPayrollHandoff reserve(Long tenantId, PayrollInput input) {
        FinPayrollHandoff existing = handoffMapper.selectOne(batch(tenantId, input.batchKey()));
        if (existing != null) {
            return requireSameInput(tenantId, input, existing);
        }
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLegalEntityCode, input.legalEntityCode())
                .eq(FinLedger::getStatus, 1)
                .orderByAsc(FinLedger::getId)
                .last("LIMIT 1"));
        if (ledger == null || !ledger.getLegalEntityCode().equals(input.legalEntityCode())) {
            throw new BusinessException(409, "账簿不存在或已停用");
        }
        String currency = input.currencyCode() == null ? ledger.getBaseCurrency() : input.currencyCode();
        if (!ledger.getBaseCurrency().equals(currency)) {
            throw new BusinessException(409, "工资币种与账簿本位币不一致");
        }
        FinPayrollHandoff handoff = new FinPayrollHandoff();
        handoff.setTenantId(tenantId);
        handoff.setBatchKey(input.batchKey());
        handoff.setHandoffActionId(input.actionId());
        handoff.setLedgerId(ledger.getId());
        handoff.setLedgerCode(ledger.getLedgerCode());
        handoff.setLegalEntityCode(ledger.getLegalEntityCode());
        handoff.setPeriodCode(input.period());
        handoff.setCurrencyCode(currency);
        handoff.setTotalAmount(input.amount());
        if (input.approvedNet() != null) {
            handoff.setApprovedNetAmount(input.net());
            handoff.setPayrollApprovalRef(input.approvedNet().approvalRef());
            handoff.setPayrollContentSha256(input.approvedNet().contentSha256());
        }
        handoff.setPayloadSha256(fingerprint(tenantId, input, currency));
        try {
            handoffMapper.insert(handoff);
        } catch (DuplicateKeyException conflict) {
            FinPayrollHandoff winner = handoffMapper.selectOne(batch(tenantId, input.batchKey()).last("FOR UPDATE"));
            if (winner == null) {
                throw new BusinessException(409, "交接动作已绑定其他工资批次");
            }
            return requireSameInput(tenantId, input, winner);
        }
        rejectUnverifiedLegacy(handoff);
        return handoff;
    }

    private LambdaQueryWrapper<FinPayrollHandoff> batch(Long tenantId, String batchKey) {
        return new LambdaQueryWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, tenantId)
                .eq(FinPayrollHandoff::getBatchKey, batchKey);
    }

    private FinPayrollHandoff requireSameInput(Long tenantId, PayrollInput input, FinPayrollHandoff saved) {
        String currency = input.currencyCode() == null ? saved.getCurrencyCode() : input.currencyCode();
        if (!saved.getPayloadSha256().equals(fingerprint(tenantId, input, currency))) {
            throw new BusinessException(409, "工资批次、交接动作或请求内容与首次受理不一致");
        }
        return saved;
    }

    private String fingerprint(Long tenantId, PayrollInput input, String currency) {
        try {
            List<String> fields = new ArrayList<>(List.of(tenantId.toString(),
                    input.batchKey(), input.actionId(), input.legalEntityCode(), input.period(),
                    currency, input.amount().toPlainString()));
            if (input.approvedNet() != null) {
                fields.add(input.net().toPlainString());
                fields.add(input.approvedNet().approvalRef());
                fields.add(input.approvedNet().contentSha256());
            }
            String canonical = objectMapper.writeValueAsString(fields);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法计算工资交接摘要", exception);
        }
    }

    private void rejectUnverifiedLegacy(FinPayrollHandoff handoff) {
        List<FinVoucher> historical = voucherMapper.selectList(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, handoff.getTenantId())
                .eq(FinVoucher::getSourceDomain, PAYROLL)
                .eq(FinVoucher::getPostingType, PAYROLL)
                .eq(FinVoucher::getSourceActionId, sourceKey(handoff))
                .last("LIMIT 2"));
        if (historical.isEmpty()) {
            return;
        }
        FinVoucher legacy = historical.getFirst();
        if (historical.size() != 1 || !handoff.getLedgerId().equals(legacy.getLedgerId())
                || !handoff.getLegalEntityCode().equals(legacy.getLegalEntityCode())
                || !handoff.getCurrencyCode().equals(legacy.getCurrencyCode())
                || !YearMonth.parse(handoff.getPeriodCode()).atDay(1).equals(legacy.getBusinessDate())
                || handoff.getTotalAmount().compareTo(legacy.getTotalDebit()) != 0
                || handoff.getTotalAmount().compareTo(legacy.getTotalCredit()) != 0) {
            log.warn("历史工资凭证范围或金额冲突: tenantId={}, voucherId={}", handoff.getTenantId(), legacy.getId());
            throw new BusinessException(409, "既有工资凭证与本次交接的账簿或来源事实不符，需要核对");
        }
        log.warn("历史工资凭证需要核对原交接动作: tenantId={}, voucherId={}", handoff.getTenantId(), legacy.getId());
        throw new BusinessException(409, "历史工资凭证缺少可核实的交接动作，请核对 HR 原回执");
    }

    private LedgerDtos.VoucherView complete(Long tenantId, Long handoffId) {
        try {
            return transact(() -> postReserved(tenantId, handoffId));
        } catch (LedgerPostingRejection rejection) {
            Long committed = transact(() -> recordFailure(tenantId, handoffId, rejection));
            if (committed != null) {
                return ledgerPostingService.get(tenantId, committed);
            }
            log.warn("工资交接过账失败: tenantId={}, receiptId={}, reason={}", tenantId, handoffId, rejection.reason());
            int code = rejection.reason() == LedgerPostingRejection.Reason.PERIOD_LOCKED ? 423 : rejection.getCode();
            throw new BusinessException(code, rejection.getMessage());
        }
    }

    private LedgerDtos.VoucherView postReserved(Long tenantId, Long handoffId) {
        FinPayrollHandoff handoff = lock(tenantId, handoffId);
        if (handoff.getVoucherId() != null) {
            return ledgerPostingService.get(tenantId, handoff.getVoucherId());
        }
        rejectUnverifiedLegacy(handoff);
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId).eq(FinLedger::getId, handoff.getLedgerId())
                .eq(FinLedger::getLedgerCode, handoff.getLedgerCode())
                .eq(FinLedger::getLegalEntityCode, handoff.getLegalEntityCode())
                .eq(FinLedger::getBaseCurrency, handoff.getCurrencyCode()).eq(FinLedger::getStatus, 1));
        if (ledger == null) {
            throw new LedgerPostingRejection(LedgerPostingRejection.Reason.LEDGER_UNAVAILABLE,
                    409, "原交接对应账簿已停用或范围已变化");
        }
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, postingRequest(handoff));
        if (handoffMapper.update(null, new LambdaUpdateWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, tenantId).eq(FinPayrollHandoff::getId, handoffId)
                .isNull(FinPayrollHandoff::getVoucherId).set(FinPayrollHandoff::getVoucherId, voucher.getId())) != 1) {
            throw new IllegalStateException("工资交接凭证回写失败");
        }
        FinPostingException failure = findFailure(handoff);
        if (failure != null) {
            failure.setStatus("RESOLVED");
            failure.setResolvedVoucherId(voucher.getId());
            failure.setRetryCount(failure.getRetryCount() + 1);
            updateFailure(failure);
        }
        return voucher;
    }

    private FinPayrollHandoff lock(Long tenantId, Long handoffId) {
        FinPayrollHandoff handoff = handoffMapper.selectOne(new LambdaQueryWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, tenantId)
                .eq(FinPayrollHandoff::getId, handoffId)
                .last("FOR UPDATE"));
        if (handoff == null) {
            throw new BusinessException(409, "原工资交接受理记录不存在");
        }
        return handoff;
    }

    private FinPostingException findFailure(FinPayrollHandoff handoff) {
        return exceptionMapper.selectOne(new LambdaQueryWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, handoff.getTenantId())
                .eq(FinPostingException::getLedgerId, handoff.getLedgerId())
                .eq(FinPostingException::getSourceDomain, PAYROLL)
                .eq(FinPostingException::getSourceActionId, handoff.getHandoffActionId())
                .eq(FinPostingException::getPostingType, PAYROLL));
    }

    private Long recordFailure(Long tenantId, Long handoffId, LedgerPostingRejection rejection) {
        FinPayrollHandoff handoff = lock(tenantId, handoffId);
        if (handoff.getVoucherId() != null) {
            return handoff.getVoucherId();
        }
        FinPostingException failure = findFailure(handoff);
        boolean first = failure == null;
        if (first) {
            failure = new FinPostingException();
            failure.setTenantId(tenantId);
            failure.setLedgerId(handoff.getLedgerId());
            failure.setSourceDomain(PAYROLL);
            failure.setSourceActionId(handoff.getHandoffActionId());
            failure.setPostingType(PAYROLL);
            failure.setPayloadSha256(handoff.getPayloadSha256());
            failure.setRetryCount(0);
            failure.setVersion(0);
            failure.setDeleted(0);
        } else {
            failure.setRetryCount(failure.getRetryCount() + 1);
        }
        failure.setStatus("FAILED");
        failure.setFailureCode(rejection.reason().name());
        failure.setFailureMessage(handoff.getPeriodCode() + " " + rejection.getMessage());
        if (first) {
            exceptionMapper.insert(failure);
        } else {
            updateFailure(failure);
        }
        return null;
    }

    private void updateFailure(FinPostingException failure) {
        if (exceptionMapper.updateById(failure) != 1) {
            throw new IllegalStateException("工资过账异常记录更新失败");
        }
    }

    private LedgerDtos.PostingRequest postingRequest(FinPayrollHandoff handoff) {
        LedgerDtos.PostingRequest request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(handoff.getLedgerCode());
        request.setLegalEntityCode(handoff.getLegalEntityCode());
        request.setSourceDomain(PAYROLL);
        request.setSourceActionId(sourceKey(handoff));
        request.setPostingType(PAYROLL);
        request.setBusinessDate(YearMonth.parse(handoff.getPeriodCode()).atDay(1));
        request.setCurrencyCode(handoff.getCurrencyCode());
        request.setMemo("工资计提 " + handoff.getBatchKey());
        LedgerDtos.PostingLine debit = new LedgerDtos.PostingLine();
        debit.setAccountCode(EXPENSE_ACCOUNT);
        debit.setDebit(handoff.getTotalAmount());
        debit.setSourceDocumentId(handoff.getBatchKey());
        LedgerDtos.PostingLine credit = new LedgerDtos.PostingLine();
        credit.setAccountCode(PAYABLE_ACCOUNT);
        credit.setCredit(handoff.getTotalAmount());
        credit.setSourceDocumentId(handoff.getBatchKey());
        request.setLines(List.of(debit, credit));
        return request;
    }

    private String sourceKey(FinPayrollHandoff handoff) {
        return PAYROLL + ":" + handoff.getBatchKey();
    }

    private <T> T transact(Supplier<T> operation) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction.execute(status -> operation.get());
    }

    private record PayrollInput(String legalEntityCode, String batchKey, String actionId, String period,
                                String currencyCode, BigDecimal amount, BigDecimal net, ApprovedPayrollNet approvedNet) { }
}
