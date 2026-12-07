package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.dto.InvoiceDtos;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.ProcurementMatchDtos;
import com.omni.finance.entity.FinApBalance;
import com.omni.finance.entity.FinInvoiceAllocation;
import com.omni.finance.entity.FinInvoiceCorrection;
import com.omni.finance.entity.FinInvoiceException;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinMatchQuota;
import com.omni.finance.entity.FinSupplierInvoice;
import com.omni.finance.entity.FinSupplierInvoiceLine;
import com.omni.finance.mapper.FinApBalanceMapper;
import com.omni.finance.mapper.FinInvoiceAllocationMapper;
import com.omni.finance.mapper.FinInvoiceCorrectionMapper;
import com.omni.finance.mapper.FinInvoiceExceptionMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinMatchQuotaMapper;
import com.omni.finance.mapper.FinSupplierInvoiceLineMapper;
import com.omni.finance.mapper.FinSupplierInvoiceMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.SupplierInvoiceService;
import com.omni.finance.service.TaxInvoiceAllocation;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 供应商账单匹配与未清应付实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierInvoiceServiceImpl implements SupplierInvoiceService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999999999999.99");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinSupplierInvoiceMapper invoiceMapper;
    private final FinSupplierInvoiceLineMapper lineMapper;
    private final FinInvoiceAllocationMapper allocationMapper;
    private final FinInvoiceCorrectionMapper correctionMapper;
    private final FinInvoiceExceptionMapper exceptionMapper;
    private final FinApBalanceMapper apMapper;
    private final FinMatchQuotaMapper quotaMapper;
    private final FinLedgerMapper ledgerMapper;
    private final ProcurementInternalClient procurementClient;
    private final LedgerPostingService ledgerPostingService;
    private final ObjectMapper objectMapper;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvoiceDtos.InvoiceView create(Long tenantId, InvoiceDtos.CreateRequest request) {
        FinLedger ledger = requireLedger(tenantId);
        FinSupplierInvoice existing = invoiceMapper.selectOne(
                new LambdaQueryWrapper<FinSupplierInvoice>()
                        .eq(FinSupplierInvoice::getTenantId, tenantId)
                        .eq(FinSupplierInvoice::getLedgerId, ledger.getId())
                        .eq(FinSupplierInvoice::getRequestId, request.getRequestId())
                        .last("LIMIT 1"));
        if (existing != null) {
            if (existing.getTaxReceiptId() != null) {
                throw new BusinessException(409, "外部票据账单须沿原回执读取");
            }
            return replay(tenantId, existing, request);
        }
        ProcurementMatchDtos.MatchContext context = invoiceContext(tenantId, request.getPoId(), ledger);
        return loadView(tenantId, createInvoice(ledger, context, request, null));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void recordTaxInvoice(FinLedger ledger, TaxInvoiceAllocation allocation) {
        var context = invoiceContext(ledger.getTenantId(), allocation.orderId(), ledger);
        var receipt = allocation.receipt();
        if (!Objects.equals(context.getSupplierId(), receipt.partnerId())
                || !Objects.equals(context.getLegalEntityCode(), receipt.legalEntityCode())) {
            throw new BusinessException(409, "外部回执与采购订单的往来方或法人不一致");
        }
        Map<Long, ProcurementMatchDtos.MatchLine> linesById = new LinkedHashMap<>();
        context.getLines().forEach(line -> linesById.put(line.getPoLineId(), line));
        List<InvoiceDtos.Line> lines = allocation.lines().stream().map(receiptLine -> {
            var source = linesById.get(receiptLine.sourceLineId());
            if (source == null || source.getTaxSnapshot() == null) {
                throw new BusinessException(409, "未找到外部票据的已冻结采购行");
            }
            var line = new InvoiceDtos.Line();
            line.setPoLineId(source.getPoLineId());
            line.setQuantity(new BigDecimal(receiptLine.quantity()));
            line.setUnitPrice(new BigDecimal(source.getUnitPrice()));
            BigDecimal net = line.getQuantity().multiply(line.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
            if (net.compareTo(new BigDecimal(receiptLine.netAmount())) != 0) {
                throw new BusinessException(409, "采购行与回执未税金额不一致");
            }
            return line;
        }).toList();
        var request = new InvoiceDtos.CreateRequest();
        request.setPoId(allocation.orderId());
        request.setInvoiceNo(allocation.invoiceNo());
        request.setInvoiceDate(receipt.invoiceDate());
        request.setRequestId(allocation.actionKey());
        request.setLines(lines);
        createInvoice(ledger, context, request, allocation);
    }

    private FinSupplierInvoice createInvoice(FinLedger ledger, ProcurementMatchDtos.MatchContext context,
                                              InvoiceDtos.CreateRequest request, TaxInvoiceAllocation tax) {
        Long tenantId = ledger.getTenantId();
        if (context.getOpeningDate() != null && request.getInvoiceDate().isBefore(context.getOpeningDate())) {
            throw new BusinessException(409, "供应商账单日期早于采购订单切换日");
        }
        boolean duplicateNo = invoiceMapper.exists(new LambdaQueryWrapper<FinSupplierInvoice>()
                .eq(FinSupplierInvoice::getTenantId, tenantId)
                .eq(FinSupplierInvoice::getLedgerId, ledger.getId())
                .eq(FinSupplierInvoice::getSupplierId, context.getSupplierId())
                .eq(FinSupplierInvoice::getInvoiceNo, request.getInvoiceNo()));
        if (duplicateNo) {
            throw new BusinessException(409, "供应商发票号已存在");
        }
        MatchEvaluation evaluation = evaluate(ledger, context, request.getLines(), tax != null);
        BigDecimal total = evaluation.total();
        if (tax != null) {
            if (!evaluation.matched()) {
                throw new BusinessException(409, evaluation.detail());
            }
            total = tax.gross();
            if (total.signum() <= 0 || total.compareTo(MAX_AMOUNT) > 0) {
                throw new BusinessException(400, "外部票据含税金额超出可入账范围");
            }
        }
        FinSupplierInvoice invoice = new FinSupplierInvoice();
        invoice.setTenantId(tenantId);
        invoice.setLedgerId(ledger.getId());
        invoice.setLegalEntityCode(ledger.getLegalEntityCode());
        invoice.setInvoiceNo(request.getInvoiceNo());
        invoice.setSupplierId(context.getSupplierId());
        invoice.setPoId(context.getPoId());
        invoice.setCurrencyCode(context.getCurrencyCode());
        invoice.setInvoiceDate(request.getInvoiceDate());
        invoice.setStatus(evaluation.status());
        invoice.setTotalAmount(total);
        invoice.setRequestId(request.getRequestId());
        invoice.setSourceActionId(tax == null ? "INVOICE:" + request.getInvoiceNo() : tax.actionKey());
        invoice.setTaxReceiptId(tax == null ? null : tax.receiptId());
        invoice.setMemo(request.getMemo());
        invoice.setOriginalRequestHash(fingerprint(request));
        invoice.setMatchRevisionNo(0);
        invoice.setVersion(0);
        invoice.setDeleted(0);
        String operator = tax == null ? "invoice-matcher" : tax.operator();
        invoice.setCreateBy(operator);
        invoice.setUpdateBy(operator);
        try {
            invoiceMapper.insert(invoice);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "供应商发票号或请求已存在");
        }
        persistLines(invoice, evaluation);
        if (tax != null) {
            createPayable(ledger, invoice);
        } else if (evaluation.matched()) {
            postMatched(ledger, invoice);
        } else {
            addDifference(invoice, evaluation);
        }
        return invoice;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public InvoiceDtos.InvoiceView rematch(
            Long tenantId, Long invoiceId, Long operatorUserId, InvoiceDtos.RematchRequest request) {
        if (operatorUserId == null || operatorUserId <= 0) {
            throw new BusinessException(403, "缺少账单更正的认证操作人");
        }
        FinSupplierInvoice invoice = invoiceMapper.selectOne(new LambdaQueryWrapper<FinSupplierInvoice>()
                .eq(FinSupplierInvoice::getTenantId, tenantId)
                .eq(FinSupplierInvoice::getId, invoiceId)
                .last("FOR UPDATE"));
        if (invoice == null) {
            throw new BusinessException(404, "供应商账单不存在");
        }
        String submitted = normalizedLines(request.getLines());
        String requestHash = sha256(json(List.of(request.getVersion(), request.getApprovalRef(),
                request.getReason(), submitted)));
        FinInvoiceCorrection prior = correctionMapper.selectOne(new LambdaQueryWrapper<FinInvoiceCorrection>()
                .eq(FinInvoiceCorrection::getTenantId, tenantId)
                .eq(FinInvoiceCorrection::getInvoiceId, invoiceId)
                .eq(FinInvoiceCorrection::getRequestId, request.getRequestId())
                .last("LIMIT 1"));
        if (prior != null) {
            if (!requestHash.equals(prior.getRequestHash())) {
                throw new BusinessException(409, "相同更正动作提交了不同内容");
            }
            return loadView(tenantId, invoice);
        }
        if (!"EXCEPTION".equals(invoice.getStatus()) || invoice.getVoucherId() != null) {
            throw new BusinessException(409, "仅未入账差异可重新匹配");
        }
        if (!Objects.equals(invoice.getVersion(), request.getVersion())) {
            throw new BusinessException(409, "账单版本已变化，请刷新后确认");
        }
        FinInvoiceException difference = exceptionMapper.selectOne(new LambdaQueryWrapper<FinInvoiceException>()
                .eq(FinInvoiceException::getTenantId, tenantId)
                .eq(FinInvoiceException::getInvoiceId, invoiceId)
                .eq(FinInvoiceException::getStatus, "OPEN")
                .last("LIMIT 1"));
        if (difference == null) {
            throw new BusinessException(409, "未找到可复核的账单差异");
        }
        FinLedger ledger = requireLedger(tenantId);
        if (!Objects.equals(invoice.getLedgerId(), ledger.getId())) {
            throw new BusinessException(409, "当前账簿与原账单不一致");
        }
        ProcurementMatchDtos.MatchContext context = invoiceContext(tenantId, invoice.getPoId(), ledger);
        if (!Objects.equals(invoice.getSupplierId(), context.getSupplierId())
                || !Objects.equals(invoice.getCurrencyCode(), context.getCurrencyCode())) {
            throw new BusinessException(409, "原账单的供应商或币种已与采购来源不一致");
        }
        MatchEvaluation evaluation = evaluate(ledger, context, request.getLines(), false);
        if (invoice.getOriginalRequestHash() == null) {
            invoice.setOriginalRequestHash(fingerprint(invoice, tenantId));
        }
        invoice.setMatchRevisionNo(invoice.getMatchRevisionNo() + 1);
        invoice.setStatus(evaluation.status());
        invoice.setTotalAmount(evaluation.total());
        invoice.setUpdateBy(Long.toString(operatorUserId));
        if (invoiceMapper.updateById(invoice) != 1) {
            throw new BusinessException(409, "账单版本已变化，请刷新后确认");
        }

        FinInvoiceCorrection correction = new FinInvoiceCorrection();
        correction.setTenantId(tenantId);
        correction.setInvoiceId(invoiceId);
        correction.setMatchRevisionNo(invoice.getMatchRevisionNo());
        correction.setRequestId(request.getRequestId());
        correction.setRequestHash(requestHash);
        correction.setOperatorUserId(operatorUserId);
        correction.setApprovalRef(request.getApprovalRef());
        correction.setReason(request.getReason());
        correction.setProposedLines(submitted);
        correction.setPriorDifference(difference.getDetail());
        correction.setMatchResult(evaluation.status());
        correctionMapper.insert(correction);
        persistLines(invoice, evaluation);
        if (evaluation.matched()) {
            postMatched(ledger, invoice);
            difference.setStatus("RESOLVED");
        } else {
            difference.setDetail(evaluation.detail());
        }
        difference.setUpdateBy(Long.toString(operatorUserId));
        if (exceptionMapper.updateById(difference) != 1) {
            throw new BusinessException(409, "差异记录已变更，请刷新后核对");
        }
        return loadView(tenantId, invoice);
    }

    private ProcurementMatchDtos.MatchContext invoiceContext(Long tenantId, Long poId, FinLedger ledger) {
        ProcurementMatchDtos.MatchContext context = loadContext(tenantId, poId);
        if (!List.of("CONFIRMED", "PARTIAL_RECEIVED", "RECEIVED", "CLOSED").contains(context.getStatus())) {
            throw new BusinessException(409, "采购订单状态不允许匹配");
        }
        if (!ledger.getBaseCurrency().equals(context.getCurrencyCode())) {
            throw new BusinessException(409, "账单币种与账簿不一致");
        }
        if (context.getLegalEntityCode() != null && !context.getLegalEntityCode().equals(ledger.getLegalEntityCode())) {
            throw new BusinessException(409, "采购订单与账簿法人不一致");
        }
        return context;
    }

    private MatchEvaluation evaluate(FinLedger ledger, ProcurementMatchDtos.MatchContext context,
                                      List<InvoiceDtos.Line> requestedLines, boolean taxReceipt) {
        Long tenantId = ledger.getTenantId();
        Long ledgerId = ledger.getId();
        Map<Long, ProcurementMatchDtos.MatchLine> sourceLines = new LinkedHashMap<>();
        for (ProcurementMatchDtos.MatchLine line : context.getLines()) {
            sourceLines.put(line.getPoLineId(), line);
        }
        Map<Long, FinMatchQuota> quotas = new LinkedHashMap<>();
        List<Long> poLineIds = requestedLines.stream().map(InvoiceDtos.Line::getPoLineId)
                .filter(sourceLines::containsKey).distinct().sorted().toList();
        for (Long poLineId : poLineIds) {
            quotaMapper.insertIgnore(tenantId, ledgerId, poLineId);
            FinMatchQuota quota = quotaMapper.selectForUpdate(tenantId, ledgerId, poLineId);
            if (quota == null || quota.getDeleted() != 0) {
                throw new BusinessException(409, "采购行匹配额度不可用");
            }
            quotas.put(poLineId, quota);
        }
        if (!quotas.isEmpty()) {
            // 持有与 C-14 共用的额度锁时复读采购事实，避免使用退货前的匹配余量。
            var current = invoiceContext(tenantId, context.getPoId(), ledger);
            if (!Objects.equals(current.getSupplierId(), context.getSupplierId())) {
                throw new BusinessException(409, "原采购订单的供应商已变化");
            }
            sourceLines.clear();
            for (ProcurementMatchDtos.MatchLine line : current.getLines()) {
                if (quotas.containsKey(line.getPoLineId())) {
                    sourceLines.put(line.getPoLineId(), line);
                }
            }
        }
        List<MatchResult> results = new ArrayList<>();
        List<String> differences = new ArrayList<>();
        Map<Long, BigDecimal> requestedQuantity = new LinkedHashMap<>();
        BigDecimal total = ZERO;
        for (InvoiceDtos.Line line : requestedLines) {
            Long poLineId = line.getPoLineId();
            BigDecimal quantity = line.getQuantity().setScale(6, RoundingMode.HALF_UP);
            BigDecimal unitPrice = line.getUnitPrice().setScale(6, RoundingMode.HALF_UP);
            BigDecimal amount = quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
            total = total.add(amount);
            ProcurementMatchDtos.MatchLine source = sourceLines.get(poLineId);
            if (source == null) {
                differences.add("采购行不存在: " + poLineId);
                results.add(new MatchResult(poLineId, null, null, null, quantity, unitPrice, amount, null));
                continue;
            }
            if (source.getTaxSnapshot() != null && !taxReceipt) {
                throw new BusinessException(409, "含税采购行须沿已核对外部票据的过账入口处理");
            }
            if (unitPrice.compareTo(new BigDecimal(source.getUnitPrice())) != 0) {
                differences.add("单价不一致: 行 " + poLineId);
            }
            FinMatchQuota quota = quotas.get(poLineId);
            BigDecimal pending = source.getRequestedReturnQty() == null ? BigDecimal.ZERO
                    : new BigDecimal(source.getRequestedReturnQty());
            BigDecimal remaining = new BigDecimal(source.getInvoiceEligibleQty())
                    .subtract(pending).subtract(quota.getMatchedQty());
            BigDecimal requested = requestedQuantity.merge(poLineId, quantity, BigDecimal::add);
            if (requested.compareTo(remaining) > 0) {
                differences.add("可匹配数量不足: 行 " + poLineId);
            }
            results.add(new MatchResult(poLineId, source.getProjectId(), source.getMaterialCode(), source.getUnit(),
                    quantity, unitPrice, amount, quota));
        }
        if (total.signum() <= 0 || total.compareTo(MAX_AMOUNT) > 0) {
            throw new BusinessException(400, "账单金额超出可入账范围");
        }
        return new MatchEvaluation(results, differences, total);
    }

    private void persistLines(FinSupplierInvoice invoice, MatchEvaluation evaluation) {
        int lineNo = 1;
        for (MatchResult result : evaluation.results()) {
            FinSupplierInvoiceLine line = new FinSupplierInvoiceLine();
            line.setTenantId(invoice.getTenantId());
            line.setInvoiceId(invoice.getId());
            line.setMatchRevisionNo(invoice.getMatchRevisionNo());
            line.setLineNo(lineNo++);
            line.setPoLineId(result.poLineId());
            line.setProjectId(result.projectId());
            line.setMaterialCode(result.materialCode());
            line.setUnit(result.unit());
            line.setQuantity(result.quantity());
            line.setUnitPrice(result.unitPrice());
            line.setTotalAmount(result.amount());
            line.setMatchedQty(evaluation.matched() ? result.quantity() : BigDecimal.ZERO);
            line.setStatus(evaluation.status());
            line.setVersion(0);
            line.setDeleted(0);
            line.setCreateBy(invoice.getUpdateBy());
            line.setUpdateBy(invoice.getUpdateBy());
            lineMapper.insert(line);
            if (evaluation.matched()) {
                allocate(invoice, line, result);
            }
        }
    }

    private void allocate(FinSupplierInvoice invoice, FinSupplierInvoiceLine line, MatchResult result) {
        FinInvoiceAllocation allocation = new FinInvoiceAllocation();
        allocation.setTenantId(invoice.getTenantId());
        allocation.setInvoiceId(invoice.getId());
        allocation.setInvoiceLineId(line.getId());
        allocation.setPoLineId(result.poLineId());
        allocation.setQuantity(result.quantity());
        allocation.setAmount(result.amount());
        allocation.setVersion(0);
        allocation.setDeleted(0);
        allocation.setCreateBy(invoice.getUpdateBy());
        allocation.setUpdateBy(invoice.getUpdateBy());
        allocationMapper.insert(allocation);
        FinMatchQuota quota = result.quota();
        quota.setMatchedQty(quota.getMatchedQty().add(result.quantity()));
        quota.setMatchedAmount(quota.getMatchedAmount().add(result.amount()));
        if (quotaMapper.updateById(quota) != 1) {
            throw new BusinessException(409, "采购行匹配额度已变更");
        }
    }

    private void createPayable(FinLedger ledger, FinSupplierInvoice invoice) {
        BigDecimal total = invoice.getTotalAmount();
        FinApBalance ap = new FinApBalance();
        ap.setTenantId(invoice.getTenantId());
        ap.setLedgerId(ledger.getId());
        ap.setSupplierId(invoice.getSupplierId());
        ap.setCurrencyCode(invoice.getCurrencyCode());
        ap.setInvoiceId(invoice.getId());
        ap.setOriginalAmount(total);
        ap.setPaidAmount(ZERO);
        ap.setCreditedAmount(ZERO);
        ap.setOutstandingAmount(total);
        ap.setStatus("OPEN");
        ap.setVersion(0);
        ap.setDeleted(0);
        ap.setCreateBy(invoice.getUpdateBy());
        ap.setUpdateBy(invoice.getUpdateBy());
        apMapper.insert(ap);
    }

    private void postMatched(FinLedger ledger, FinSupplierInvoice invoice) {
        createPayable(ledger, invoice);
        BigDecimal total = invoice.getTotalAmount();
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("SUPPLIER_INVOICE");
        posting.setSourceActionId(invoice.getSourceActionId());
        posting.setPostingType("SUPPLIER_INVOICE");
        posting.setBusinessDate(invoice.getInvoiceDate());
        posting.setCurrencyCode(invoice.getCurrencyCode());
        posting.setMemo("供应商账单 " + invoice.getInvoiceNo());
        posting.setLines(List.of(
                postingLine("2202.01", total, true, invoice.getInvoiceNo()),
                postingLine("2202", total, false, invoice.getInvoiceNo())));
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(invoice.getTenantId(), posting);
        if (invoiceMapper.update(null, new LambdaUpdateWrapper<FinSupplierInvoice>()
                .eq(FinSupplierInvoice::getTenantId, invoice.getTenantId())
                .eq(FinSupplierInvoice::getId, invoice.getId())
                .isNull(FinSupplierInvoice::getVoucherId)
                .set(FinSupplierInvoice::getVoucherId, voucher.getId())) != 1) {
            throw new BusinessException(409, "账单凭证关联已变更");
        }
        invoice.setVoucherId(voucher.getId());
    }

    private void addDifference(FinSupplierInvoice invoice, MatchEvaluation evaluation) {
        FinInvoiceException difference = new FinInvoiceException();
        difference.setTenantId(invoice.getTenantId());
        difference.setInvoiceId(invoice.getId());
        difference.setStatus("OPEN");
        difference.setReason("账单匹配差异");
        difference.setDetail(evaluation.detail());
        difference.setVersion(0);
        difference.setDeleted(0);
        difference.setCreateBy(invoice.getUpdateBy());
        difference.setUpdateBy(invoice.getUpdateBy());
        exceptionMapper.insert(difference);
    }

    private ProcurementMatchDtos.MatchContext loadContext(Long tenantId, Long poId) {
        R<ProcurementMatchDtos.MatchContext> response;
        try {
            response = procurementClient.matchContext(tenantId, tenantId, poId);
        } catch (FeignException exception) {
            throw new BusinessException(503, "采购匹配服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "采购订单匹配上下文不可用");
        }
        return response.getData();
    }

    private LedgerDtos.PostingLine postingLine(
            String accountCode, BigDecimal amount, boolean debit, String invoiceNo) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(accountCode);
        if (debit) {
            line.setDebit(amount);
        } else {
            line.setCredit(amount);
        }
        line.setSourceDocumentId(invoiceNo);
        return line;
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<InvoiceDtos.InvoiceView> page(
            Long tenantId, InvoiceDtos.Query query) {
        int current = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 10
                : Math.min(query.getSize(), 100);
        LambdaQueryWrapper<FinSupplierInvoice> wrapper =
                new LambdaQueryWrapper<FinSupplierInvoice>()
                        .eq(FinSupplierInvoice::getTenantId, tenantId);
        if (query.getStatus() != null && !query.getStatus().isBlank()) {
            wrapper.eq(FinSupplierInvoice::getStatus, query.getStatus());
        }
        if (query.getPoId() != null) {
            wrapper.eq(FinSupplierInvoice::getPoId, query.getPoId());
        }
        wrapper.orderByDesc(FinSupplierInvoice::getId);
        Page<FinSupplierInvoice> page = invoiceMapper.selectPage(
                new Page<>(current, size), wrapper);
        List<InvoiceDtos.InvoiceView> records = page.getRecords().stream()
                .map(invoice -> loadView(tenantId, invoice)).toList();
        return new PageResult<>(records, page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public InvoiceDtos.InvoiceView get(Long tenantId, Long id) {
        FinSupplierInvoice invoice = requireInvoice(tenantId, id);
        return loadView(tenantId, invoice);
    }

    /** {@inheritDoc} */
    @Override
    public List<InvoiceDtos.ExceptionView> exceptions(Long tenantId) {
        return exceptionMapper.selectList(new LambdaQueryWrapper<FinInvoiceException>()
                        .eq(FinInvoiceException::getTenantId, tenantId)
                        .orderByDesc(FinInvoiceException::getId))
                .stream().map(exception -> {
                    InvoiceDtos.ExceptionView view = new InvoiceDtos.ExceptionView();
                    view.setId(exception.getId());
                    view.setInvoiceId(exception.getInvoiceId());
                    view.setStatus(exception.getStatus());
                    view.setReason(exception.getReason());
                    view.setDetail(exception.getDetail());
                    view.setCreateTime(exception.getCreateTime() == null ? null
                            : exception.getCreateTime().format(DATE_TIME));
                    return view;
                }).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<InvoiceDtos.ApView> apBalances(Long tenantId, Long supplierId) {
        LambdaQueryWrapper<FinApBalance> wrapper = new LambdaQueryWrapper<FinApBalance>()
                .eq(FinApBalance::getTenantId, tenantId);
        if (supplierId != null) {
            wrapper.eq(FinApBalance::getSupplierId, supplierId);
        }
        wrapper.orderByDesc(FinApBalance::getId);
        return apMapper.selectList(wrapper).stream().map(ap -> {
            InvoiceDtos.ApView view = new InvoiceDtos.ApView();
            view.setId(ap.getId());
            view.setInvoiceId(ap.getInvoiceId());
            view.setSupplierId(ap.getSupplierId());
            view.setCurrencyCode(ap.getCurrencyCode());
            view.setOriginalAmount(ap.getOriginalAmount().toPlainString());
            view.setPaidAmount(ap.getPaidAmount().toPlainString());
            view.setCreditedAmount(ap.getCreditedAmount().toPlainString());
            view.setOutstandingAmount(ap.getOutstandingAmount().toPlainString());
            view.setStatus(ap.getStatus());
            return view;
        }).toList();
    }

    private InvoiceDtos.InvoiceView replay(
            Long tenantId, FinSupplierInvoice invoice, InvoiceDtos.CreateRequest request) {
        String originalHash = invoice.getOriginalRequestHash() == null
                ? fingerprint(invoice, tenantId) : invoice.getOriginalRequestHash();
        if (!fingerprint(request).equals(originalHash)) {
            throw new BusinessException(409, "相同请求 ID 提交了不同内容");
        }
        return loadView(tenantId, invoice);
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

    private FinSupplierInvoice requireInvoice(Long tenantId, Long id) {
        FinSupplierInvoice invoice = invoiceMapper.selectOne(
                new LambdaQueryWrapper<FinSupplierInvoice>()
                        .eq(FinSupplierInvoice::getTenantId, tenantId)
                        .eq(FinSupplierInvoice::getId, id)
                        .last("LIMIT 1"));
        if (invoice == null) {
            throw new BusinessException(404, "供应商账单不存在");
        }
        return invoice;
    }

    private InvoiceDtos.InvoiceView loadView(
            Long tenantId, FinSupplierInvoice invoice) {
        InvoiceDtos.InvoiceView view = new InvoiceDtos.InvoiceView();
        view.setId(invoice.getId());
        view.setInvoiceNo(invoice.getInvoiceNo());
        view.setPoId(invoice.getPoId());
        view.setSupplierId(invoice.getSupplierId());
        view.setCurrencyCode(invoice.getCurrencyCode());
        view.setInvoiceDate(invoice.getInvoiceDate().format(DATE));
        view.setStatus(invoice.getStatus());
        view.setTotalAmount(invoice.getTotalAmount().toPlainString());
        view.setVoucherId(invoice.getVoucherId());
        view.setVersion(invoice.getVersion());
        view.setMatchRevisionNo(invoice.getMatchRevisionNo());
        view.setMemo(invoice.getMemo());
        view.setLines(invoiceLines(tenantId, invoice.getId(), invoice.getMatchRevisionNo())
                .stream().map(line -> {
                    InvoiceDtos.InvoiceLineView lineView = new InvoiceDtos.InvoiceLineView();
                    lineView.setLineNo(line.getLineNo());
                    lineView.setPoLineId(line.getPoLineId());
                    lineView.setProjectId(line.getProjectId());
                    lineView.setMaterialCode(line.getMaterialCode());
                    lineView.setUnit(line.getUnit());
                    lineView.setQuantity(line.getQuantity().toPlainString());
                    lineView.setUnitPrice(line.getUnitPrice().toPlainString());
                    lineView.setTotalAmount(line.getTotalAmount().toPlainString());
                    lineView.setMatchedQty(line.getMatchedQty().toPlainString());
                    lineView.setStatus(line.getStatus());
                    return lineView;
                }).toList());
        return view;
    }

    private List<FinSupplierInvoiceLine> invoiceLines(Long tenantId, Long invoiceId, Integer matchRevisionNo) {
        return lineMapper.selectList(new LambdaQueryWrapper<FinSupplierInvoiceLine>()
                .eq(FinSupplierInvoiceLine::getTenantId, tenantId)
                .eq(FinSupplierInvoiceLine::getInvoiceId, invoiceId)
                .eq(FinSupplierInvoiceLine::getMatchRevisionNo, matchRevisionNo)
                .orderByAsc(FinSupplierInvoiceLine::getLineNo));
    }

    private String fingerprint(InvoiceDtos.CreateRequest request) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(request.getPoId()).append('|')
                .append(request.getInvoiceNo()).append('|')
                .append(request.getInvoiceDate());
        for (InvoiceDtos.Line line : request.getLines()) {
            canonical.append("||").append(line.getPoLineId()).append('|')
                    .append(line.getQuantity().stripTrailingZeros().toPlainString()).append('|')
                    .append(line.getUnitPrice().stripTrailingZeros().toPlainString());
        }
        return sha256(canonical.toString());
    }

    private String fingerprint(FinSupplierInvoice invoice, Long tenantId) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(invoice.getPoId()).append('|')
                .append(invoice.getInvoiceNo()).append('|')
                .append(invoice.getInvoiceDate());
        for (FinSupplierInvoiceLine line : invoiceLines(tenantId, invoice.getId(), 0)) {
            canonical.append("||").append(line.getPoLineId()).append('|')
                    .append(line.getQuantity().stripTrailingZeros().toPlainString()).append('|')
                    .append(line.getUnitPrice().stripTrailingZeros().toPlainString());
        }
        return sha256(canonical.toString());
    }

    private String normalizedLines(List<InvoiceDtos.Line> lines) {
        List<Map<String, String>> normalized = new ArrayList<>(lines.size());
        for (InvoiceDtos.Line line : lines) {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("poLineId", line.getPoLineId().toString());
            values.put("quantity", line.getQuantity().stripTrailingZeros().toPlainString());
            values.put("unitPrice", line.getUnitPrice().stripTrailingZeros().toPlainString());
            normalized.add(values);
        }
        return json(normalized);
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("账单更正摘要无法生成", exception);
        }
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("账单摘要失败", exception);
        }
    }

    private record MatchEvaluation(List<MatchResult> results, List<String> differences, BigDecimal total) {
        boolean matched() {
            return differences.isEmpty();
        }

        String status() {
            return matched() ? "MATCHED" : "EXCEPTION";
        }

        String detail() {
            String text = String.join("、", differences);
            return text.substring(0, Math.min(text.length(), 1000));
        }
    }

    private record MatchResult(Long poLineId, Long projectId, String materialCode, String unit,
                               BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount,
                               FinMatchQuota quota) {
    }
}
