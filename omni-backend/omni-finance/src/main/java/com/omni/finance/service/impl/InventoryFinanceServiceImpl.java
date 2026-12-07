package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.entity.FinInboxEvent;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPostingException;
import com.omni.finance.entity.FinTaxReceipt;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinInboxEventMapper;
import com.omni.finance.mapper.FinPostingExceptionMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.FinancePostingResultPublisher;
import com.omni.finance.service.InventoryFinanceService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.impl.InventoryPostingEvent.Rejected;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** 库存移动的收件去重、账簿过账及失败回执。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryFinanceServiceImpl implements InventoryFinanceService {

    private static final String RECEIVED = "RECEIVED";
    private static final String POSTED = "POSTED";
    private static final String IGNORED = "IGNORED";
    private static final String FAILED = "FAILED";
    private static final String CONFLICT = "CONFLICT";
    private static final String POSTING_CONSUMER = "posting-consumer";

    private final FinInboxEventMapper inboxMapper;
    private final FinPostingExceptionMapper exceptionMapper;
    private final FinVoucherMapper voucherMapper;
    private final LedgerPostingService ledgerPostingService;
    private final InventoryPostingResolver resolver;
    private final FinanceStocktakePosting stocktakePosting;
    private final SupplierReturnCreditPosting supplierCredits;
    private final FinancePostingResultPublisher postingResults;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    public void handleStockMovement(Map<String, Object> event) {
        consume(event, false);
    }

    /** {@inheritDoc} */
    @Override
    public void handleSupplierReturn(Map<String, Object> event) {
        consume(event, true);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public SupplierReturnPosted postSupplierReturnCredit(FinLedger ledger, FinTaxReceipt row, TaxReceiptDtos.Import red,
                                                        TaxReceiptDtos.CreditRecoveryDecision recovery) {
        Long tenant = ledger.getTenantId();
        FinInboxEvent inbox = inboxMapper.selectOne(new LambdaQueryWrapper<FinInboxEvent>()
                .eq(FinInboxEvent::getTenantId, tenant)
                .eq(FinInboxEvent::getConsumerName, InventoryPostingEvent.RETURN_CONSUMER)
                .eq(FinInboxEvent::getActionSha256,
                        InventoryPostingEvent.supplierReturnActionHash(red.returnActionId(), objectMapper))
                .last("FOR UPDATE"));
        if (inbox == null || inbox.getEventPayload() == null) {
            throw new BusinessException(409, "待接收可核对的 C-14 确认退货，保留原红字重试入口");
        }
        if (inbox.getVoucherId() != null || POSTED.equals(inbox.getStatus())) {
            throw new BusinessException(409, "该库存退货已有财务凭证，请核对原贷项或原暂估冲回");
        }
        if (!FAILED.equals(inbox.getStatus()) || !ledger.getId().equals(inbox.getLedgerId())) {
            throw new BusinessException(409, "库存退货尚未进入当前账簿的待贷项状态");
        }
        FinPostingException pending = exceptionByInbox(inbox);
        if (pending == null || !"PENDING".equals(pending.getStatus())
                || !"PURCHASE_RETURN_CREDIT_PENDING".equals(pending.getFailureCode())) {
            throw new BusinessException(409, "请先核对原库存退货的财务异常，确认符合红字贷项条件");
        }
        InventoryPostingEvent event = InventoryPostingEvent.restore(inbox.getEventPayload(), inbox.getConsumerName(), objectMapper);
        event.validateEnvelope();
        if (!tenant.equals(event.tenantId()) || !inbox.getPayloadSha256().equals(event.payloadHash())
                || !red.returnActionId().equals(event.sourceAction())
                || !ledger.getLegalEntityCode().equals(event.field("legalEntityCode"))
                || !ledger.getBaseCurrency().equals(event.field("currencyCode"))) {
            throw new BusinessException(409, "库存退货原始收件与红字动作、账簿或摘要不符");
        }
        SupplierReturnPosted result = supplierCredits.post(ledger, row, red, event, recovery);
        finish(inbox, ledger.getId(), result.voucher(), true);
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public LedgerDtos.VoucherView retryException(Long tenantId, Long exceptionId) {
        FinPostingException exception = exceptionMapper.selectOne(new LambdaQueryWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, tenantId)
                .eq(FinPostingException::getId, exceptionId));
        if (exception == null) {
            throw new BusinessException(404, "过账异常不存在");
        }
        if ("RESOLVED".equals(exception.getStatus())) {
            return exception.getResolvedVoucherId() == null ? null
                    : ledgerPostingService.get(tenantId, exception.getResolvedVoucherId());
        }
        if (exception.getInboxEventId() == null) {
            if (isHistoricalInventoryException(exception)) {
                throw new BusinessException(409, "此历史异常缺少可核实的库存原事件，请按原始 Outbox 载荷重放");
            }
            return ledgerPostingService.retryException(tenantId, exceptionId);
        }
        FinInboxEvent inbox = inboxMapper.selectOne(inboxById(tenantId, exception.getInboxEventId()));
        if (inbox == null || inbox.getEventPayload() == null || CONFLICT.equals(inbox.getStatus())) {
            throw new BusinessException(409, "库存事件冲突或缺少原始收件，需核对来源");
        }
        InventoryPostingEvent event = InventoryPostingEvent.restore(
                inbox.getEventPayload(), inbox.getConsumerName(), objectMapper);
        if (!tenantId.equals(event.tenantId()) || !inbox.getPayloadSha256().equals(event.payloadHash())) {
            throw new BusinessException(409, "库存原始收件与租户或摘要不一致");
        }
        return process(event, inbox, true);
    }

    private void consume(Map<String, Object> wire, boolean supplierReturn) {
        if (wire == null) {
            return;
        }
        InventoryPostingEvent event = InventoryPostingEvent.read(wire, supplierReturn, objectMapper);
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, event.tenantId(), event.consumer()));
        try {
            FinInboxEvent inbox = transact(() -> reserve(event));
            if (inbox != null && RECEIVED.equals(inbox.getStatus())) {
                process(event, inbox, false);
            }
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private FinInboxEvent reserve(InventoryPostingEvent event) {
        FinInboxEvent candidate = receipt(event, RECEIVED);
        candidate.setActionSha256(event.actionHash());
        candidate.setEventPayload(event.rawJson());
        inboxMapper.reserve(candidate);
        FinInboxEvent delivery = lockedDelivery(event.tenantId(), event.consumer(), event.eventId());
        if (delivery != null) {
            if ("PROCESSED".equals(delivery.getStatus()) && delivery.getEventPayload() == null) {
                if (!event.legacyHash().equals(delivery.getPayloadSha256())) {
                    recordConflict(event);
                }
                return null;
            }
            FinInboxEvent owner = delivery.getCanonicalInboxId() == null ? delivery
                    : inboxMapper.selectOne(inboxById(event.tenantId(), delivery.getCanonicalInboxId())
                        .last("FOR UPDATE"));
            if (!sameEvent(event, owner)) {
                recordConflict(event);
                return null;
            }
            return owner;
        }
        FinInboxEvent owner = inboxMapper.selectOne(new LambdaQueryWrapper<FinInboxEvent>()
                .eq(FinInboxEvent::getTenantId, event.tenantId())
                .eq(FinInboxEvent::getConsumerName, event.consumer())
                .eq(FinInboxEvent::getActionSha256, event.actionHash())
                .last("FOR UPDATE"));
        if (!sameEvent(event, owner)) {
            recordConflict(event);
            return null;
        }
        FinInboxEvent alias = receipt(event, "ALIAS");
        alias.setCanonicalInboxId(owner.getId());
        inboxMapper.reserve(alias);
        FinInboxEvent saved = lockedDelivery(event.tenantId(), event.consumer(), event.eventId());
        if (saved == null || !owner.getId().equals(saved.getCanonicalInboxId())) {
            recordConflict(event);
            return null;
        }
        return owner;
    }

    private boolean sameEvent(InventoryPostingEvent event, FinInboxEvent owner) {
        return owner != null && event.actionHash().equals(owner.getActionSha256())
                && event.payloadHash().equals(owner.getPayloadSha256());
    }

    private LedgerDtos.VoucherView process(InventoryPostingEvent event, FinInboxEvent receipt, boolean retry) {
        FinLedger ledger = null;
        try {
            event.validateEnvelope();
            if (resolver.ignored(event)) {
                return transact(() -> ignore(event, receipt.getId(), retry));
            }
            if (event.supplierReturn() && event.field("legalEntityCode") == null) {
                LedgerDtos.VoucherView historical = transact(() -> replayLegacyReturn(event, receipt.getId(), retry));
                if (historical != null) {
                    return historical;
                }
                throw new Rejected("LEGACY_RETURN_SCOPE_UNVERIFIED", "旧采购退货缺少仓库、法人或原成本币种快照，需要核对原收货");
            }
            ledger = resolver.route(event);
            FinLedger routedLedger = ledger;
            return transact(() -> post(event, receipt.getId(), routedLedger, retry));
        } catch (BusinessException failure) {
            if (failure.getCode() >= 500) {
                throw failure;
            }
            FinLedger routedLedger = ledger;
            LedgerDtos.VoucherView committed = transact(() -> recordFailure(
                    event, receipt.getId(), routedLedger, failure, retry));
            if (committed == null && retry) {
                throw failure;
            }
            return committed;
        }
    }

    private LedgerDtos.VoucherView post(InventoryPostingEvent event, Long inboxId, FinLedger ledger, boolean retry) {
        FinInboxEvent inbox = lockInbox(event.tenantId(), inboxId);
        if (settled(inbox, retry)) {
            return existingResult(inbox);
        }
        if (inbox.getLedgerId() != null && !ledger.getId().equals(inbox.getLedgerId())) {
            throw new Rejected("LEDGER_ROUTE_CHANGED", "本动作已有核实账簿，后续映射变化须人工处理");
        }
        if (event.stocktake()) {
            LedgerDtos.VoucherView firstVoucher = stocktakePosting.post(event, ledger);
            finish(inbox, ledger.getId(), firstVoucher, retry);
            return firstVoucher;
        }
        LedgerDtos.PostingRequest request = resolver.request(event, ledger);
        if (request == null) {
            return ignore(event, inboxId, retry);
        }
        FinVoucher historical = historicalVoucher(event);
        LedgerDtos.VoucherView voucher;
        if (historical == null) {
            if (event.supplierReturn()) {
                resolver.checkPurchaseReturn(event, ledger);
            }
            voucher = ledgerPostingService.post(event.tenantId(), request);
        } else {
            voucher = verifiedReplay(event, historical, ledger, request);
        }
        finish(inbox, ledger.getId(), voucher, retry);
        return voucher;
    }

    private LedgerDtos.VoucherView ignore(InventoryPostingEvent event, Long inboxId, boolean retry) {
        FinInboxEvent inbox = lockInbox(event.tenantId(), inboxId);
        if (settled(inbox, retry)) {
            return existingResult(inbox);
        }
        inbox.setStatus(IGNORED);
        inboxMapper.updateById(inbox);
        resolveException(exceptionByInbox(inbox), null, retry);
        return null;
    }

    private LedgerDtos.VoucherView replayLegacyReturn(InventoryPostingEvent event, Long inboxId, boolean retry) {
        FinInboxEvent inbox = lockInbox(event.tenantId(), inboxId);
        if (settled(inbox, retry)) {
            return existingResult(inbox);
        }
        FinVoucher previous = historicalVoucher(event);
        if (previous == null) {
            return null;
        }
        event.requireId("movementId");
        if (!"CONFIRMED".equals(event.field("status")) || previous.getTotalDebit().compareTo(event.value()) != 0) {
            throw new Rejected("HISTORICAL_SOURCE_CONFLICT", "旧采购退货结果与同一动作已过账事实冲突");
        }
        LedgerDtos.VoucherView voucher = ledgerPostingService.get(event.tenantId(), previous.getId());
        finish(inbox, previous.getLedgerId(), voucher, retry);
        return voucher;
    }

    private FinVoucher historicalVoucher(InventoryPostingEvent event) {
        List<FinVoucher> vouchers = voucherMapper.selectList(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, event.tenantId())
                .eq(FinVoucher::getSourceDomain, event.sourceDomain())
                .eq(FinVoucher::getSourceActionId, event.sourceAction())
                .eq(FinVoucher::getPostingType, event.postingType())
                .last("LIMIT 2"));
        if (vouchers.size() > 1) {
            throw new Rejected("HISTORICAL_LEDGER_CONFLICT", "原动作在历史上关联多个账簿，须先对账");
        }
        return vouchers.isEmpty() ? null : vouchers.getFirst();
    }

    private LedgerDtos.VoucherView verifiedReplay(InventoryPostingEvent event, FinVoucher existing,
                                                   FinLedger ledger, LedgerDtos.PostingRequest request) {
        if (!ledger.getId().equals(existing.getLedgerId())
                || !request.getLegalEntityCode().equals(existing.getLegalEntityCode())
                || !request.getCurrencyCode().equals(existing.getCurrencyCode())) {
            throw new Rejected("HISTORICAL_LEDGER_CONFLICT", "原动作已在其他账簿过账，须先对账");
        }
        LedgerDtos.VoucherView voucher = ledgerPostingService.get(event.tenantId(), existing.getId());
        if (!request.getBusinessDate().equals(existing.getBusinessDate())
                || voucher.getLines().size() != request.getLines().size()
                || request.getLines().stream().anyMatch(expected -> voucher.getLines().stream()
                    .noneMatch(line -> sameLine(expected, line)))) {
            throw new Rejected("HISTORICAL_SOURCE_CONFLICT", "原动作的日期、金额或分录与既有凭证冲突");
        }
        return voucher;
    }

    private boolean sameLine(LedgerDtos.PostingLine expected, LedgerDtos.VoucherLineView line) {
        return expected.getAccountCode().equals(line.getAccountCode())
                && zeroIfNull(expected.getDebit()).compareTo(new BigDecimal(line.getDebit())) == 0
                && zeroIfNull(expected.getCredit()).compareTo(new BigDecimal(line.getCredit())) == 0
                && matchingHistoricalReference(expected.getSourceDocumentId(), line.getSourceDocumentId())
                && matchingHistoricalReference(expected.getSourceLineId(), line.getSourceLineId());
    }

    private boolean matchingHistoricalReference(String requested, String existing) {
        return existing == null || existing.isBlank() || Objects.equals(requested, existing);
    }

    private BigDecimal zeroIfNull(BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }

    private void finish(FinInboxEvent inbox, Long ledgerId, LedgerDtos.VoucherView voucher, boolean retry) {
        inbox.setLedgerId(ledgerId);
        inbox.setVoucherId(voucher.getId());
        inbox.setStatus(POSTED);
        inboxMapper.updateById(inbox);
        FinPostingException linked = exceptionByInbox(inbox);
        FinPostingException legacy = exceptionBySource(inbox.getTenantId(), ledgerId,
                voucher.getSourceDomain(), voucher.getSourceActionId(), voucher.getPostingType());
        if (linked != null && legacy == null) {
            linked.setLedgerId(ledgerId);
        }
        resolveException(linked, voucher.getId(), retry);
        if (legacy != null && legacy.getInboxEventId() == null) {
            resolveException(legacy, voucher.getId(), retry && linked == null);
        }
    }

    private void resolveException(FinPostingException exception, Long voucherId, boolean retry) {
        if (exception == null || "RESOLVED".equals(exception.getStatus())) {
            return;
        }
        exception.setStatus("RESOLVED");
        exception.setResolvedVoucherId(voucherId);
        if (retry) {
            exception.setRetryCount(exception.getRetryCount() + 1);
        }
        exceptionMapper.updateById(exception);
    }

    private LedgerDtos.VoucherView recordFailure(InventoryPostingEvent event, Long inboxId, FinLedger ledger,
                                                  BusinessException failure, boolean retry) {
        FinInboxEvent inbox = lockInbox(event.tenantId(), inboxId);
        if (settled(inbox, retry)) {
            return existingResult(inbox);
        }
        String code = failure instanceof Rejected rejected ? rejected.failureCode() : "POSTING_FAILED";
        Long ledgerId = inbox.getLedgerId() != null ? inbox.getLedgerId() : ledger == null ? null : ledger.getId();
        inbox.setLedgerId(ledgerId);
        inbox.setStatus(FAILED);
        inboxMapper.updateById(inbox);
        FinPostingException exception = exceptionByInbox(inbox);
        FinPostingException scoped = exceptionBySource(event.tenantId(), ledgerId,
                event.sourceDomain(), event.sourceAction(), event.postingType());
        if (exception == null && scoped != null && scoped.getInboxEventId() == null
                && !"RESOLVED".equals(scoped.getStatus())) {
            exception = scoped;
            exception.setInboxEventId(inbox.getId());
        }
        int exceptionCount = exception == null ? 0 : exception.getRetryCount();
        boolean changed = exception == null || !code.equals(exception.getFailureCode())
                || !Objects.equals(shortMessage(failure.getMessage()), exception.getFailureMessage());
        if (exception == null) {
            exception = exception(event, inbox, event.postingType());
        }
        if (scoped == null || Objects.equals(scoped.getId(), exception.getId())) {
            exception.setLedgerId(ledgerId);
        }
        exception.setFailureCode(code);
        exception.setFailureMessage(shortMessage(failure.getMessage()));
        exception.setStatus("PENDING");
        exception.setRetryCount(exceptionCount + (retry ? 1 : 0));
        writeException(exception);
        if (changed) {
            postingResults.failed(event.tenantId(), event.sourceDomain(), event.sourceAction(),
                    event.postingType(), code, event.periodHint());
        }
        log.warn("库存过账已记录待处理异常: tenantId={}, action={}, code={}",
                event.tenantId(), event.sourceAction(), code);
        return null;
    }

    private void recordConflict(InventoryPostingEvent event) {
        FinInboxEvent diagnostic = receipt(event, CONFLICT);
        diagnostic.setConsumerName(event.consumer() + "-conflict");
        diagnostic.setEventId(InventoryPostingEvent.sha256(
                event.eventId() + ":" + event.actionHash() + ":" + event.payloadHash()));
        diagnostic.setEventPayload(event.rawJson());
        inboxMapper.reserve(diagnostic);
        FinInboxEvent saved = lockedDelivery(event.tenantId(), diagnostic.getConsumerName(), diagnostic.getEventId());
        if (exceptionByInbox(saved) != null) {
            return;
        }
        FinPostingException conflict = exception(event, saved, "EVENT_CONFLICT");
        conflict.setStatus("PENDING");
        conflict.setFailureCode("INVENTORY_EVENT_CONFLICT");
        conflict.setFailureMessage("已登记的事件 ID 或库存动作收到不同内容，原处理结果保留");
        exceptionMapper.insert(conflict);
        log.warn("库存事件冲突已记录: tenantId={}, action={}", event.tenantId(), event.sourceAction());
    }

    private FinPostingException exception(InventoryPostingEvent event, FinInboxEvent inbox, String postingType) {
        FinPostingException exception = new FinPostingException();
        exception.setTenantId(event.tenantId());
        exception.setInboxEventId(inbox.getId());
        exception.setSourceDomain(event.sourceDomain());
        exception.setSourceActionId(event.sourceAction());
        exception.setPostingType(postingType);
        exception.setPayloadSha256(event.payloadHash());
        exception.setRetryCount(0);
        exception.setVersion(0);
        exception.setDeleted(0);
        exception.setCreateBy(POSTING_CONSUMER);
        exception.setUpdateBy(POSTING_CONSUMER);
        return exception;
    }

    private void writeException(FinPostingException exception) {
        if (exception.getId() == null) {
            exceptionMapper.insert(exception);
        } else {
            exceptionMapper.updateById(exception);
        }
    }

    private FinPostingException exceptionByInbox(FinInboxEvent inbox) {
        return exceptionMapper.selectOne(new LambdaQueryWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, inbox.getTenantId())
                .eq(FinPostingException::getInboxEventId, inbox.getId())
                .last("FOR UPDATE"));
    }

    private FinPostingException exceptionBySource(Long tenantId, Long ledgerId, String domain,
                                                   String action, String type) {
        if (ledgerId == null) {
            return null;
        }
        return exceptionMapper.selectOne(new LambdaQueryWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, tenantId)
                .eq(FinPostingException::getLedgerId, ledgerId)
                .eq(FinPostingException::getSourceDomain, domain)
                .eq(FinPostingException::getSourceActionId, action)
                .eq(FinPostingException::getPostingType, type)
                .last("FOR UPDATE"));
    }

    private FinInboxEvent receipt(InventoryPostingEvent event, String status) {
        FinInboxEvent inbox = new FinInboxEvent();
        inbox.setTenantId(event.tenantId());
        inbox.setConsumerName(event.consumer());
        inbox.setEventId(event.eventId());
        inbox.setEventType(event.eventType());
        inbox.setSourceKey(event.sourceAction());
        inbox.setPayloadSha256(event.payloadHash());
        inbox.setStatus(status);
        return inbox;
    }

    private FinInboxEvent lockedDelivery(Long tenantId, String consumer, String eventId) {
        return inboxMapper.selectOne(new LambdaQueryWrapper<FinInboxEvent>()
                .eq(FinInboxEvent::getTenantId, tenantId)
                .eq(FinInboxEvent::getConsumerName, consumer)
                .eq(FinInboxEvent::getEventId, eventId)
                .last("FOR UPDATE"));
    }

    private FinInboxEvent lockInbox(Long tenantId, Long inboxId) {
        FinInboxEvent inbox = inboxMapper.selectOne(inboxById(tenantId, inboxId).last("FOR UPDATE"));
        if (inbox == null) {
            throw new IllegalStateException("库存过账收件不存在");
        }
        return inbox;
    }

    private LambdaQueryWrapper<FinInboxEvent> inboxById(Long tenantId, Long inboxId) {
        return new LambdaQueryWrapper<FinInboxEvent>()
                .eq(FinInboxEvent::getTenantId, tenantId).eq(FinInboxEvent::getId, inboxId);
    }

    private boolean settled(FinInboxEvent inbox, boolean retry) {
        return POSTED.equals(inbox.getStatus()) || IGNORED.equals(inbox.getStatus())
                || !retry && FAILED.equals(inbox.getStatus());
    }

    private LedgerDtos.VoucherView existingResult(FinInboxEvent inbox) {
        return inbox.getVoucherId() == null ? null : ledgerPostingService.get(inbox.getTenantId(), inbox.getVoucherId());
    }

    private boolean isHistoricalInventoryException(FinPostingException exception) {
        return switch (exception.getPostingType()) {
            case "GOODS_RECEIPT_ACCRUAL", "SALES_COGS", "SALES_RETURN", "PROD_MATERIAL_ISSUE",
                 "PROD_MATERIAL_RETURN", "FG_RECEIPT", "PURCHASE_RETURN" -> true;
            default -> false;
        };
    }

    private String shortMessage(String message) {
        return message == null || message.length() <= 500 ? message : message.substring(0, 500);
    }

    private <T> T transact(Supplier<T> operation) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction.execute(status -> operation.get());
    }
}
