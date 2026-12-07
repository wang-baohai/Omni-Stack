package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinManufacturingOperationRuleMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.ManufacturingOperationPostingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** 由财务选择专用规则并以工序确认为唯一业务来源。 */
@Service
@RequiredArgsConstructor
public class ManufacturingOperationPostingServiceImpl implements ManufacturingOperationPostingService {

    private static final String SOURCE = "MANUFACTURING";
    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);

    private final FinLedgerMapper ledgerMapper;
    private final FinManufacturingOperationRuleMapper ruleMapper;
    private final LedgerPostingService ledgerPostingService;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LedgerDtos.VoucherView post(Long tenantId, LedgerDtos.ManufacturingOperationCost operation) {
        if (!("OPERATION:" + operation.operationId()).equals(operation.sourceActionId())) {
            throw new BusinessException(400, "工序成本来源键与确认工序不符");
        }
        BigDecimal amount = operation.minutes().multiply(operation.ratePerHour())
                .divide(MINUTES_PER_HOUR, 2, RoundingMode.HALF_UP);
        if (amount.compareTo(operation.amount()) != 0) {
            throw new BusinessException(409, "工时与费率快照无法核对过账金额");
        }
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, operation.ledgerCode())
                .last("LIMIT 1"));
        if (ledger == null || !ledger.getLegalEntityCode().equals(operation.legalEntityCode())
                || !ledger.getBaseCurrency().equals(operation.currencyCode())) {
            throw new BusinessException(403, "工序成本的法人或币种不在账簿范围");
        }
        String snapshot = "工序 " + operation.operationId() + "，费率 " + operation.rateId()
                + "，工时分钟 " + operation.minutes().stripTrailingZeros().toPlainString()
                + "，每小时 " + operation.ratePerHour().stripTrailingZeros().toPlainString()
                + "，费率批准依据 " + operation.rateApprovalRef();
        LedgerDtos.SourceQuery source = new LedgerDtos.SourceQuery();
        source.setLedgerCode(ledger.getLedgerCode());
        source.setSourceDomain(SOURCE);
        source.setSourceActionId(operation.sourceActionId());
        source.setPostingType(LedgerPostingService.MANUFACTURING_OPERATION);
        FinVoucher existing = ledgerPostingService.findBySource(tenantId, source);
        if (existing != null) {
            return verify(ledgerPostingService.get(tenantId, existing.getId()), operation, snapshot);
        }

        var rule = ruleMapper.applicable(tenantId, ledger.getId(), operation.businessDate());
        if (rule == null || rule.getApprovalRef() == null || rule.getApprovalRef().isBlank()) {
            throw new BusinessException(409, "缺少已批准的工序成本过账规则");
        }
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setCurrencyCode(ledger.getBaseCurrency());
        posting.setSourceDomain(SOURCE);
        posting.setSourceActionId(operation.sourceActionId());
        posting.setPostingType(LedgerPostingService.MANUFACTURING_OPERATION);
        posting.setBusinessDate(operation.businessDate());
        posting.setMemo(snapshot);
        LedgerDtos.PostingLine debit = line(operation, rule.getWipAccountCode());
        debit.setDebit(amount);
        LedgerDtos.PostingLine credit = line(operation, rule.getAbsorptionAccountCode());
        credit.setCredit(amount);
        posting.setLines(List.of(debit, credit));
        return verify(ledgerPostingService.postManufacturingOperation(tenantId, posting, rule.getVersionNo()),
                operation, snapshot);
    }

    private LedgerDtos.PostingLine line(LedgerDtos.ManufacturingOperationCost operation, String account) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(account);
        line.setSourceDocumentId(operation.workOrderNo());
        line.setSourceLineId(operation.operationId().toString());
        return line;
    }

    private LedgerDtos.VoucherView verify(LedgerDtos.VoucherView voucher,
                                          LedgerDtos.ManufacturingOperationCost operation, String snapshot) {
        if (!"POSTED".equals(voucher.getStatus()) || !snapshot.equals(voucher.getMemo())
                || !operation.businessDate().toString().equals(voucher.getBusinessDate())
                || new BigDecimal(voucher.getTotalDebit()).compareTo(operation.amount()) != 0
                || voucher.getLines().size() != 2
                || voucher.getLines().stream().anyMatch(line -> !operation.workOrderNo().equals(line.getSourceDocumentId())
                    || !operation.operationId().toString().equals(line.getSourceLineId()))) {
            throw new BusinessException(409, "原工序凭证与当前成本快照不符");
        }
        return voucher;
    }
}
