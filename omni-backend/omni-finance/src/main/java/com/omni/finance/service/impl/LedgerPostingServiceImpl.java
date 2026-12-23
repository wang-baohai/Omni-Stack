package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.finance.client.InventoryInternalClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.entity.FinClosingBatch;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPeriod;
import com.omni.finance.entity.FinPostingException;
import com.omni.finance.entity.FinRuleVersion;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.entity.FinVoucherLine;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinClosingBatchMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinPostingExceptionMapper;
import com.omni.finance.mapper.FinRuleVersionMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.LedgerPostingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import feign.FeignException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 总账过账与查询服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerPostingServiceImpl implements LedgerPostingService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final String RULE_CODE = "POSTING-RULES-v1";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinLedgerMapper ledgerMapper;
    private final FinAccountMapper accountMapper;
    private final FinPeriodMapper periodMapper;
    private final FinClosingBatchMapper closingBatchMapper;
    private final FinRuleVersionMapper ruleVersionMapper;
    private final FinVoucherMapper voucherMapper;
    private final FinVoucherLineMapper lineMapper;
    private final FinPostingExceptionMapper exceptionMapper;
    private final ObjectMapper objectMapper;
    private final com.omni.finance.service.FinancePostingResultPublisher postingResultPublisher;
    private final InventoryInternalClient inventories;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LedgerDtos.VoucherView post(Long tenantId, LedgerDtos.PostingRequest request) {
        if ("PERIOD_CLOSE".equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "期间结转凭证须由关账事务生成");
        }
        if (STOCKTAKE_PENDING.equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "盘点首证须由原确认事件和待处理子账事务生成");
        }
        if (STOCKTAKE_RESOLUTION.equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "盘点次证须由已批准的重分类事务生成");
        }
        if (MANUFACTURING_OPERATION.equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "工序成本须由受控制造过账入口生成");
        }
        if (PAYROLL_PAYMENT.equalsIgnoreCase(request.getPostingType())
                || PAYROLL_PAYMENT.equalsIgnoreCase(request.getSourceDomain())) {
            throw new BusinessException(409, "工资付款须由原批次完成审批和出纳确认");
        }
        if (TAX_RECEIPT.equalsIgnoreCase(request.getSourceDomain())
                || TAX_PURCHASE_INVOICE.equalsIgnoreCase(request.getPostingType())
                || TAX_SALES_INVOICE.equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "外部票据须沿已核对回执与应收应付子账过账");
        }
        if (SUPPLIER_CREDIT_SETTLEMENT.equalsIgnoreCase(request.getSourceDomain())
                || SUPPLIER_REFUND.equalsIgnoreCase(request.getPostingType())
                || SUPPLIER_OFFSET.equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "供应商贷项结算须沿已确认退款或应付抵扣入账");
        }
        return post(tenantId, request, null, RULE_CODE, null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postOpening(Long tenantId, LedgerDtos.PostingRequest request) {
        if (!"OPENING".equals(request.getSourceDomain()) || !"OPENING_BALANCE".equals(request.getPostingType())) {
            throw new BusinessException(409, "缺少有效的总账期初批次来源");
        }
        return post(tenantId, request, null, RULE_CODE, null, PostingPath.OPENING);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postStocktakePending(Long tenantId, LedgerDtos.PostingRequest request, int versionNo) {
        if (!STOCKTAKE_PENDING.equals(request.getPostingType()) || !"STOCKTAKE".equals(request.getSourceDomain())) {
            throw new BusinessException(409, "盘点第一阶段来源无效");
        }
        return post(tenantId, request, null, STOCKTAKE_RULE, versionNo);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postStocktakeResolution(Long tenantId, LedgerDtos.PostingRequest request, int versionNo) {
        if (!STOCKTAKE_RESOLUTION.equals(request.getPostingType()) || !"STOCKTAKE".equals(request.getSourceDomain())) {
            throw new BusinessException(409, "盘点重分类来源无效");
        }
        return post(tenantId, request, null, STOCKTAKE_RESOLUTION_RULE, versionNo);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postManufacturingOperation(Long tenantId, LedgerDtos.PostingRequest request, int versionNo) {
        if (!MANUFACTURING_OPERATION.equals(request.getPostingType()) || !"MANUFACTURING".equals(request.getSourceDomain())) {
            throw new BusinessException(409, "工序成本过账来源无效");
        }
        return post(tenantId, request, null, MANUFACTURING_OPERATION_RULE, versionNo);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postPayrollPayment(Long tenantId, LedgerDtos.PostingRequest request) {
        if (!PAYROLL_PAYMENT.equals(request.getPostingType()) || !PAYROLL_PAYMENT.equals(request.getSourceDomain())) {
            throw new BusinessException(409, "工资付款来源无效");
        }
        return post(tenantId, request, null, PAYROLL_PAYMENT_RULE, null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postTaxInvoice(Long tenantId, LedgerDtos.PostingRequest request, int versionNo) {
        boolean taxInvoice = TAX_PURCHASE_INVOICE.equals(request.getPostingType())
                || TAX_SALES_INVOICE.equals(request.getPostingType());
        if (!TAX_RECEIPT.equals(request.getSourceDomain()) || !taxInvoice) {
            throw new BusinessException(409, "含税往来凭证来源或类型无效");
        }
        return post(tenantId, request, null, TAX_INVOICE_RULE, versionNo);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postPurchaseReturnCredit(Long tenantId, LedgerDtos.PostingRequest request,
                                                            int versionNo) {
        if (!"PROCUREMENT_RETURN".equals(request.getSourceDomain()) || !"PURCHASE_RETURN".equals(request.getPostingType())) {
            throw new BusinessException(409, "采购红字贷项须关联已确认的库存退货动作");
        }
        return post(tenantId, request, null, TAX_INVOICE_RULE, versionNo);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postSupplierCreditSettlement(Long tenantId, LedgerDtos.PostingRequest request) {
        if (!SUPPLIER_CREDIT_SETTLEMENT.equals(request.getSourceDomain())
                || !(SUPPLIER_REFUND.equals(request.getPostingType()) || SUPPLIER_OFFSET.equals(request.getPostingType()))) {
            throw new BusinessException(409, "供应商贷项结算凭证的来源或类型无效");
        }
        return post(tenantId, request, null, RULE_CODE, null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LedgerDtos.VoucherView postPeriodClose(
            Long tenantId, Long closingBatchId, LedgerDtos.PostingRequest request) {
        if (closingBatchId == null || !"PERIOD_CLOSE".equals(request.getPostingType())
                || !"PERIOD_CLOSE".equals(request.getSourceDomain())) {
            throw new BusinessException(409, "缺少有效关账批次或结转来源");
        }
        return post(tenantId, request, closingBatchId, RULE_CODE, null);
    }

    private LedgerDtos.VoucherView post(Long tenantId, LedgerDtos.PostingRequest request, Long closingBatchId,
                                        String ruleCode, Integer versionNo) {
        return post(tenantId, request, closingBatchId, ruleCode, versionNo, PostingPath.NORMAL);
    }

    private LedgerDtos.VoucherView post(Long tenantId, LedgerDtos.PostingRequest request, Long closingBatchId,
                                        String ruleCode, Integer versionNo, PostingPath path) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, request.getLedgerCode())
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new LedgerPostingRejection(LedgerPostingRejection.Reason.LEDGER_UNAVAILABLE,
                    404, "账簿不存在或已停用");
        }
        if (!ledger.getLegalEntityCode().equals(request.getLegalEntityCode())) {
            throw new BusinessException(403, "法人不在账簿范围");
        }
        LocalDate businessDate = request.getBusinessDate();
        FinPeriod period = periodMapper.lockByDate(tenantId, ledger.getId(), businessDate);
        if (period == null || !(closingBatchId == null ? "OPEN" : "CLOSING").equals(period.getStatus())) {
            throw new LedgerPostingRejection(LedgerPostingRejection.Reason.PERIOD_LOCKED,
                    409, "会计期间未开放或已锁定");
        }
        if (closingBatchId != null) {
            FinClosingBatch batch = closingBatchMapper.selectOne(new LambdaQueryWrapper<FinClosingBatch>()
                    .eq(FinClosingBatch::getTenantId, tenantId)
                    .eq(FinClosingBatch::getLedgerId, ledger.getId())
                    .eq(FinClosingBatch::getPeriodId, period.getId())
                    .eq(FinClosingBatch::getId, closingBatchId)
                    .eq(FinClosingBatch::getStatus, "CHECKING")
                    .eq(FinClosingBatch::getBatchKey, request.getSourceActionId())
                    .last("FOR UPDATE"));
            if (batch == null || !period.getEndDate().equals(businessDate)) {
                throw new BusinessException(409, "关账批次或结转日期不匹配");
            }
        }
        FinRuleVersion rule = ruleVersionMapper.selectOne(new LambdaQueryWrapper<FinRuleVersion>()
                .eq(FinRuleVersion::getTenantId, tenantId)
                .eq(FinRuleVersion::getLedgerId, ledger.getId())
                .eq(FinRuleVersion::getRuleCode, ruleCode)
                .eq(versionNo != null, FinRuleVersion::getVersionNo, versionNo)
                .eq(FinRuleVersion::getStatus, "ACTIVE")
                .le(FinRuleVersion::getEffectiveFrom, businessDate)
                .orderByDesc(FinRuleVersion::getVersionNo)
                .last("LIMIT 1"));
        if (rule == null) {
            throw new LedgerPostingRejection(LedgerPostingRejection.Reason.POSTING_RULE_UNAVAILABLE,
                    409, "没有生效的过账规则版本");
        }
        List<PreparedLine> prepared = prepareLines(tenantId, ledger.getId(), request.getLines());
        BigDecimal totalDebit = prepared.stream().map(PreparedLine::debit)
                .reduce(ZERO, BigDecimal::add);
        BigDecimal totalCredit = prepared.stream().map(PreparedLine::credit)
                .reduce(ZERO, BigDecimal::add);
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new BusinessException(400, "借贷不平衡");
        }
        if (totalDebit.signum() <= 0) {
            throw new BusinessException(400, "凭证金额必须大于零");
        }
        String fingerprint = fingerprint(request, prepared);
        FinVoucher existing = voucherMapper.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getSourceDomain, request.getSourceDomain())
                .eq(FinVoucher::getSourceActionId, request.getSourceActionId())
                .eq(FinVoucher::getPostingType, request.getPostingType())
                .last("FOR UPDATE"));
        if (existing != null) {
            return replay(tenantId, existing, fingerprint);
        }
        requireCutoverAllowsPosting(ledger, request, path);
        FinVoucher voucher = new FinVoucher();
        voucher.setTenantId(tenantId);
        voucher.setLedgerId(ledger.getId());
        voucher.setLegalEntityCode(ledger.getLegalEntityCode());
        voucher.setPeriodId(period.getId());
        voucher.setPeriodCode(period.getPeriodCode());
        voucher.setVoucherNo("TMP-" + UUID.randomUUID());
        voucher.setVoucherDate(businessDate);
        voucher.setBusinessDate(businessDate);
        voucher.setSourceDomain(request.getSourceDomain());
        voucher.setSourceActionId(request.getSourceActionId());
        voucher.setPostingType(request.getPostingType());
        voucher.setRuleVersion(rule.getRuleCode() + ":v" + rule.getVersionNo());
        voucher.setCurrencyCode(ledger.getBaseCurrency());
        voucher.setTotalDebit(totalDebit);
        voucher.setTotalCredit(totalCredit);
        voucher.setStatus("POSTED");
        voucher.setMemo(request.getMemo());
        voucher.setVersion(0);
        voucher.setDeleted(0);
        voucher.setCreateBy("posting");
        voucher.setUpdateBy("posting");
        try {
            voucherMapper.insert(voucher);
        } catch (DuplicateKeyException exception) {
            FinVoucher concurrent = voucherMapper.selectOne(new LambdaQueryWrapper<FinVoucher>()
                    .eq(FinVoucher::getTenantId, tenantId)
                    .eq(FinVoucher::getLedgerId, ledger.getId())
                    .eq(FinVoucher::getSourceDomain, request.getSourceDomain())
                    .eq(FinVoucher::getSourceActionId, request.getSourceActionId())
                    .eq(FinVoucher::getPostingType, request.getPostingType())
                    .last("FOR UPDATE"));
            if (concurrent == null) {
                throw exception;
            }
            return replay(tenantId, concurrent, fingerprint);
        }
        String voucherNo = "FV-" + tenantId + "-" + voucher.getId();
        voucherMapper.update(null, new LambdaUpdateWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getId, voucher.getId())
                .set(FinVoucher::getVoucherNo, voucherNo));
        voucher.setVoucherNo(voucherNo);
        List<FinVoucherLine> lines = insertLines(tenantId, voucher.getId(), prepared);
        postingResultPublisher.posted(tenantId, request.getSourceDomain(),
                request.getSourceActionId(), request.getPostingType(),
                voucher.getId(), voucher.getPeriodCode());
        return toView(voucher, lines);
    }

    private void requireCutoverAllowsPosting(FinLedger ledger, LedgerDtos.PostingRequest request, PostingPath path) {
        var guard = ledgerMapper.lockOpeningGuard(ledger.getTenantId(), ledger.getId(), request.getBusinessDate());
        if (guard == null) {
            return;
        }
        if ("FROZEN".equals(guard.status())) {
            if (path == PostingPath.NORMAL || !guard.openingDate().equals(request.getBusinessDate())) {
                throw new LedgerPostingRejection(LedgerPostingRejection.Reason.PERIOD_LOCKED, 423,
                        "账簿期初切换尚未启用，正常过账已冻结");
            }
        } else if (path != PostingPath.NORMAL || "OPENING_BALANCE".equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "账簿期初已启用，请使用开放期的正式更正流程");
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LedgerDtos.VoucherView reverse(
            Long tenantId, Long voucherId, LedgerDtos.ReverseRequest request) {
        FinVoucher original = requireVoucher(tenantId, voucherId);
        PostingPath path = PostingPath.NORMAL;
        if ("OPENING".equals(original.getSourceDomain()) && "OPENING_BALANCE".equals(original.getPostingType())) {
            original = voucherMapper.lockOpeningVoucher(tenantId, voucherId);
            if (original == null) {
                throw new BusinessException(404, "原凭证不存在");
            }
            if (voucherMapper.lockOpeningSubledger(tenantId, original.getLedgerId(), voucherId) != null) {
                throw new BusinessException(409, "期初凭证已关联未清明细，请连同子账按批准口径更正");
            }
            if (voucherMapper.lockOpeningFixedAssets(tenantId, original.getLedgerId(), voucherId) != null) {
                throw new BusinessException(409, "期初凭证已关联固定资产，请连同资产子账按批准口径更正");
            }
            path = openingCorrection(tenantId, original);
        }
        if (STOCKTAKE_PENDING.equals(original.getPostingType()) || STOCKTAKE_RESOLUTION.equals(original.getPostingType())) {
            throw new BusinessException(409, "盘点首证须走盘点差异处置，保持待处理子账与凭证一致");
        }
        if (MANUFACTURING_OPERATION.equals(original.getPostingType())) {
            throw new BusinessException(409, "请按工单成本差异核对后处理工序凭证");
        }
        if (TAX_RECEIPT.equals(original.getSourceDomain())) {
            throw new BusinessException(409, "外部票据凭证应通过已核对红字票据更正");
        }
        if ("PURCHASE_RETURN".equals(original.getPostingType())
                && original.getRuleVersion().startsWith(TAX_INVOICE_RULE + ":")) {
            throw new BusinessException(409, "采购红字凭证须沿原贷项处理，保持应付子账一致");
        }
        if (SUPPLIER_CREDIT_SETTLEMENT.equals(original.getSourceDomain())) {
            throw new BusinessException(409, "供应商贷项结算凭证须与原回单或应付核销一并核对");
        }
        if ("AP_INVOICE_MATCH".equals(original.getPostingType())) {
            ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>().eq(FinLedger::getTenantId, tenantId)
                    .eq(FinLedger::getId, original.getLedgerId()).last("FOR UPDATE"));
            if (voucherMapper.lockSupplierOffset(tenantId, original.getLedgerId(), voucherId) != null) {
                throw new BusinessException(409, "目标应付已用于供应商贷项抵扣，请沿原结算核对后处理");
            }
        }
        if (PAYROLL_PAYMENT.equals(original.getPostingType()) || ("PAYROLL".equals(original.getPostingType())
                && voucherMapper.countPayrollAccrualWithApprovedNet(tenantId, original.getId()) > 0)) {
            throw new BusinessException(409, "工资批次凭证须按其批准的薪资和付款事实更正");
        }
        if ("REVERSED".equals(original.getStatus())) {
            throw new BusinessException(409, "凭证已冲销");
        }
        FinLedger ledger = ledgerMapper.selectById(original.getLedgerId());
        if (ledger == null) {
            throw new BusinessException(409, "原凭证账簿不存在");
        }
        List<FinVoucherLine> originalLines = loadLines(tenantId, voucherId);
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(original.getLegalEntityCode());
        posting.setSourceDomain(original.getSourceDomain());
        posting.setSourceActionId(request.getActionId());
        posting.setPostingType("REVERSAL");
        LocalDate reversalDate = path == PostingPath.OPENING_CORRECTION
                ? original.getBusinessDate()
                : (request.getBusinessDate() != null ? request.getBusinessDate() : LocalDate.now());
        posting.setBusinessDate(reversalDate);
        posting.setCurrencyCode(original.getCurrencyCode());
        posting.setMemo(request.getReason());
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        for (FinVoucherLine line : originalLines) {
            LedgerDtos.PostingLine reversed = new LedgerDtos.PostingLine();
            reversed.setAccountCode(line.getAccountCode());
            reversed.setDebit(line.getCreditAmount());
            reversed.setCredit(line.getDebitAmount());
            reversed.setCurrencyCode(line.getCurrencyCode());
            reversed.setExchangeRate(line.getExchangeRate());
            reversed.setForeignAmount(line.getForeignAmount());
            reversed.setSourceDocumentId(line.getSourceDocumentId());
            reversed.setSourceLineId(line.getSourceLineId());
            reversed.setMemo(line.getMemo());
            lines.add(reversed);
        }
        posting.setLines(lines);
        LedgerDtos.VoucherView result = path == PostingPath.NORMAL ? post(tenantId, posting)
                : post(tenantId, posting, null, RULE_CODE, null, path);
        voucherMapper.update(null, new LambdaUpdateWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getId, result.getId())
                .set(FinVoucher::getReversalOf, voucherId));
        voucherMapper.update(null, new LambdaUpdateWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getId, voucherId)
                .eq(FinVoucher::getStatus, "POSTED")
                .set(FinVoucher::getStatus, "REVERSED")
                .setSql("version = version + 1"));
        return result;
    }

    private PostingPath openingCorrection(Long tenantId, FinVoucher original) {
        LocalDate date = original.getBusinessDate();
        periodMapper.lockByDate(tenantId, original.getLedgerId(), date);
        var guard = ledgerMapper.lockOpeningGuard(tenantId, original.getLedgerId(), date);
        if (guard == null) {
            return PostingPath.NORMAL;
        }
        if (!"FROZEN".equals(guard.status()) || !guard.openingDate().equals(date)) {
            throw new BusinessException(409, "已启用的账簿期初须走开放期正式更正");
        }
        try {
            var response = inventories.openingReceipt(tenantId, tenantId, original.getSourceActionId());
            if (response == null || response.getCode() != 200) {
                throw new BusinessException(503, "暂时无法核对库存期初关联，请按原凭证回查");
            }
            if (response.getData() != null) {
                throw new BusinessException(409, "期初凭证已关联库存，请按批准口径连同库存子账核对");
            }
        } catch (FeignException exception) {
            throw new BusinessException(503, "暂时无法核对库存期初关联，请按原凭证回查");
        }
        return PostingPath.OPENING_CORRECTION;
    }

    private enum PostingPath { NORMAL, OPENING, OPENING_CORRECTION }

    /** {@inheritDoc} */
    @Override
    public PageResult<LedgerDtos.VoucherView> page(
            Long tenantId, LedgerDtos.VoucherQuery query) {
        int current = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 10
                : Math.min(query.getSize(), 100);
        LambdaQueryWrapper<FinVoucher> wrapper = new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId);
        if (query.getPeriodCode() != null && !query.getPeriodCode().isBlank()) {
            wrapper.eq(FinVoucher::getPeriodCode, query.getPeriodCode());
        }
        if (query.getSourceDomain() != null && !query.getSourceDomain().isBlank()) {
            wrapper.eq(FinVoucher::getSourceDomain, query.getSourceDomain());
        }
        if (query.getStatus() != null && !query.getStatus().isBlank()) {
            wrapper.eq(FinVoucher::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(FinVoucher::getId);
        Page<FinVoucher> page = voucherMapper.selectPage(new Page<>(current, size), wrapper);
        List<LedgerDtos.VoucherView> records = page.getRecords().stream()
                .map(voucher -> toView(voucher, List.of())).toList();
        return new PageResult<>(records, page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public LedgerDtos.VoucherView get(Long tenantId, Long id) {
        FinVoucher voucher = requireVoucher(tenantId, id);
        return toView(voucher, loadLines(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    public FinVoucher findBySource(Long tenantId, LedgerDtos.SourceQuery query) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, query.getLedgerCode())
                .last("LIMIT 1"));
        if (ledger == null) {
            return null;
        }
        return voucherMapper.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getSourceDomain, query.getSourceDomain())
                .eq(FinVoucher::getSourceActionId, query.getSourceActionId())
                .eq(FinVoucher::getPostingType, query.getPostingType())
                .last("LIMIT 1"));
    }

    /** {@inheritDoc} */
    @Override
    public List<LedgerDtos.ExceptionView> exceptions(Long tenantId, String status) {
        LambdaQueryWrapper<FinPostingException> wrapper =
                new LambdaQueryWrapper<FinPostingException>()
                        .eq(FinPostingException::getTenantId, tenantId);
        if (status != null && !status.isBlank()) {
            wrapper.eq(FinPostingException::getStatus, status);
        }
        wrapper.orderByDesc(FinPostingException::getId);
        return exceptionMapper.selectList(wrapper).stream().map(entity -> {
            LedgerDtos.ExceptionView view = new LedgerDtos.ExceptionView();
            view.setId(entity.getId());
            view.setLedgerId(entity.getLedgerId());
            view.setInboxEventId(entity.getInboxEventId());
            view.setSourceDomain(entity.getSourceDomain());
            view.setSourceActionId(entity.getSourceActionId());
            view.setPostingType(entity.getPostingType());
            view.setStatus(entity.getStatus());
            view.setFailureCode(entity.getFailureCode());
            view.setFailureMessage(entity.getFailureMessage());
            view.setRetryCount(entity.getRetryCount());
            view.setResolvedVoucherId(entity.getResolvedVoucherId());
            view.setCreateTime(entity.getCreateTime() == null ? null
                    : entity.getCreateTime().format(DATE_TIME));
            return view;
        }).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LedgerDtos.VoucherView retryException(Long tenantId, Long exceptionId) {
        FinPostingException exception = exceptionMapper.selectOne(
                new LambdaQueryWrapper<FinPostingException>()
                        .eq(FinPostingException::getTenantId, tenantId)
                        .eq(FinPostingException::getId, exceptionId)
                        .last("LIMIT 1"));
        if (exception == null) {
            throw new BusinessException(404, "过账异常不存在");
        }
        if ("RESOLVED".equals(exception.getStatus())
                && exception.getResolvedVoucherId() != null) {
            return get(tenantId, exception.getResolvedVoucherId());
        }
        if (exception.getInboxEventId() != null) {
            throw new BusinessException(409, "库存过账异常必须从原始收件重放");
        }
        if (exception.getPayloadJson() == null || exception.getPayloadJson().isBlank()) {
            throw new BusinessException(409, "异常缺少可重放载荷");
        }
        LedgerDtos.PostingRequest request;
        try {
            request = objectMapper.readValue(
                    exception.getPayloadJson(), LedgerDtos.PostingRequest.class);
        } catch (Exception parseException) {
            throw new BusinessException(409, "异常载荷无法解析");
        }
        LedgerDtos.VoucherView voucher = post(tenantId, request);
        exceptionMapper.update(null, new LambdaUpdateWrapper<FinPostingException>()
                .eq(FinPostingException::getTenantId, tenantId)
                .eq(FinPostingException::getId, exceptionId)
                .set(FinPostingException::getStatus, "RESOLVED")
                .set(FinPostingException::getResolvedVoucherId, voucher.getId())
                .setSql("retry_count = retry_count + 1, version = version + 1"));
        return voucher;
    }

    private List<PreparedLine> prepareLines(
            Long tenantId, Long ledgerId, List<LedgerDtos.PostingLine> lines) {
        Map<String, FinAccount> accounts = new LinkedHashMap<>();
        List<String> codes = lines.stream().map(LedgerDtos.PostingLine::getAccountCode)
                .distinct().toList();
        for (FinAccount account : accountMapper.selectList(
                new LambdaQueryWrapper<FinAccount>()
                        .eq(FinAccount::getTenantId, tenantId)
                        .eq(FinAccount::getLedgerId, ledgerId)
                        .in(FinAccount::getAccountCode, codes)
                        .eq(FinAccount::getStatus, 1))) {
            accounts.put(account.getAccountCode(), account);
        }
        List<PreparedLine> result = new ArrayList<>();
        for (LedgerDtos.PostingLine line : lines) {
            FinAccount account = accounts.get(line.getAccountCode());
            if (account == null) {
                throw new LedgerPostingRejection(LedgerPostingRejection.Reason.ACCOUNT_UNAVAILABLE,
                        400, "科目不存在或已停用: " + line.getAccountCode());
            }
            BigDecimal debit = scale(line.getDebit());
            BigDecimal credit = scale(line.getCredit());
            if (debit.signum() < 0 || credit.signum() < 0) {
                throw new BusinessException(400, "分录金额不能为负");
            }
            if (debit.signum() > 0 && credit.signum() > 0) {
                throw new BusinessException(400, "单行分录不能同时有借贷金额");
            }
            if (debit.signum() == 0 && credit.signum() == 0) {
                throw new BusinessException(400, "分录金额不能为零");
            }
            result.add(new PreparedLine(account.getAccountCode(), account.getAccountName(),
                    debit, credit, line.getCurrencyCode(), line.getExchangeRate(),
                    line.getForeignAmount(), line.getSourceDocumentId(), line.getSourceLineId(),
                    line.getMemo()));
        }
        return result;
    }

    private List<FinVoucherLine> insertLines(
            Long tenantId, Long voucherId, List<PreparedLine> prepared) {
        List<FinVoucherLine> result = new ArrayList<>();
        int lineNo = 1;
        for (PreparedLine source : prepared) {
            FinVoucherLine line = new FinVoucherLine();
            line.setTenantId(tenantId);
            line.setVoucherId(voucherId);
            line.setLineNo(lineNo++);
            line.setAccountCode(source.accountCode());
            line.setAccountName(source.accountName());
            line.setCurrencyCode(source.currencyCode());
            line.setExchangeRate(source.exchangeRate());
            line.setForeignAmount(source.foreignAmount());
            line.setDebitAmount(source.debit());
            line.setCreditAmount(source.credit());
            line.setSourceDocumentId(source.sourceDocumentId());
            line.setSourceLineId(source.sourceLineId());
            line.setMemo(source.memo());
            line.setVersion(0);
            line.setDeleted(0);
            line.setCreateBy("posting");
            line.setUpdateBy("posting");
            lineMapper.insert(line);
            result.add(line);
        }
        return result;
    }

    private LedgerDtos.VoucherView replay(
            Long tenantId, FinVoucher existing, String fingerprint) {
        List<FinVoucherLine> lines = loadLines(tenantId, existing.getId());
        if (!fingerprint.equals(fingerprint(existing, lines))) {
            throw new BusinessException(409, "相同来源键提交了不同业务内容");
        }
        return toView(existing, lines);
    }

    private FinVoucher requireVoucher(Long tenantId, Long id) {
        FinVoucher voucher = voucherMapper.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getId, id)
                .last("LIMIT 1"));
        if (voucher == null) {
            throw new BusinessException(404, "凭证不存在");
        }
        return voucher;
    }

    private List<FinVoucherLine> loadLines(Long tenantId, Long voucherId) {
        return lineMapper.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                .eq(FinVoucherLine::getTenantId, tenantId)
                .eq(FinVoucherLine::getVoucherId, voucherId)
                .orderByAsc(FinVoucherLine::getLineNo));
    }

    private LedgerDtos.VoucherView toView(FinVoucher voucher, List<FinVoucherLine> lines) {
        LedgerDtos.VoucherView view = new LedgerDtos.VoucherView();
        view.setId(voucher.getId());
        view.setVoucherNo(voucher.getVoucherNo());
        view.setLegalEntityCode(voucher.getLegalEntityCode());
        view.setPeriodCode(voucher.getPeriodCode());
        view.setVoucherDate(voucher.getVoucherDate() == null ? null
                : voucher.getVoucherDate().format(DATE));
        view.setBusinessDate(voucher.getBusinessDate() == null ? null
                : voucher.getBusinessDate().format(DATE));
        view.setSourceDomain(voucher.getSourceDomain());
        view.setSourceActionId(voucher.getSourceActionId());
        view.setPostingType(voucher.getPostingType());
        view.setRuleVersion(voucher.getRuleVersion());
        view.setCurrencyCode(voucher.getCurrencyCode());
        view.setTotalDebit(voucher.getTotalDebit().toPlainString());
        view.setTotalCredit(voucher.getTotalCredit().toPlainString());
        view.setStatus(voucher.getStatus());
        view.setReversalOf(voucher.getReversalOf());
        view.setMemo(voucher.getMemo());
        view.setLines(lines.stream().map(line -> {
            LedgerDtos.VoucherLineView lineView = new LedgerDtos.VoucherLineView();
            lineView.setLineNo(line.getLineNo());
            lineView.setAccountCode(line.getAccountCode());
            lineView.setAccountName(line.getAccountName());
            lineView.setDebit(line.getDebitAmount().toPlainString());
            lineView.setCredit(line.getCreditAmount().toPlainString());
            lineView.setSourceDocumentId(line.getSourceDocumentId());
            lineView.setSourceLineId(line.getSourceLineId());
            lineView.setMemo(line.getMemo());
            return lineView;
        }).toList());
        return view;
    }

    private String fingerprint(
            LedgerDtos.PostingRequest request, List<PreparedLine> lines) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(request.getLedgerCode()).append('|')
                .append(request.getLegalEntityCode()).append('|')
                .append(request.getSourceDomain()).append('|')
                .append(request.getSourceActionId()).append('|')
                .append(request.getPostingType()).append('|')
                .append(request.getCurrencyCode()).append('|')
                .append(request.getBusinessDate());
        for (PreparedLine line : lines) {
            canonical.append("||")
                    .append(line.accountCode()).append('|')
                    .append(line.debit().toPlainString()).append('|')
                    .append(line.credit().toPlainString()).append('|')
                    .append(Objects.toString(line.sourceDocumentId(), "")).append('|')
                    .append(Objects.toString(line.sourceLineId(), ""));
        }
        return sha256(canonical.toString());
    }

    private String fingerprint(FinVoucher voucher, List<FinVoucherLine> lines) {
        StringBuilder canonical = new StringBuilder();
        FinLedger ledger = ledgerMapper.selectById(voucher.getLedgerId());
        canonical.append(ledger == null ? "" : ledger.getLedgerCode()).append('|')
                .append(voucher.getLegalEntityCode()).append('|')
                .append(voucher.getSourceDomain()).append('|')
                .append(voucher.getSourceActionId()).append('|')
                .append(voucher.getPostingType()).append('|')
                .append(voucher.getCurrencyCode()).append('|')
                .append(voucher.getBusinessDate());
        for (FinVoucherLine line : lines) {
            canonical.append("||")
                    .append(line.getAccountCode()).append('|')
                    .append(line.getDebitAmount().toPlainString()).append('|')
                    .append(line.getCreditAmount().toPlainString()).append('|')
                    .append(Objects.toString(line.getSourceDocumentId(), "")).append('|')
                    .append(Objects.toString(line.getSourceLineId(), ""));
        }
        return sha256(canonical.toString());
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("凭证摘要失败", exception);
        }
    }

    private BigDecimal scale(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private record PreparedLine(String accountCode, String accountName,
                                BigDecimal debit, BigDecimal credit,
                                String currencyCode, BigDecimal exchangeRate,
                                BigDecimal foreignAmount,
                                String sourceDocumentId, String sourceLineId, String memo) {
    }
}
