package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.client.OpeningCustomerClient;
import com.omni.finance.client.OpeningSupplierClient;
import com.omni.finance.dto.SubledgerOpeningDtos;
import com.omni.finance.entity.FinApBalance;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinOpeningBatch;
import com.omni.finance.entity.FinOpeningSubledgerItem;
import com.omni.finance.entity.FinPeriod;
import com.omni.finance.entity.FinSupplierInvoice;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.entity.FinVoucherLine;
import com.omni.finance.mapper.FinApBalanceMapper;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinArInvoiceMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinOpeningBatchMapper;
import com.omni.finance.mapper.FinOpeningSubledgerItemMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinSupplierInvoiceMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.SubledgerOpeningService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** 使用原总账控制额受理和核对未清往来；后续收付款使用现有余额。 */
@Service
@RequiredArgsConstructor
public class SubledgerOpeningServiceImpl implements SubledgerOpeningService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final String AR = "AR";
    private static final String AP = "AP";
    private static final String OPENING = "OPENING";

    private final FinLedgerMapper ledgerMapper;
    private final FinOpeningBatchMapper batchMapper;
    private final FinVoucherMapper voucherMapper;
    private final FinVoucherLineMapper voucherLineMapper;
    private final FinPeriodMapper periodMapper;
    private final FinOpeningSubledgerItemMapper itemMapper;
    private final FinArInvoiceMapper arInvoiceMapper;
    private final FinArBalanceMapper arBalanceMapper;
    private final FinSupplierInvoiceMapper apInvoiceMapper;
    private final FinApBalanceMapper apBalanceMapper;
    private final MasterFinancialAccessClient legalAccess;
    private final OpeningCustomerClient customers;
    private final OpeningSupplierClient suppliers;
    private final ObjectMapper json;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public SubledgerOpeningDtos.Receipt importOpenItems(SubledgerOpeningDtos.ImportCmd command) {
        FinLedger ledger = authorizedLedger();
        FinOpeningBatch batch = requireBatch(ledger, command.batchKey());
        FinVoucher voucher = requireVoucher(ledger, batch, true);
        // 等到凭证锁后重读批次，识别并发提交已经取得的回执。
        batch = requireBatch(ledger, command.batchKey());
        var source = source(batch, voucher);
        List<OpenItem> lines = normalize(command, voucher.getBusinessDate());
        String sha = digest(command.sourceSystem(), lines);
        if (batch.getSubledgerSha256() != null) {
            if (!sha.equals(batch.getSubledgerSha256())) {
                throw new BusinessException(409, "相同期初批次已绑定不同未清明细");
            }
            return receipt(source);
        }
        if (total(lines, AR).compareTo(source.arAmount()) != 0 || total(lines, AP).compareTo(source.apAmount()) != 0) {
            throw new BusinessException(409, "应收应付未清金额与同批总账 1122 或 2202 控制额不符");
        }
        validatePartners(ledger.getTenantId(), lines);
        FinPeriod period = periodMapper.lockByDate(ledger.getTenantId(), ledger.getId(), voucher.getVoucherDate());
        if (period == null || !period.getId().equals(voucher.getPeriodId()) || !"OPEN".equals(period.getStatus())) {
            throw new BusinessException(409, "未清往来须在原总账期初所属期间仍开放时首次导入");
        }
        var guard = ledgerMapper.lockOpeningGuard(ledger.getTenantId(), ledger.getId(), voucher.getBusinessDate());
        if (guard != null && "ACTIVE".equals(guard.status())) {
            throw new BusinessException(409, "账簿已启用，当前未清清单须按正式更正处理");
        }
        String operator = ServiceIdentityContext.require().username();
        try {
            for (OpenItem line : lines) {
                saveItem(source, command.sourceSystem(), line, operator);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "旧账来源、账单编号或内部请求键已用于其他未清项");
        }
        batch.setSubledgerSourceSystem(command.sourceSystem());
        batch.setSubledgerSha256(sha);
        int updated = batchMapper.update(null, new LambdaUpdateWrapper<FinOpeningBatch>()
                .eq(FinOpeningBatch::getTenantId, ledger.getTenantId()).eq(FinOpeningBatch::getId, batch.getId())
                .isNull(FinOpeningBatch::getSubledgerSha256)
                .set(FinOpeningBatch::getSubledgerSourceSystem, command.sourceSystem())
                .set(FinOpeningBatch::getSubledgerSha256, sha)
                .set(FinOpeningBatch::getUpdateBy, operator)
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "期初批次状态已改变，请按原键回查");
        }
        return receipt(source);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SubledgerOpeningDtos.Receipt receipt(String batchKey) {
        FinLedger ledger = authorizedLedger();
        FinOpeningBatch batch = requireBatch(ledger, batchKey);
        return receipt(source(batch, requireVoucher(ledger, batch, false)));
    }

    private FinLedger authorizedLedger() {
        var actor = ServiceIdentityContext.require();
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, actor.tenantId()).eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        legalAccess.requireScope(actor.tenantId(), actor.userId(), ledger.getLegalEntityCode());
        return ledger;
    }

    private FinOpeningBatch requireBatch(FinLedger ledger, String key) {
        FinOpeningBatch batch = batchMapper.findInLedger(ledger.getTenantId(), ledger.getId(), key);
        if (batch == null || !"IMPORTED".equals(batch.getStatus()) || batch.getVoucherId() == null) {
            throw new BusinessException(404, "当前账簿未找到已过账的总账期初批次");
        }
        return batch;
    }

    private FinVoucher requireVoucher(FinLedger ledger, FinOpeningBatch batch, boolean lock) {
        FinVoucher voucher = voucherMapper.usableOpening(ledger, batch, lock);
        if (voucher == null) {
            throw new BusinessException(409, "原凭证不可用于往来期初");
        }
        return voucher;
    }

    private Source source(FinOpeningBatch batch, FinVoucher voucher) {
        List<FinVoucherLine> controls = voucherLineMapper.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                .eq(FinVoucherLine::getTenantId, voucher.getTenantId()).eq(FinVoucherLine::getVoucherId, voucher.getId())
                .in(FinVoucherLine::getAccountCode, "1122", "2202"));
        BigDecimal ar = netDebit(controls, "1122");
        BigDecimal ap = netDebit(controls, "2202").negate();
        return new Source(batch, voucher, ar, ap);
    }

    private BigDecimal netDebit(List<FinVoucherLine> lines, String account) {
        return lines.stream().filter(line -> account.equals(line.getAccountCode()))
                .map(line -> line.getDebitAmount().subtract(line.getCreditAmount())).reduce(ZERO, BigDecimal::add);
    }

    private List<OpenItem> normalize(SubledgerOpeningDtos.ImportCmd input, LocalDate openingDate) {
        if (input.receivables().isEmpty() && input.payables().isEmpty()) {
            throw new BusinessException(400, "未清清单至少需要一条原账单");
        }
        List<OpenItem> lines = new ArrayList<>();
        addLines(lines, input.receivables(), AR, openingDate);
        addLines(lines, input.payables(), AP, openingDate);
        lines.sort(Comparator.comparing(OpenItem::side).thenComparing(OpenItem::sourceDocumentId));
        return lines;
    }

    private void addLines(List<OpenItem> target, List<SubledgerOpeningDtos.Line> lines, String side,
                          LocalDate openingDate) {
        Set<String> ids = new HashSet<>();
        for (var line : lines) {
            String docId = line.sourceDocumentId().strip();
            BigDecimal original = new BigDecimal(line.originalAmount()).setScale(2);
            BigDecimal settled = new BigDecimal(line.settledAmount()).setScale(2);
            String reference = line.settlementRef() == null ? "" : line.settlementRef().strip();
            BigDecimal remaining = original.subtract(settled);
            if (!ids.add(docId)) {
                throw new BusinessException(409, "相同未清清单包含重复的旧账原单");
            }
            if (line.invoiceDate().isAfter(openingDate) || line.dueDate().isBefore(line.invoiceDate())
                    || remaining.signum() <= 0 || (settled.signum() > 0 && reference.isBlank())) {
                throw new BusinessException(409, "旧账日期、剩余金额或已核销依据不符合期初要求");
            }
            target.add(new OpenItem(side, docId, line.invoiceNo().strip(), line.partnerId(),
                    line.invoiceDate(), line.dueDate(), original, settled, remaining, reference));
        }
    }

    private String digest(String sourceSystem, List<OpenItem> lines) {
        try {
            byte[] serialized = json.writeValueAsBytes(List.of(sourceSystem, lines));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(serialized));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("未清清单摘要生成失败", exception);
        }
    }

    private BigDecimal total(List<OpenItem> lines, String side) {
        return lines.stream().filter(line -> side.equals(line.side())).map(OpenItem::outstandingAmount)
                .reduce(ZERO, BigDecimal::add);
    }

    private void validatePartners(Long tenantId, List<OpenItem> lines) {
        try {
            for (Long id : parties(lines, AR)) {
                R<OpeningCustomerClient.Customer> result = customers.partner(tenantId, tenantId, id);
                var customer = requirePartyResponse(result, "客户不存在或不可访问");
                if (!id.equals(customer.id()) || !Integer.valueOf(1).equals(customer.status())
                        || customer.roles() == null || !customer.roles().contains("CUSTOMER")) {
                    throw new BusinessException(409, "未清应收须对应本租户启用的客户");
                }
            }
            List<Long> supplierIds = parties(lines, AP);
            if (!supplierIds.isEmpty()) {
                var result = suppliers.suppliers(tenantId, new OpeningSupplierClient.Lookup(tenantId, supplierIds));
                var actual = requirePartyResponse(result, "供应商不存在或不可访问").stream()
                        .map(OpeningSupplierClient.Supplier::id).toList();
                if (!actual.containsAll(supplierIds)) {
                    throw new BusinessException(409, "未清应付须对应本租户已有供应商");
                }
            }
        } catch (FeignException.NotFound exception) {
            throw new BusinessException(409, "往来伙伴不存在或不可访问");
        } catch (FeignException exception) {
            throw new BusinessException(503, "暂时无法核实往来伙伴，请按原批次重试");
        }
    }

    private List<Long> parties(List<OpenItem> items, String side) {
        return items.stream().filter(line -> side.equals(line.side())).map(OpenItem::partnerId).distinct().toList();
    }

    private <T> T requirePartyResponse(R<T> result, String missing) {
        if (result != null && Set.of(403, 404).contains(result.getCode())) {
            throw new BusinessException(409, missing);
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw new BusinessException(503, "暂时无法核实往来伙伴，请按原批次重试");
        }
        return result.getData();
    }

    private void saveItem(Source source, String sourceSystem, OpenItem line, String operator) {
        FinVoucher voucher = source.voucher();
        String actionId = "OPENING:" + source.batch().getId() + ":" + sourceSystem + ":" + line.sourceDocumentId();
        var row = new FinOpeningSubledgerItem();
        row.setTenantId(voucher.getTenantId());
        row.setLedgerId(voucher.getLedgerId());
        row.setOpeningBatchId(source.batch().getId());
        row.setSourceSystem(sourceSystem);
        row.setSide(line.side());
        row.setSourceDocumentId(line.sourceDocumentId());
        row.setInvoiceNo(line.invoiceNo());
        row.setPartnerId(line.partnerId());
        row.setInvoiceDate(line.invoiceDate());
        row.setDueDate(line.dueDate());
        row.setOriginalAmount(line.originalAmount());
        row.setSettledAmount(line.settledAmount());
        row.setOutstandingAmount(line.outstandingAmount());
        row.setSettlementRef(line.settlementRef());
        row.setCreateBy(operator);
        if (AR.equals(line.side())) {
            insertReceivable(voucher, row, actionId, operator);
        } else {
            insertPayable(voucher, row, actionId, operator);
        }
        itemMapper.insert(row);
    }

    private void insertReceivable(FinVoucher voucher, FinOpeningSubledgerItem row, String action, String operator) {
        var invoice = new FinArInvoice();
        invoice.setTenantId(voucher.getTenantId());
        invoice.setLedgerId(voucher.getLedgerId());
        invoice.setLegalEntityCode(voucher.getLegalEntityCode());
        invoice.setCurrencyCode(voucher.getCurrencyCode());
        invoice.setPartnerId(row.getPartnerId());
        invoice.setInvoiceNo(row.getInvoiceNo());
        invoice.setInvoiceDate(row.getInvoiceDate());
        invoice.setStatus(OPENING);
        invoice.setTotalAmount(row.getOutstandingAmount());
        invoice.setRequestId(action);
        invoice.setVoucherId(voucher.getId());
        invoice.setCreateBy(operator);
        invoice.setUpdateBy(operator);
        arInvoiceMapper.insert(invoice);

        var balance = new FinArBalance();
        balance.setTenantId(voucher.getTenantId());
        balance.setLedgerId(voucher.getLedgerId());
        balance.setCurrencyCode(voucher.getCurrencyCode());
        balance.setPartnerId(row.getPartnerId());
        balance.setInvoiceId(invoice.getId());
        balance.setOpeningDate(voucher.getBusinessDate());
        balance.setOriginalAmount(row.getOutstandingAmount());
        balance.setOutstandingAmount(row.getOutstandingAmount());
        balance.setReceivedAmount(ZERO);
        balance.setCreditedAmount(ZERO);
        balance.setStatus("OPEN");
        balance.setCreateBy(operator);
        balance.setUpdateBy(operator);
        arBalanceMapper.insert(balance);
        row.setInvoiceId(invoice.getId());
        row.setBalanceId(balance.getId());
    }

    private void insertPayable(FinVoucher voucher, FinOpeningSubledgerItem row, String action, String operator) {
        var invoice = new FinSupplierInvoice();
        invoice.setTenantId(voucher.getTenantId());
        invoice.setLedgerId(voucher.getLedgerId());
        invoice.setLegalEntityCode(voucher.getLegalEntityCode());
        invoice.setCurrencyCode(voucher.getCurrencyCode());
        invoice.setSupplierId(row.getPartnerId());
        invoice.setInvoiceNo(row.getInvoiceNo());
        invoice.setInvoiceDate(row.getInvoiceDate());
        invoice.setStatus(OPENING);
        invoice.setTotalAmount(row.getOutstandingAmount());
        invoice.setRequestId(action);
        invoice.setSourceActionId(action);
        invoice.setVoucherId(voucher.getId());
        invoice.setCreateBy(operator);
        invoice.setUpdateBy(operator);
        apInvoiceMapper.insert(invoice);

        var balance = new FinApBalance();
        balance.setTenantId(voucher.getTenantId());
        balance.setLedgerId(voucher.getLedgerId());
        balance.setCurrencyCode(voucher.getCurrencyCode());
        balance.setSupplierId(row.getPartnerId());
        balance.setInvoiceId(invoice.getId());
        balance.setOpeningDate(voucher.getBusinessDate());
        balance.setOriginalAmount(row.getOutstandingAmount());
        balance.setOutstandingAmount(row.getOutstandingAmount());
        balance.setPaidAmount(ZERO);
        balance.setCreditedAmount(ZERO);
        balance.setStatus("OPEN");
        balance.setCreateBy(operator);
        balance.setUpdateBy(operator);
        apBalanceMapper.insert(balance);
        row.setInvoiceId(invoice.getId());
        row.setBalanceId(balance.getId());
    }

    private SubledgerOpeningDtos.Receipt receipt(Source source) {
        FinOpeningBatch batch = source.batch();
        FinVoucher voucher = source.voucher();
        if (batch.getSubledgerSha256() == null) {
            return view(source, "PENDING", List.of());
        }
        List<FinOpeningSubledgerItem> rows = itemMapper.selectList(new LambdaQueryWrapper<FinOpeningSubledgerItem>()
                .eq(FinOpeningSubledgerItem::getTenantId, voucher.getTenantId())
                .eq(FinOpeningSubledgerItem::getLedgerId, voucher.getLedgerId())
                .eq(FinOpeningSubledgerItem::getOpeningBatchId, batch.getId())
                .orderByAsc(FinOpeningSubledgerItem::getSide, FinOpeningSubledgerItem::getSourceDocumentId));
        BigDecimal ar = amount(rows, AR);
        BigDecimal ap = amount(rows, AP);
        String status = !rows.isEmpty() && ar.compareTo(source.arAmount()) == 0 && ap.compareTo(source.apAmount()) == 0
                ? "MATCHED" : "BLOCKED";
        return view(source, status, rows.stream().map(row -> new SubledgerOpeningDtos.Item(row.getSide(),
                row.getSourceDocumentId(), row.getInvoiceNo(), row.getPartnerId(), row.getInvoiceDate(), row.getDueDate(),
                row.getOriginalAmount().toPlainString(), row.getSettledAmount().toPlainString(),
                row.getOutstandingAmount().toPlainString(), row.getSettlementRef(), row.getInvoiceId(),
                row.getBalanceId())).toList());
    }

    private BigDecimal amount(List<FinOpeningSubledgerItem> rows, String side) {
        return rows.stream().filter(row -> side.equals(row.getSide())).map(FinOpeningSubledgerItem::getOutstandingAmount)
                .reduce(ZERO, BigDecimal::add);
    }

    private SubledgerOpeningDtos.Receipt view(Source source, String status, List<SubledgerOpeningDtos.Item> items) {
        return new SubledgerOpeningDtos.Receipt(status, source.batch().getBatchKey(), source.voucher().getId(),
                source.voucher().getBusinessDate(), source.voucher().getCurrencyCode(), source.arAmount().toPlainString(),
                source.apAmount().toPlainString(), source.batch().getSubledgerSourceSystem(), items);
    }

    private record Source(FinOpeningBatch batch, FinVoucher voucher, BigDecimal arAmount, BigDecimal apAmount) {
    }

    private record OpenItem(String side, String sourceDocumentId, String invoiceNo, Long partnerId, LocalDate invoiceDate,
                            LocalDate dueDate, BigDecimal originalAmount, BigDecimal settledAmount,
                            BigDecimal outstandingAmount, String settlementRef) {
    }
}
