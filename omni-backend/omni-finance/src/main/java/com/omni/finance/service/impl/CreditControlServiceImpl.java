package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.MasterPartnerInternalClient;
import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinCreditInvoiceAlloc;
import com.omni.finance.entity.FinCreditLedger;
import com.omni.finance.entity.FinCreditLimitRequest;
import com.omni.finance.entity.FinCreditNote;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.entity.FinReceiptAllocation;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinCreditInvoiceAllocMapper;
import com.omni.finance.mapper.FinCreditLedgerMapper;
import com.omni.finance.mapper.FinCreditPoolMapper;
import com.omni.finance.metrics.CreditMetrics;
import com.omni.finance.security.FinanceLegalEntityScopeContext;
import com.omni.finance.security.FinanceSystemScope;
import com.omni.finance.service.CreditControlService;
import com.omni.finance.service.support.CreditPoolResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 统一信控资金池引擎实现。
 * <p>遵循 Option A 预收口径：{@code prepaid_balance} 仅作信控可用额缓冲，开票占用时扣减/冻结至
 * {@code fin_credit_invoice_alloc.prepaid_occupied}，收款核销释放时返还至 {@code prepaid_balance}，
 * 收款取消时按原 {@code RECEIPT_RELEASE} 流水精准回滚。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreditControlServiceImpl implements CreditControlService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final String BINDING = "finance-domain-out-0";
    private static final String CUSTOMER = "CUSTOMER";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinCreditPoolMapper poolMapper;
    private final FinCreditLedgerMapper ledgerMapper;
    private final FinCreditInvoiceAllocMapper allocMapper;
    private final FinArBalanceMapper balanceMapper;
    private final CreditPoolResolver poolResolver;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;
    private final CreditMetrics creditMetrics;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:manage")
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.PoolView createPool(CreditDtos.PoolCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        assertLegalEntityAuthorized(request.getLegalEntityCode());
        BigDecimal ratioL1 = request.getWarningRatioL1() == null
                ? new BigDecimal("0.8000") : request.getWarningRatioL1();
        BigDecimal ratioL2 = request.getWarningRatioL2() == null
                ? new BigDecimal("0.9500") : request.getWarningRatioL2();
        if (ratioL1.compareTo(ratioL2) > 0) {
            throw new BusinessException(400, "一级预警比例不能高于二级预警比例");
        }
        LocalDateTime now = LocalDateTime.now();
        if (request.getTempLimitExpireTime() != null && !request.getTempLimitExpireTime().isAfter(now)) {
            throw new BusinessException(400, "临时额度到期时间必须晚于当前时间");
        }
        if (nz(request.getTempLimit()).signum() > 0 && request.getTempLimitExpireTime() == null) {
            throw new BusinessException(400, "设置临时额度时必须填写到期时间");
        }
        String role = StringUtils.hasText(request.getRoleCode()) ? request.getRoleCode() : CUSTOMER;
        String currency = request.getCurrencyCode().trim().toUpperCase(Locale.ROOT);
        MasterPartnerInternalClient.Binding binding = poolResolver.binding(
                tenantId, request.getLegalEntityCode(), request.getPartnerId(), role);
        if (binding == null || !binding.isBound()) {
            throw new BusinessException(409, "CREDIT_BINDING_NOT_FOUND:" + request.getPartnerId());
        }
        CreditPoolResolver.PoolKey key = poolResolver.poolKey(
                binding, request.getLegalEntityCode(), request.getPartnerId(), currency);
        FinCreditPool existing = findPoolByKey(tenantId, key);
        if (existing != null) {
            throw new BusinessException(409, "CREDIT_POOL_EXISTS:" + existing.getPoolCode());
        }
        FinCreditPool pool = new FinCreditPool();
        pool.setTenantId(tenantId);
        pool.setPoolCode("CP-" + tenantId + "-" + key.poolScope() + "-"
                + UUID.randomUUID().toString().substring(0, 8));
        pool.setPoolScope(key.poolScope());
        pool.setLegalEntityCode(key.legalEntityCode());
        pool.setPartnerId(key.partnerId());
        pool.setPartnerGroupId(key.partnerGroupId());
        pool.setCurrencyCode(key.currencyCode());
        pool.setCreditLimit(scale(request.getCreditLimit()));
        pool.setDepositAmount(scale(request.getDepositAmount()));
        pool.setGuaranteeAmount(scale(request.getGuaranteeAmount()));
        pool.setTempLimit(scale(request.getTempLimit()));
        pool.setTempLimitExpireTime(request.getTempLimitExpireTime());
        pool.setPrepaidBalance(ZERO);
        pool.setFrozenAmount(ZERO);
        pool.setOccupiedAmount(ZERO);
        pool.setWarningRatioL1(ratioL1);
        pool.setWarningRatioL2(ratioL2);
        pool.setFrozenFlag(0);
        pool.setStatus(1);
        pool.setVersion(0);
        pool.setDeleted(0);
        try {
            poolMapper.insert(pool);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "CREDIT_POOL_EXISTS:" + key.poolScope());
        }
        return view(pool);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:list")
    public List<CreditDtos.PoolView> listPools(Long partnerId, String legalEntityCode) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return poolMapper.selectList(new LambdaQueryWrapper<FinCreditPool>()
                        .eq(FinCreditPool::getTenantId, tenantId)
                        .eq(partnerId != null, FinCreditPool::getPartnerId, partnerId)
                        .eq(StringUtils.hasText(legalEntityCode), FinCreditPool::getLegalEntityCode, legalEntityCode)
                        .orderByAsc(FinCreditPool::getId))
                .stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:list")
    public CreditDtos.PoolView getPool(Long poolId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinCreditPool pool = poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId).eq(FinCreditPool::getId, poolId).last("LIMIT 1"));
        if (pool == null) {
            throw new BusinessException(404, "信控资金池不存在");
        }
        return view(pool);
    }

    /** {@inheritDoc} */
    @Override
    public CreditDtos.PrecheckResult precheck(CreditDtos.PrecheckCommand command) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String role = StringUtils.hasText(command.getRoleCode()) ? command.getRoleCode() : CUSTOMER;
        String currency = command.getCurrencyCode().trim().toUpperCase(Locale.ROOT);
        MasterPartnerInternalClient.Binding binding = poolResolver.binding(
                tenantId, command.getLegalEntityCode(), command.getPartnerId(), role);
        if (binding == null) {
            return blocked(false, "CREDIT_BINDING_NOT_FOUND", null);
        }
        if (Integer.valueOf(1).equals(binding.getBlacklisted())) {
            return blocked(false, "PARTNER_BLACKLISTED", null);
        }
        if (StringUtils.hasText(binding.getBusinessStatus())
                && !"ACTIVE".equals(binding.getBusinessStatus())) {
            return blocked(false, "PARTNER_BUSINESS_INACTIVE", null);
        }
        if (Integer.valueOf(1).equals(binding.getIsInternal())) {
            return CreditDtos.PrecheckResult.builder().allowed(true).managed(false)
                    .reason("INTERNAL_EXEMPT").build();
        }
        if (!binding.isBound()) {
            return blocked(false, "CREDIT_BINDING_NOT_FOUND", null);
        }
        if (StringUtils.hasText(binding.getCooperationStatus())
                && !"ACTIVE".equals(binding.getCooperationStatus())) {
            return blocked(false, "PARTNER_LEGAL_ENTITY_NOT_ACTIVE", null);
        }
        CreditPoolResolver.PoolKey key = poolResolver.poolKey(
                binding, command.getLegalEntityCode(), command.getPartnerId(), currency);
        FinCreditPool pool = findPoolByKey(tenantId, key);
        if (pool == null) {
            return CreditDtos.PrecheckResult.builder().allowed(true).managed(false)
                    .reason("NO_POOL").build();
        }
        if (Integer.valueOf(1).equals(pool.getFrozenFlag())) {
            return blocked(true, "CREDIT_FROZEN", pool.getId());
        }
        BigDecimal amount = nz(command.getAmount());
        if ("PREPAID".equals(binding.getSettlementMode())) {
            BigDecimal prepaidAvailable = nz(pool.getPrepaidBalance()).subtract(nz(pool.getFrozenAmount())).max(ZERO);
            boolean allowed = prepaidAvailable.compareTo(amount) >= 0;
            return CreditDtos.PrecheckResult.builder().allowed(allowed).managed(true)
                    .reason(allowed ? "OK" : "CREDIT_PREPAID_INSUFFICIENT").poolId(pool.getId())
                    .availableAmount(prepaidAvailable.toPlainString())
                    .effectiveLimit(effectiveLimit(pool).toPlainString()).build();
        }
        BigDecimal available = available(pool);
        boolean allowed = available.compareTo(amount) >= 0;
        return CreditDtos.PrecheckResult.builder().allowed(allowed).managed(true)
                .reason(allowed ? "OK" : "CREDIT_INSUFFICIENT").poolId(pool.getId())
                .availableAmount(available.toPlainString())
                .effectiveLimit(effectiveLimit(pool).toPlainString()).build();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.FreezeResult precheckAndFreeze(CreditDtos.FreezeCommand command) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (StringUtils.hasText(command.getActionId())) {
            FinCreditLedger existing = ledgerByAction(tenantId, command.getActionId());
            if (existing != null) {
                FinCreditPool existingPool = poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                        .eq(FinCreditPool::getTenantId, tenantId)
                        .eq(FinCreditPool::getId, existing.getPoolId())
                        .last("LIMIT 1"));
                return CreditDtos.FreezeResult.builder().allowed(true).managed(true).replayed(true)
                        .reason("REPLAYED").poolId(existing.getPoolId()).ledgerId(existing.getId())
                        .actionId(command.getActionId())
                        .availableAmount(existingPool == null ? "0.00" : available(existingPool).toPlainString())
                        .frozenAmount(existingPool == null ? "0.00" : nz(existingPool.getFrozenAmount()).toPlainString())
                        .build();
            }
        }
        CreditDtos.PrecheckCommand precheckCommand = new CreditDtos.PrecheckCommand();
        precheckCommand.setPartnerId(command.getPartnerId());
        precheckCommand.setLegalEntityCode(command.getLegalEntityCode());
        precheckCommand.setCurrencyCode(command.getCurrencyCode());
        precheckCommand.setRoleCode(command.getRoleCode());
        precheckCommand.setAmount(command.getAmount());
        CreditDtos.PrecheckResult precheck = precheck(precheckCommand);
        if (!precheck.isAllowed()) {
            return CreditDtos.FreezeResult.builder().allowed(false).managed(precheck.isManaged())
                    .reason(precheck.getReason()).poolId(precheck.getPoolId())
                    .actionId(command.getActionId()).availableAmount(precheck.getAvailableAmount()).build();
        }
        if (!precheck.isManaged()) {
            return CreditDtos.FreezeResult.builder().allowed(true).managed(false)
                    .reason(precheck.getReason()).actionId(command.getActionId())
                    .replayed(false).build();
        }
        return freeze(command);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.FreezeResult freeze(CreditDtos.FreezeCommand command) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (command.getAmount() == null || command.getAmount().signum() == 0) {
            return CreditDtos.FreezeResult.builder().allowed(true).managed(true)
                    .reason("NOOP").actionId(command.getActionId()).build();
        }
        if (command.getAmount().signum() < 0) {
            CreditDtos.FreezeCommand reverse = copyCommand(command);
            reverse.setAmount(command.getAmount().negate());
            return unfreeze(reverse);
        }
        String role = StringUtils.hasText(command.getRoleCode()) ? command.getRoleCode() : CUSTOMER;
        FinCreditPool pool = poolResolver.requirePool(tenantId, command.getLegalEntityCode(),
                command.getPartnerId(), command.getCurrencyCode(), role);
        MasterPartnerInternalClient.Binding binding = poolResolver.binding(
                tenantId, command.getLegalEntityCode(), command.getPartnerId(), role);
        boolean prepaidOnly = binding != null && "PREPAID".equals(binding.getSettlementMode());
        pool = lockActivePool(tenantId, pool.getId());
        FinCreditLedger existing = ledgerByAction(tenantId, command.getActionId());
        if (existing != null) {
            return CreditDtos.FreezeResult.builder().allowed(true).managed(true).replayed(true)
                    .reason("REPLAYED").poolId(pool.getId()).ledgerId(existing.getId())
                    .actionId(command.getActionId()).availableAmount(available(pool).toPlainString())
                    .frozenAmount(nz(pool.getFrozenAmount()).toPlainString()).build();
        }
        if (Integer.valueOf(1).equals(pool.getFrozenFlag())) {
            return CreditDtos.FreezeResult.builder().allowed(false).managed(true)
                    .reason("CREDIT_FROZEN").poolId(pool.getId()).actionId(command.getActionId())
                    .availableAmount(available(pool).toPlainString()).build();
        }
        BigDecimal amount = command.getAmount();
        if (prepaidOnly) {
            BigDecimal prepaidAvailable = nz(pool.getPrepaidBalance()).subtract(nz(pool.getFrozenAmount())).max(ZERO);
            if (prepaidAvailable.compareTo(amount) < 0) {
                return CreditDtos.FreezeResult.builder().allowed(false).managed(true)
                        .reason("CREDIT_PREPAID_INSUFFICIENT").poolId(pool.getId()).actionId(command.getActionId())
                        .availableAmount(prepaidAvailable.toPlainString()).build();
            }
        } else if (available(pool).compareTo(amount) < 0) {
            return CreditDtos.FreezeResult.builder().allowed(false).managed(true)
                    .reason("CREDIT_INSUFFICIENT").poolId(pool.getId()).actionId(command.getActionId())
                    .availableAmount(available(pool).toPlainString()).build();
        }
        Map<String, String> before = snapshot(pool);
        pool.setFrozenAmount(nz(pool.getFrozenAmount()).add(amount));
        updatePool(pool);
        FinCreditLedger ledger = insertLedger(tenantId, pool, "FREEZE",
                StringUtils.hasText(command.getSourceType()) ? command.getSourceType() : "SALES_ORDER",
                command.getSourceId(), command.getSourceNo(), null, command.getActionId(), amount,
                ZERO, ZERO, amount, ZERO, before, command.getRemark());
        maybeAlert(tenantId, pool, before);
        return CreditDtos.FreezeResult.builder().allowed(true).managed(true).reason("OK")
                .poolId(pool.getId()).ledgerId(ledger.getId()).actionId(command.getActionId())
                .availableAmount(available(pool).toPlainString())
                .frozenAmount(nz(pool.getFrozenAmount()).toPlainString()).build();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.FreezeResult unfreeze(CreditDtos.FreezeCommand command) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String role = StringUtils.hasText(command.getRoleCode()) ? command.getRoleCode() : CUSTOMER;
        FinCreditPool pool;
        try {
            pool = poolResolver.requirePool(tenantId, command.getLegalEntityCode(),
                    command.getPartnerId(), command.getCurrencyCode(), role);
        } catch (BusinessException exception) {
            if (isMissingPoolOrBinding(exception)) {
                return CreditDtos.FreezeResult.builder().allowed(true).managed(false)
                        .reason("NO_POOL").actionId(command.getActionId()).build();
            }
            throw exception;
        }
        pool = lockActivePool(tenantId, pool.getId());
        FinCreditLedger existing = ledgerByAction(tenantId, command.getActionId());
        if (existing != null) {
            return CreditDtos.FreezeResult.builder().allowed(true).managed(true).replayed(true)
                    .reason("REPLAYED").poolId(pool.getId()).ledgerId(existing.getId())
                    .actionId(command.getActionId()).availableAmount(available(pool).toPlainString())
                    .frozenAmount(nz(pool.getFrozenAmount()).toPlainString()).build();
        }
        String sourceType = StringUtils.hasText(command.getSourceType()) ? command.getSourceType() : "SALES_ORDER";
        Long refOrderId = command.getOrderId() != null ? command.getOrderId()
                : (("SALES_ORDER".equals(sourceType) || "SALES_RETURN".equals(sourceType))
                ? command.getSourceId() : null);
        BigDecimal cap = nz(pool.getFrozenAmount());
        if (refOrderId != null) {
            OrderFreezeState state = computeOrderFreezeState(tenantId, pool.getId(), refOrderId);
            if (state.hasOrderLedgers()) {
                cap = cap.min(state.netFrozen().max(ZERO));
            }
        }
        BigDecimal actual = nz(command.getAmount()).min(cap);
        if (actual.signum() <= 0) {
            return CreditDtos.FreezeResult.builder().allowed(true).managed(true).reason("NOTHING_TO_UNFREEZE")
                    .poolId(pool.getId()).actionId(command.getActionId())
                    .availableAmount(available(pool).toPlainString())
                    .frozenAmount(nz(pool.getFrozenAmount()).toPlainString()).build();
        }
        Map<String, String> before = snapshot(pool);
        pool.setFrozenAmount(nz(pool.getFrozenAmount()).subtract(actual));
        updatePool(pool);
        FinCreditLedger ledger = insertLedger(tenantId, pool, "UNFREEZE",
                sourceType, refOrderId != null ? refOrderId : command.getSourceId(),
                command.getSourceNo(), null, command.getActionId(), actual,
                ZERO, ZERO, actual.negate(), ZERO, before, command.getRemark());
        return CreditDtos.FreezeResult.builder().allowed(true).managed(true).reason("OK")
                .poolId(pool.getId()).ledgerId(ledger.getId()).actionId(command.getActionId())
                .availableAmount(available(pool).toPlainString())
                .frozenAmount(nz(pool.getFrozenAmount()).toPlainString()).build();
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:recharge")
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.PoolView recharge(CreditDtos.RechargeRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinCreditPool pool = lockActivePool(tenantId, request.getPoolId());
        String actionId = "RECHARGE:" + request.getRequestNo();
        if (ledgerByAction(tenantId, actionId) != null) {
            return view(pool);
        }
        Map<String, String> before = snapshot(pool);
        pool.setPrepaidBalance(nz(pool.getPrepaidBalance()).add(request.getAmount()));
        updatePool(pool);
        insertLedger(tenantId, pool, "RECHARGE", "ADMIN", null, request.getRequestNo(), null, actionId,
                request.getAmount(), ZERO, request.getAmount(), ZERO, ZERO, before, "预收充值");
        maybeAlert(tenantId, pool, before);
        return view(pool);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:freeze-toggle")
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.PoolView toggleFrozen(Long poolId, Integer frozenFlag) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinCreditPool pool = lockActivePool(tenantId, poolId);
        Map<String, String> before = snapshot(pool);
        pool.setFrozenFlag(frozenFlag);
        updatePool(pool);
        insertLedger(tenantId, pool, "LIMIT_ADJUST", "ADMIN", null, null, null,
                "FREEZE_TOGGLE:" + poolId + ":" + UUID.randomUUID(), ZERO, ZERO, ZERO, ZERO, ZERO,
                before, "信控冻结开关:" + frozenFlag);
        return view(pool);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyApprovedAdjustment(Long tenantId, FinCreditLimitRequest request) {
        String actor = currentUsername();
        FinanceSystemScope.runAsSystem(tenantId, actor, () -> {
            FinCreditPool pool = lockActivePool(tenantId, request.getPoolId());
            String actionId = "LIMIT_REQ:" + request.getRequestNo();
            if (ledgerByAction(tenantId, actionId) != null) {
                return;
            }
            Map<String, String> before = snapshot(pool);
            BigDecimal delta;
            String actionType = "LIMIT_ADJUST";
            BigDecimal creditDelta = ZERO;
            BigDecimal prepaidDelta = ZERO;
            switch (request.getAdjustType()) {
                case "CREDIT_LIMIT" -> {
                    BigDecimal current = nz(pool.getCreditLimit());
                    BigDecimal target = resolveTarget(current, request.getDeltaAmount(), request.getTargetAmount());
                    delta = target.subtract(current);
                    pool.setCreditLimit(nonNegative(target));
                    creditDelta = delta;
                }
                case "TEMP_LIMIT" -> {
                    boolean activeTemp = pool.getTempLimitExpireTime() == null
                            || pool.getTempLimitExpireTime().isAfter(LocalDateTime.now());
                    BigDecimal current = activeTemp ? nz(pool.getTempLimit()) : ZERO;
                    BigDecimal target = resolveTarget(current, request.getDeltaAmount(), request.getTargetAmount());
                    delta = target.subtract(current);
                    pool.setTempLimit(nonNegative(target));
                    pool.setTempLimitExpireTime(request.getExpireTime());
                }
                case "DEPOSIT" -> {
                    BigDecimal current = nz(pool.getDepositAmount());
                    BigDecimal target = resolveTarget(current, request.getDeltaAmount(), request.getTargetAmount());
                    delta = target.subtract(current);
                    pool.setDepositAmount(nonNegative(target));
                }
                case "GUARANTEE" -> {
                    BigDecimal current = nz(pool.getGuaranteeAmount());
                    BigDecimal target = resolveTarget(current, request.getDeltaAmount(), request.getTargetAmount());
                    delta = target.subtract(current);
                    pool.setGuaranteeAmount(nonNegative(target));
                }
                case "RECHARGE" -> {
                    BigDecimal current = nz(pool.getPrepaidBalance());
                    BigDecimal target = resolveTarget(current, request.getDeltaAmount(), request.getTargetAmount());
                    delta = target.subtract(current);
                    pool.setPrepaidBalance(nonNegative(target));
                    prepaidDelta = delta;
                    actionType = "RECHARGE";
                }
                default -> throw new BusinessException(400, "不支持的额度调整类型");
            }
            updatePool(pool);
            insertLedger(tenantId, pool, actionType, "LIMIT_REQ", request.getId(), request.getRequestNo(), null,
                    actionId, delta.abs(), creditDelta, prepaidDelta, ZERO, ZERO, before, request.getReason());
            maybeAlert(tenantId, pool, before);
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void occupyOnInvoice(Long tenantId, FinLedger ledger, FinArInvoice invoice, Long orderId) {
        if (invoice == null || invoice.getId() == null || nz(invoice.getTotalAmount()).signum() <= 0) {
            return;
        }
        String actor = currentUsername();
        FinanceSystemScope.runAsSystem(tenantId, actor, () -> {
            FinCreditPool pool = poolResolver.findPool(tenantId, ledger.getLegalEntityCode(),
                    invoice.getPartnerId(), invoice.getCurrencyCode(), CUSTOMER);
            if (pool == null) {
                return;
            }
            MasterPartnerInternalClient.Binding binding = poolResolver.binding(
                    tenantId, ledger.getLegalEntityCode(), invoice.getPartnerId(), CUSTOMER);
            boolean prepaidOnly = binding != null && "PREPAID".equals(binding.getSettlementMode());
            pool = lockActivePool(tenantId, pool.getId());
            String actionId = "AR_OCCUPY:" + invoice.getId();
            if (ledgerByAction(tenantId, actionId) != null) {
                return;
            }
            FinCreditInvoiceAlloc existing = allocByInvoice(tenantId, invoice.getId());
            if (existing != null) {
                return;
            }
            BigDecimal amount = invoice.getTotalAmount().setScale(2, RoundingMode.HALF_UP);
            BigDecimal frozenForOrder = ZERO;
            FinCreditLedger orderFreeze = null;
            if (orderId != null && orderId > 0) {
                OrderFreezeState state = computeOrderFreezeState(tenantId, pool.getId(), orderId);
                frozenForOrder = state.netFrozen();
                orderFreeze = state.orderFreeze();
            }
            BigDecimal unfreeze = amount.min(frozenForOrder.max(ZERO)).min(nz(pool.getFrozenAmount()).max(ZERO));
            Map<String, String> before = snapshot(pool);
            pool.setFrozenAmount(nz(pool.getFrozenAmount()).subtract(unfreeze));
            BigDecimal prepaidUse = amount.min(nz(pool.getPrepaidBalance()));
            BigDecimal creditUse = amount.subtract(prepaidUse);
            if (prepaidOnly && creditUse.signum() > 0) {
                throw new BusinessException(409, "CREDIT_PREPAID_INSUFFICIENT");
            }
            BigDecimal finalAvailable = effectiveLimit(pool)
                    .add(nz(pool.getPrepaidBalance()).subtract(prepaidUse))
                    .subtract(pool.getFrozenAmount())
                    .subtract(nz(pool.getOccupiedAmount()).add(creditUse));
            if (finalAvailable.signum() < 0) {
                throw new BusinessException(409, "CREDIT_INSUFFICIENT");
            }
            pool.setPrepaidBalance(nz(pool.getPrepaidBalance()).subtract(prepaidUse));
            pool.setOccupiedAmount(nz(pool.getOccupiedAmount()).add(creditUse));
            updatePool(pool);
            FinCreditInvoiceAlloc alloc = new FinCreditInvoiceAlloc();
            alloc.setTenantId(tenantId);
            alloc.setPoolId(pool.getId());
            alloc.setInvoiceId(invoice.getId());
            alloc.setOrderId(orderId);
            alloc.setOrderFreezeLedgerId(orderFreeze == null ? null : orderFreeze.getId());
            alloc.setCreditOccupied(creditUse);
            alloc.setPrepaidOccupied(prepaidUse);
            alloc.setReversedCredit(ZERO);
            alloc.setReversedPrepaid(ZERO);
            alloc.setReleasedCredit(ZERO);
            alloc.setReleasedPrepaid(ZERO);
            alloc.setStatus("OPEN");
            alloc.setVersion(0);
            allocMapper.insert(alloc);
            insertLedger(tenantId, pool, "OCCUPY", "AR_INVOICE", invoice.getId(), invoice.getInvoiceNo(),
                    invoice.getId(), actionId, amount, ZERO, prepaidUse.negate(), unfreeze.negate(), creditUse,
                    before, "开票占用 FIFO（预收缓冲优先）");
            maybeAlert(tenantId, pool, before);
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reverseOnCreditNote(Long tenantId, FinLedger ledger, FinCreditNote creditNote,
                                    FinArBalance balance) {
        if (creditNote == null || creditNote.getId() == null || creditNote.getAmount() == null
                || creditNote.getAmount().signum() <= 0 || balance == null) {
            return;
        }
        String actor = currentUsername();
        FinanceSystemScope.runAsSystem(tenantId, actor, () -> {
            FinCreditPool resolvedPool = poolResolver.findPool(tenantId, ledger.getLegalEntityCode(),
                    balance.getPartnerId(), balance.getCurrencyCode(), CUSTOMER);
            FinCreditInvoiceAlloc allocHint = allocByInvoice(tenantId, creditNote.getInvoiceId());
            if (allocHint == null) {
                return;
            }
            Long targetPoolId = allocHint.getPoolId() != null
                    ? allocHint.getPoolId()
                    : (resolvedPool == null ? null : resolvedPool.getId());
            if (targetPoolId == null) {
                return;
            }
            FinCreditPool pool = lockPool(tenantId, targetPoolId);
            String actionId = "AR_NOTE_REVERSE:" + creditNote.getId();
            if (ledgerByAction(tenantId, actionId) != null) {
                return;
            }
            FinCreditInvoiceAlloc alloc = allocByInvoice(tenantId, creditNote.getInvoiceId());
            if (alloc == null) {
                return;
            }
            Map<String, String> before = snapshot(pool);
            BigDecimal creditRemaining = nz(alloc.getCreditOccupied())
                    .subtract(nz(alloc.getReversedCredit())).subtract(nz(alloc.getReleasedCredit()));
            BigDecimal prepaidRemaining = nz(alloc.getPrepaidOccupied())
                    .subtract(nz(alloc.getReversedPrepaid())).subtract(nz(alloc.getReleasedPrepaid()));
            BigDecimal totalRemaining = creditRemaining.add(prepaidRemaining).max(ZERO);
            if (totalRemaining.signum() <= 0) {
                return;
            }
            BigDecimal noteAmount = creditNote.getAmount().min(totalRemaining).setScale(2, RoundingMode.HALF_UP);
            BigDecimal revCredit = proportionalPart(noteAmount, creditRemaining, totalRemaining, creditRemaining);
            BigDecimal revPrepaid = noteAmount.subtract(revCredit).min(prepaidRemaining).max(ZERO);
            revCredit = noteAmount.subtract(revPrepaid).min(creditRemaining).max(ZERO);
            revPrepaid = noteAmount.subtract(revCredit).min(prepaidRemaining).max(ZERO);
            alloc.setReversedCredit(nz(alloc.getReversedCredit()).add(revCredit));
            alloc.setReversedPrepaid(nz(alloc.getReversedPrepaid()).add(revPrepaid));
            refreshAllocStatus(alloc);
            updateAlloc(alloc);
            pool.setOccupiedAmount(nz(pool.getOccupiedAmount()).subtract(revCredit).max(ZERO));
            pool.setPrepaidBalance(nz(pool.getPrepaidBalance()).add(revPrepaid));
            updatePool(pool);
            insertLedger(tenantId, pool, "CREDIT_NOTE_REVERSE", "CREDIT_NOTE", creditNote.getId(),
                    creditNote.getCreditNo(), creditNote.getInvoiceId(), actionId, noteAmount, ZERO, revPrepaid,
                    ZERO, revCredit.negate(), before, "贷项红冲按原分摊比例冲正");
            maybeAlert(tenantId, pool, before);
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void releaseOnReceipt(Long tenantId, FinLedger ledger, FinReceipt receipt,
                                 List<FinReceiptAllocation> allocations) {
        if (receipt == null || receipt.getId() == null || allocations == null || allocations.isEmpty()) {
            return;
        }
        String actor = currentUsername();
        FinanceSystemScope.runAsSystem(tenantId, actor, () -> {
            String prefix = "AR_RECEIPT_RELEASE:" + receipt.getId() + ":";
            Long released = ledgerMapper.selectCount(new LambdaQueryWrapper<FinCreditLedger>()
                    .eq(FinCreditLedger::getTenantId, tenantId)
                    .eq(FinCreditLedger::getActionType, "RECEIPT_RELEASE")
                    .likeRight(FinCreditLedger::getSourceActionId, prefix));
            if (released != null && released > 0) {
                return;
            }
            List<ReceiptTarget> targets = new ArrayList<>();
            TreeSet<Long> poolIdsToLock = new TreeSet<>();
            for (FinReceiptAllocation allocation : allocations) {
                FinArBalance balance = balanceMapper.selectById(allocation.getArBalanceId());
                if (balance == null || balance.getInvoiceId() == null) {
                    continue;
                }
                FinCreditInvoiceAlloc allocHint = allocByInvoice(tenantId, balance.getInvoiceId());
                Long poolId = allocHint != null ? allocHint.getPoolId() : null;
                if (poolId == null) {
                    FinCreditPool resolved = poolResolver.findPool(tenantId, ledger.getLegalEntityCode(),
                            balance.getPartnerId(), balance.getCurrencyCode(), CUSTOMER);
                    if (resolved == null) {
                        continue;
                    }
                    poolId = resolved.getId();
                }
                poolIdsToLock.add(poolId);
                targets.add(new ReceiptTarget(poolId, balance.getInvoiceId(), allocation.getAmount()));
            }
            if (poolIdsToLock.isEmpty()) {
                return;
            }
            Map<Long, FinCreditPool> pools = new LinkedHashMap<>();
            for (Long poolId : poolIdsToLock) {
                pools.put(poolId, lockPool(tenantId, poolId));
            }
            Map<String, FinCreditInvoiceAlloc> lockedAllocs = new LinkedHashMap<>();
            Map<String, BigDecimal[]> invoiceReleases = new LinkedHashMap<>();
            Map<String, Long> keyToPool = new LinkedHashMap<>();
            Map<String, Long> keyToInvoice = new LinkedHashMap<>();
            for (ReceiptTarget target : targets) {
                String compositeKey = target.poolId() + ":" + target.invoiceId();
                FinCreditInvoiceAlloc alloc = lockedAllocs.computeIfAbsent(
                        compositeKey, k -> allocByInvoice(tenantId, target.invoiceId()));
                if (alloc == null) {
                    continue;
                }
                BigDecimal creditRemaining = nz(alloc.getCreditOccupied())
                        .subtract(nz(alloc.getReversedCredit())).subtract(nz(alloc.getReleasedCredit()));
                BigDecimal prepaidRemaining = nz(alloc.getPrepaidOccupied())
                        .subtract(nz(alloc.getReversedPrepaid())).subtract(nz(alloc.getReleasedPrepaid()));
                BigDecimal totalRemaining = creditRemaining.add(prepaidRemaining).max(ZERO);
                if (totalRemaining.signum() <= 0) {
                    continue;
                }
                BigDecimal releaseAmount = nz(target.amount()).min(totalRemaining);
                BigDecimal relCredit = proportionalPart(releaseAmount, creditRemaining, totalRemaining, creditRemaining);
                BigDecimal relPrepaid = releaseAmount.subtract(relCredit).min(prepaidRemaining).max(ZERO);
                relCredit = releaseAmount.subtract(relPrepaid).min(creditRemaining).max(ZERO);
                relPrepaid = releaseAmount.subtract(relCredit).min(prepaidRemaining).max(ZERO);
                if (relCredit.signum() == 0 && relPrepaid.signum() == 0) {
                    continue;
                }
                alloc.setReleasedCredit(nz(alloc.getReleasedCredit()).add(relCredit));
                alloc.setReleasedPrepaid(nz(alloc.getReleasedPrepaid()).add(relPrepaid));
                refreshAllocStatus(alloc);
                updateAlloc(alloc);
                BigDecimal[] pair = invoiceReleases.computeIfAbsent(compositeKey, k -> new BigDecimal[]{ZERO, ZERO});
                pair[0] = pair[0].add(relCredit);
                pair[1] = pair[1].add(relPrepaid);
                keyToPool.put(compositeKey, target.poolId());
                keyToInvoice.put(compositeKey, target.invoiceId());
            }
            for (Map.Entry<String, BigDecimal[]> entry : invoiceReleases.entrySet()) {
                String compositeKey = entry.getKey();
                Long poolId = keyToPool.get(compositeKey);
                Long invoiceId = keyToInvoice.get(compositeKey);
                BigDecimal relCredit = entry.getValue()[0];
                BigDecimal relPrepaid = entry.getValue()[1];
                if (relCredit.signum() == 0 && relPrepaid.signum() == 0) {
                    continue;
                }
                FinCreditPool pool = pools.get(poolId);
                Map<String, String> before = snapshot(pool);
                pool.setOccupiedAmount(nz(pool.getOccupiedAmount()).subtract(relCredit).max(ZERO));
                pool.setPrepaidBalance(nz(pool.getPrepaidBalance()).add(relPrepaid));
                updatePool(pool);
                insertLedger(tenantId, pool, "RECEIPT_RELEASE", "RECEIPT", receipt.getId(),
                        receipt.getReceiptNo(), invoiceId, prefix + poolId + ":" + invoiceId,
                        relCredit.add(relPrepaid), ZERO, relPrepaid, ZERO, relCredit.negate(),
                        before, "收款核销释放占用并返还预收缓冲");
                maybeAlert(tenantId, pool, before);
            }
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rollbackOnReceiptCancel(Long tenantId, FinLedger ledger, FinReceipt receipt,
                                        List<FinReceiptAllocation> allocations) {
        if (receipt == null || receipt.getId() == null) {
            return;
        }
        String actor = currentUsername();
        FinanceSystemScope.runAsSystem(tenantId, actor, () -> {
            String rollbackPrefix = "AR_RECEIPT_ROLLBACK:" + receipt.getId() + ":";
            Long alreadyRolled = ledgerMapper.selectCount(new LambdaQueryWrapper<FinCreditLedger>()
                    .eq(FinCreditLedger::getTenantId, tenantId)
                    .eq(FinCreditLedger::getActionType, "RECEIPT_ROLLBACK")
                    .likeRight(FinCreditLedger::getSourceActionId, rollbackPrefix));
            if (alreadyRolled != null && alreadyRolled > 0) {
                return;
            }
            List<FinCreditLedger> releaseLedgers = ledgerMapper.selectList(new LambdaQueryWrapper<FinCreditLedger>()
                    .eq(FinCreditLedger::getTenantId, tenantId)
                    .eq(FinCreditLedger::getActionType, "RECEIPT_RELEASE")
                    .eq(FinCreditLedger::getSourceType, "RECEIPT")
                    .eq(FinCreditLedger::getSourceId, receipt.getId())
                    .orderByAsc(FinCreditLedger::getId));
            if (releaseLedgers.isEmpty()) {
                return;
            }
            TreeSet<Long> poolIdsToLock = new TreeSet<>();
            Map<Long, Long> ledgerToEffectivePool = new LinkedHashMap<>();
            for (FinCreditLedger releaseLedger : releaseLedgers) {
                Long effectivePoolId = releaseLedger.getPoolId();
                if (releaseLedger.getRefInvoiceId() != null) {
                    FinCreditInvoiceAlloc allocHint = allocByInvoice(tenantId, releaseLedger.getRefInvoiceId());
                    if (allocHint != null && allocHint.getPoolId() != null) {
                        effectivePoolId = allocHint.getPoolId();
                    }
                }
                poolIdsToLock.add(effectivePoolId);
                ledgerToEffectivePool.put(releaseLedger.getId(), effectivePoolId);
            }
            Map<Long, FinCreditPool> pools = new LinkedHashMap<>();
            for (Long poolId : poolIdsToLock) {
                pools.put(poolId, lockPool(tenantId, poolId));
            }
            for (FinCreditLedger releaseLedger : releaseLedgers) {
                BigDecimal relCredit = nz(releaseLedger.getOccupiedDelta()).negate().max(ZERO);
                BigDecimal relPrepaid = nz(releaseLedger.getPrepaidDelta()).max(ZERO);
                if (relCredit.signum() == 0 && relPrepaid.signum() == 0) {
                    continue;
                }
                Long effectivePoolId = ledgerToEffectivePool.get(releaseLedger.getId());
                FinCreditPool pool = pools.get(effectivePoolId);
                if (nz(pool.getPrepaidBalance()).compareTo(relPrepaid) < 0) {
                    throw new BusinessException(409, "CREDIT_PREPAID_ROLLBACK_SHORTFALL:预收余额不足以回滚收款释放");
                }
                Map<String, String> before = snapshot(pool);
                pool.setOccupiedAmount(nz(pool.getOccupiedAmount()).add(relCredit));
                pool.setPrepaidBalance(nz(pool.getPrepaidBalance()).subtract(relPrepaid));
                updatePool(pool);
                if (releaseLedger.getRefInvoiceId() != null) {
                    FinCreditInvoiceAlloc alloc = allocByInvoice(tenantId, releaseLedger.getRefInvoiceId());
                    if (alloc != null) {
                        alloc.setReleasedCredit(nz(alloc.getReleasedCredit()).subtract(relCredit).max(ZERO));
                        alloc.setReleasedPrepaid(nz(alloc.getReleasedPrepaid()).subtract(relPrepaid).max(ZERO));
                        refreshAllocStatus(alloc);
                        updateAlloc(alloc);
                    }
                }
                String keySuffix = releaseLedger.getRefInvoiceId() == null
                        ? String.valueOf(releaseLedger.getId())
                        : String.valueOf(releaseLedger.getRefInvoiceId());
                insertLedger(tenantId, pool, "RECEIPT_ROLLBACK", "RECEIPT", receipt.getId(),
                        receipt.getReceiptNo(), releaseLedger.getRefInvoiceId(),
                        rollbackPrefix + pool.getId() + ":" + keySuffix,
                        relCredit.add(relPrepaid), ZERO, relPrepaid.negate(), ZERO, relCredit,
                        before, "收款取消回滚占用与预收缓冲");
                maybeAlert(tenantId, pool, before);
            }
        });
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:reset-migrate")
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.PoolView resetInTransit(Long poolId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinCreditPool pool = lockActivePool(tenantId, poolId);
        List<FinCreditLedger> ledgers = ledgerMapper.selectList(new LambdaQueryWrapper<FinCreditLedger>()
                .eq(FinCreditLedger::getTenantId, tenantId)
                .eq(FinCreditLedger::getPoolId, poolId)
                .ne(FinCreditLedger::getActionType, "RECON_RESET"));
        BigDecimal frozenSum = ZERO;
        BigDecimal occupiedSum = ZERO;
        for (FinCreditLedger item : ledgers) {
            frozenSum = frozenSum.add(nz(item.getFrozenDelta()));
            occupiedSum = occupiedSum.add(nz(item.getOccupiedDelta()));
        }
        frozenSum = frozenSum.max(ZERO);
        occupiedSum = occupiedSum.max(ZERO);
        Map<String, String> before = snapshot(pool);
        BigDecimal frozenDiff = frozenSum.subtract(nz(pool.getFrozenAmount()));
        BigDecimal occupiedDiff = occupiedSum.subtract(nz(pool.getOccupiedAmount()));
        pool.setFrozenAmount(frozenSum);
        pool.setOccupiedAmount(occupiedSum);
        updatePool(pool);
        insertLedger(tenantId, pool, "RECON_RESET", "ADMIN", null, null, null,
                "RECON_RESET:" + poolId + ":" + UUID.randomUUID(), ZERO, ZERO, ZERO, frozenDiff, occupiedDiff,
                before, "在途冻结一键重算重置");
        maybeAlert(tenantId, pool, before);
        return view(pool);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:reset-migrate")
    @Transactional(rollbackFor = Exception.class)
    public CreditDtos.PoolView migratePool(Long sourcePoolId, Long targetPoolId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (Objects.equals(sourcePoolId, targetPoolId)) {
            throw new BusinessException(400, "源资金池与目标资金池不能相同");
        }
        Long firstId = Math.min(sourcePoolId, targetPoolId);
        Long secondId = Math.max(sourcePoolId, targetPoolId);
        FinCreditPool first = lockActivePool(tenantId, firstId);
        FinCreditPool second = lockActivePool(tenantId, secondId);
        FinCreditPool source = sourcePoolId.equals(firstId) ? first : second;
        FinCreditPool target = targetPoolId.equals(firstId) ? first : second;
        if (!source.getCurrencyCode().equals(target.getCurrencyCode())) {
            throw new BusinessException(409, "资金池币种不一致，不能迁移");
        }
        Map<String, String> sourceBefore = snapshot(source);
        Map<String, String> targetBefore = snapshot(target);
        BigDecimal srcCredit = nz(source.getCreditLimit());
        BigDecimal srcDeposit = nz(source.getDepositAmount());
        BigDecimal srcGuarantee = nz(source.getGuaranteeAmount());
        BigDecimal srcTemp = nz(source.getTempLimit());
        BigDecimal srcPrepaid = nz(source.getPrepaidBalance());
        BigDecimal srcFrozen = nz(source.getFrozenAmount());
        BigDecimal srcOccupied = nz(source.getOccupiedAmount());

        target.setCreditLimit(nz(target.getCreditLimit()).add(srcCredit));
        target.setDepositAmount(nz(target.getDepositAmount()).add(srcDeposit));
        target.setGuaranteeAmount(nz(target.getGuaranteeAmount()).add(srcGuarantee));
        target.setTempLimit(nz(target.getTempLimit()).add(srcTemp));
        if (srcTemp.signum() > 0 && source.getTempLimitExpireTime() != null) {
            if (target.getTempLimitExpireTime() == null
                    || source.getTempLimitExpireTime().isAfter(target.getTempLimitExpireTime())) {
                target.setTempLimitExpireTime(source.getTempLimitExpireTime());
            }
        }
        target.setPrepaidBalance(nz(target.getPrepaidBalance()).add(srcPrepaid));
        target.setFrozenAmount(nz(target.getFrozenAmount()).add(srcFrozen));
        target.setOccupiedAmount(nz(target.getOccupiedAmount()).add(srcOccupied));
        if (Integer.valueOf(1).equals(source.getFrozenFlag())) {
            target.setFrozenFlag(1);
        }
        BigDecimal moveTotal = srcCredit.add(srcDeposit).add(srcGuarantee).add(srcTemp)
                .add(srcPrepaid).add(srcFrozen).add(srcOccupied);
        source.setCreditLimit(ZERO);
        source.setDepositAmount(ZERO);
        source.setGuaranteeAmount(ZERO);
        source.setTempLimit(ZERO);
        source.setTempLimitExpireTime(null);
        source.setPrepaidBalance(ZERO);
        source.setFrozenAmount(ZERO);
        source.setOccupiedAmount(ZERO);
        source.setStatus(0);
        updatePool(source);
        updatePool(target);

        List<FinCreditInvoiceAlloc> openAllocs = allocMapper.selectList(
                new LambdaQueryWrapper<FinCreditInvoiceAlloc>()
                        .eq(FinCreditInvoiceAlloc::getTenantId, tenantId)
                        .eq(FinCreditInvoiceAlloc::getPoolId, sourcePoolId)
                        .in(FinCreditInvoiceAlloc::getStatus, "OPEN", "PARTIAL"));
        for (FinCreditInvoiceAlloc alloc : openAllocs) {
            alloc.setPoolId(targetPoolId);
            updateAlloc(alloc);
        }

        String actionId = "MIGRATE:" + sourcePoolId + ":" + targetPoolId + ":" + UUID.randomUUID();
        insertLedger(tenantId, source, "MIGRATE", "ADMIN", targetPoolId, target.getPoolCode(), null, actionId + ":OUT",
                moveTotal, srcCredit.negate(), srcPrepaid.negate(), srcFrozen.negate(), srcOccupied.negate(),
                sourceBefore, "资金池迁出至 " + target.getPoolCode());
        insertLedger(tenantId, target, "MIGRATE", "ADMIN", sourcePoolId, source.getPoolCode(), null, actionId + ":IN",
                moveTotal, srcCredit, srcPrepaid, srcFrozen, srcOccupied,
                targetBefore, "资金池迁入自 " + source.getPoolCode());
        return view(target);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:list")
    public List<CreditDtos.LedgerView> listLedgers(Long poolId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinCreditPool pool = poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId).eq(FinCreditPool::getId, poolId).last("LIMIT 1"));
        if (pool == null) {
            throw new BusinessException(404, "信控资金池不存在");
        }
        return ledgerMapper.selectList(new LambdaQueryWrapper<FinCreditLedger>()
                        .eq(FinCreditLedger::getTenantId, tenantId)
                        .eq(FinCreditLedger::getPoolId, poolId)
                        .orderByDesc(FinCreditLedger::getId)
                        .last("LIMIT 200"))
                .stream().map(item -> CreditDtos.LedgerView.builder()
                        .id(item.getId()).actionType(item.getActionType()).sourceType(item.getSourceType())
                        .sourceId(item.getSourceId()).sourceNo(item.getSourceNo())
                        .refInvoiceId(item.getRefInvoiceId())
                        .sourceActionId(item.getSourceActionId())
                        .amount(plain(item.getAmount())).creditDelta(plain(item.getCreditDelta()))
                        .prepaidDelta(plain(item.getPrepaidDelta())).frozenDelta(plain(item.getFrozenDelta()))
                        .occupiedDelta(plain(item.getOccupiedDelta()))
                        .beforeSnapshotJson(item.getBeforeSnapshotJson())
                        .afterSnapshotJson(item.getAfterSnapshotJson()).remark(item.getRemark())
                        .createTime(item.getCreateTime()).build())
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    public int expireTempLimits() {
        List<FinCreditPool> candidates = poolMapper.selectExpiredTempLimitPoolsAcrossTenants(LocalDateTime.now());
        int expired = 0;
        for (FinCreditPool candidate : candidates) {
            Long tenantId = candidate.getTenantId();
            try {
                boolean processed = FinanceSystemScope.runAsSystem(tenantId, "xxl-job",
                        () -> inNewTransaction(() -> expireSinglePool(tenantId, candidate.getId())));
                if (processed) {
                    expired++;
                }
            } catch (RuntimeException exception) {
                log.warn("信控临时额度到期回收单池失败: tenantId={}, poolId={}, message={}",
                        tenantId, candidate.getId(), exception.getMessage());
            }
        }
        return expired;
    }

    private boolean expireSinglePool(Long tenantId, Long poolId) {
        FinCreditPool pool = lockActivePool(tenantId, poolId);
        LocalDateTime expireTime = pool.getTempLimitExpireTime();
        if (nz(pool.getTempLimit()).signum() <= 0 || expireTime == null
                || expireTime.isAfter(LocalDateTime.now())) {
            return false;
        }
        Map<String, String> before = snapshot(pool);
        BigDecimal oldTemp = nz(pool.getTempLimit());
        BigDecimal beforeEffectiveWithTemp = nz(pool.getCreditLimit())
                .add(nz(pool.getDepositAmount()))
                .add(nz(pool.getGuaranteeAmount()))
                .add(oldTemp);
        pool.setTempLimit(ZERO);
        updatePool(pool);
        insertLedger(tenantId, pool, "TEMP_EXPIRE", "ADMIN", null, null, null,
                "TEMP_EXPIRE:" + pool.getId() + ":" + expireTime.format(DATE_TIME), oldTemp,
                ZERO, ZERO, ZERO, ZERO, before, "临时额度到期清零");
        maybeAlertWithBeforeEffective(tenantId, pool, before, beforeEffectiveWithTemp);
        return true;
    }

    private <T> T inNewTransaction(Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> action.get());
    }

    private void assertLegalEntityAuthorized(String legalEntityCode) {
        Set<String> allowed = FinanceLegalEntityScopeContext.get();
        if (allowed != null && !allowed.contains(legalEntityCode)) {
            throw new BusinessException(403, "无权访问该法人的信控资金池: " + legalEntityCode);
        }
    }

    private OrderFreezeState computeOrderFreezeState(Long tenantId, Long poolId, Long orderId) {
        List<FinCreditLedger> orderLedgers = ledgerMapper.selectList(new LambdaQueryWrapper<FinCreditLedger>()
                .eq(FinCreditLedger::getTenantId, tenantId)
                .eq(FinCreditLedger::getPoolId, poolId)
                .in(FinCreditLedger::getSourceType, "SALES_ORDER", "SALES_RETURN")
                .eq(FinCreditLedger::getSourceId, orderId)
                .in(FinCreditLedger::getActionType, "FREEZE", "UNFREEZE")
                .orderByAsc(FinCreditLedger::getId));
        BigDecimal netFrozen = ZERO;
        FinCreditLedger orderFreeze = null;
        for (FinCreditLedger item : orderLedgers) {
            netFrozen = netFrozen.add(nz(item.getFrozenDelta()));
            if ("FREEZE".equals(item.getActionType())) {
                orderFreeze = item;
            }
        }
        List<FinCreditInvoiceAlloc> orderAllocs = allocMapper.selectList(
                new LambdaQueryWrapper<FinCreditInvoiceAlloc>()
                        .eq(FinCreditInvoiceAlloc::getTenantId, tenantId)
                        .eq(FinCreditInvoiceAlloc::getPoolId, poolId)
                        .eq(FinCreditInvoiceAlloc::getOrderId, orderId));
        if (!orderAllocs.isEmpty()) {
            List<Long> invoiceIds = orderAllocs.stream()
                    .map(FinCreditInvoiceAlloc::getInvoiceId)
                    .filter(Objects::nonNull)
                    .toList();
            if (!invoiceIds.isEmpty()) {
                List<FinCreditLedger> occupyLedgers = ledgerMapper.selectList(new LambdaQueryWrapper<FinCreditLedger>()
                        .eq(FinCreditLedger::getTenantId, tenantId)
                        .eq(FinCreditLedger::getPoolId, poolId)
                        .eq(FinCreditLedger::getActionType, "OCCUPY")
                        .in(FinCreditLedger::getSourceId, invoiceIds));
                for (FinCreditLedger item : occupyLedgers) {
                    netFrozen = netFrozen.add(nz(item.getFrozenDelta()));
                }
            }
        }
        return new OrderFreezeState(!orderLedgers.isEmpty(), netFrozen, orderFreeze);
    }

    private boolean isMissingPoolOrBinding(BusinessException exception) {
        if (exception.getCode() != 409 || exception.getMessage() == null) {
            return false;
        }
        return exception.getMessage().startsWith("CREDIT_POOL_NOT_FOUND")
                || exception.getMessage().startsWith("CREDIT_BINDING_NOT_FOUND");
    }

    private FinCreditPool findPoolByKey(Long tenantId, CreditPoolResolver.PoolKey key) {
        return poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId)
                .eq(FinCreditPool::getPoolScope, key.poolScope())
                .eq(FinCreditPool::getLegalEntityCode, key.legalEntityCode())
                .eq(FinCreditPool::getPartnerId, key.partnerId())
                .eq(FinCreditPool::getPartnerGroupId, key.partnerGroupId())
                .eq(FinCreditPool::getCurrencyCode, key.currencyCode())
                .eq(FinCreditPool::getStatus, 1)
                .last("LIMIT 1"));
    }

    private FinCreditPool lockPool(Long tenantId, Long poolId) {
        FinCreditPool pool = poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId).eq(FinCreditPool::getId, poolId)
                .last("FOR UPDATE"));
        if (pool == null) {
            throw new BusinessException(404, "信控资金池不存在");
        }
        return pool;
    }

    private FinCreditPool lockActivePool(Long tenantId, Long poolId) {
        FinCreditPool pool = poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId)
                .eq(FinCreditPool::getId, poolId)
                .eq(FinCreditPool::getStatus, 1)
                .last("FOR UPDATE"));
        if (pool == null) {
            throw new BusinessException(409, "信控资金池不存在或已停用");
        }
        return pool;
    }

    private FinCreditPool updatePool(FinCreditPool pool) {
        int rows = poolMapper.updateById(pool);
        if (rows != 1) {
            throw new BusinessException(409, "信控资金池并发冲突，请重试");
        }
        return pool;
    }

    private void updateAlloc(FinCreditInvoiceAlloc alloc) {
        int rows = allocMapper.updateById(alloc);
        if (rows != 1) {
            throw new BusinessException(409, "信控发票分摊记录并发冲突，请重试");
        }
    }

    private FinCreditLedger ledgerByAction(Long tenantId, String actionId) {
        return ledgerMapper.selectOne(new LambdaQueryWrapper<FinCreditLedger>()
                .eq(FinCreditLedger::getTenantId, tenantId)
                .eq(FinCreditLedger::getSourceActionId, actionId)
                .last("LIMIT 1"));
    }

    private FinCreditInvoiceAlloc allocByInvoice(Long tenantId, Long invoiceId) {
        return allocMapper.selectOne(new LambdaQueryWrapper<FinCreditInvoiceAlloc>()
                .eq(FinCreditInvoiceAlloc::getTenantId, tenantId)
                .eq(FinCreditInvoiceAlloc::getInvoiceId, invoiceId)
                .last("LIMIT 1"));
    }

    private FinCreditLedger insertLedger(Long tenantId, FinCreditPool pool, String actionType,
                                         String sourceType, Long sourceId, String sourceNo, Long refInvoiceId,
                                         String actionId, BigDecimal amount, BigDecimal creditDelta,
                                         BigDecimal prepaidDelta, BigDecimal frozenDelta, BigDecimal occupiedDelta,
                                         Map<String, String> before, String remark) {
        FinCreditLedger ledger = new FinCreditLedger();
        ledger.setTenantId(tenantId);
        ledger.setPoolId(pool.getId());
        ledger.setPartnerId(pool.getPartnerId());
        ledger.setLegalEntityCode(pool.getLegalEntityCode());
        ledger.setActionType(actionType);
        ledger.setSourceType(sourceType);
        ledger.setSourceId(sourceId);
        ledger.setSourceNo(sourceNo);
        ledger.setRefInvoiceId(refInvoiceId);
        ledger.setSourceActionId(actionId);
        ledger.setAmount(nz(amount).setScale(2, RoundingMode.HALF_UP));
        ledger.setCreditDelta(nz(creditDelta).setScale(2, RoundingMode.HALF_UP));
        ledger.setPrepaidDelta(nz(prepaidDelta).setScale(2, RoundingMode.HALF_UP));
        ledger.setFrozenDelta(nz(frozenDelta).setScale(2, RoundingMode.HALF_UP));
        ledger.setOccupiedDelta(nz(occupiedDelta).setScale(2, RoundingMode.HALF_UP));
        ledger.setBeforeSnapshotJson(json(before));
        ledger.setAfterSnapshotJson(json(snapshot(pool)));
        ledger.setRemark(remark);
        ledger.setCreateBy(currentUsername());
        ledgerMapper.insert(ledger);
        return ledger;
    }

    private Map<String, String> snapshot(FinCreditPool pool) {
        Map<String, String> value = new LinkedHashMap<>();
        value.put("poolId", String.valueOf(pool.getId()));
        value.put("creditLimit", plain(pool.getCreditLimit()));
        value.put("depositAmount", plain(pool.getDepositAmount()));
        value.put("guaranteeAmount", plain(pool.getGuaranteeAmount()));
        value.put("tempLimit", plain(pool.getTempLimit()));
        value.put("tempLimitExpireTime", pool.getTempLimitExpireTime() == null
                ? "" : pool.getTempLimitExpireTime().format(DATE_TIME));
        value.put("prepaidBalance", plain(pool.getPrepaidBalance()));
        value.put("frozenAmount", plain(pool.getFrozenAmount()));
        value.put("occupiedAmount", plain(pool.getOccupiedAmount()));
        value.put("frozenFlag", String.valueOf(pool.getFrozenFlag()));
        value.put("warningRatioL1", plain(pool.getWarningRatioL1()));
        value.put("warningRatioL2", plain(pool.getWarningRatioL2()));
        return value;
    }

    private String json(Map<String, String> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("信控快照序列化失败", exception);
        }
    }

    private void maybeAlert(Long tenantId, FinCreditPool after, Map<String, String> before) {
        maybeAlertWithBeforeEffective(tenantId, after, before, effectiveLimitFromSnapshot(before));
    }

    private void maybeAlertWithBeforeEffective(Long tenantId, FinCreditPool after,
                                               Map<String, String> before, BigDecimal beforeEffective) {
        BigDecimal beforeUsed = new BigDecimal(before.get("frozenAmount"))
                .add(new BigDecimal(before.get("occupiedAmount")));
        BigDecimal beforePrepaid = new BigDecimal(before.get("prepaidBalance"));
        BigDecimal beforeOccupied = new BigDecimal(before.get("occupiedAmount"));
        BigDecimal beforeFrozen = new BigDecimal(before.get("frozenAmount"));
        int levelBefore = warningLevel(beforeUsed, beforeEffective, beforePrepaid, beforeOccupied, beforeFrozen,
                new BigDecimal(before.get("warningRatioL1")), new BigDecimal(before.get("warningRatioL2")));
        BigDecimal afterEffective = effectiveLimit(after);
        BigDecimal afterUsed = nz(after.getFrozenAmount()).add(nz(after.getOccupiedAmount()));
        int levelAfter = warningLevel(afterUsed, afterEffective, nz(after.getPrepaidBalance()),
                nz(after.getOccupiedAmount()), nz(after.getFrozenAmount()),
                nz(after.getWarningRatioL1()), nz(after.getWarningRatioL2()));
        if (levelAfter <= levelBefore || levelAfter <= 0) {
            return;
        }
        if (creditMetrics != null) {
            creditMetrics.alert("L" + levelAfter);
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("eventType", "finance.credit.alert.v1");
        event.put("tenantId", tenantId);
        event.put("poolId", after.getId());
        event.put("poolCode", after.getPoolCode());
        event.put("alertLevel", "L" + levelAfter);
        event.put("usageRatio", usedRatio(afterUsed, afterEffective));
        event.put("availableAmount", available(after).toPlainString());
        event.put("occurredAt", LocalDateTime.now().format(DATE_TIME));
        try {
            reliableMessageRelay.send(BINDING, event, tenantId);
        } catch (RuntimeException exception) {
            log.warn("信控预警 Outbox 写入失败: tenantId={}, poolId={}, message={}",
                    tenantId, after.getId(), exception.getMessage());
        }
    }

    private int warningLevel(BigDecimal used, BigDecimal effective, BigDecimal prepaidBalance,
                             BigDecimal occupied, BigDecimal frozen, BigDecimal ratioL1, BigDecimal ratioL2) {
        if (used.signum() <= 0) {
            return 0;
        }
        if (effective.signum() <= 0) {
            if (occupied.signum() == 0 && prepaidBalance.compareTo(frozen) >= 0) {
                return 0;
            }
            return 3;
        }
        BigDecimal ratio = used.divide(effective, 6, RoundingMode.HALF_UP);
        if (ratio.compareTo(BigDecimal.ONE) >= 0) {
            return 3;
        }
        if (ratio.compareTo(ratioL2) >= 0) {
            return 2;
        }
        if (ratio.compareTo(ratioL1) >= 0) {
            return 1;
        }
        return 0;
    }

    private String usedRatio(BigDecimal used, BigDecimal effective) {
        if (effective.signum() <= 0) {
            return used.signum() > 0 ? "1.000000" : "0.000000";
        }
        return used.divide(effective, 4, RoundingMode.HALF_UP).toPlainString();
    }

    private BigDecimal effectiveLimit(FinCreditPool pool) {
        BigDecimal effective = nz(pool.getCreditLimit()).add(nz(pool.getDepositAmount()))
                .add(nz(pool.getGuaranteeAmount()));
        if (nz(pool.getTempLimit()).signum() > 0
                && (pool.getTempLimitExpireTime() == null
                || pool.getTempLimitExpireTime().isAfter(LocalDateTime.now()))) {
            effective = effective.add(nz(pool.getTempLimit()));
        }
        return effective;
    }

    private BigDecimal effectiveLimitFromSnapshot(Map<String, String> value) {
        BigDecimal effective = new BigDecimal(value.get("creditLimit"))
                .add(new BigDecimal(value.get("depositAmount")))
                .add(new BigDecimal(value.get("guaranteeAmount")));
        BigDecimal temp = new BigDecimal(value.get("tempLimit"));
        String expire = value.get("tempLimitExpireTime");
        if (temp.signum() > 0 && (expire == null || expire.isBlank()
                || parseDateTime(expire).isAfter(LocalDateTime.now()))) {
            effective = effective.add(temp);
        }
        return effective;
    }

    private LocalDateTime parseDateTime(String text) {
        try {
            return LocalDateTime.parse(text, DATE_TIME);
        } catch (DateTimeParseException ignored) {
            return LocalDateTime.parse(text);
        }
    }

    private BigDecimal available(FinCreditPool pool) {
        return effectiveLimit(pool).add(nz(pool.getPrepaidBalance()))
                .subtract(nz(pool.getFrozenAmount())).subtract(nz(pool.getOccupiedAmount()));
    }

    private CreditDtos.PoolView view(FinCreditPool pool) {
        return CreditDtos.PoolView.builder()
                .id(pool.getId()).poolCode(pool.getPoolCode()).poolScope(pool.getPoolScope())
                .legalEntityCode(pool.getLegalEntityCode()).partnerId(pool.getPartnerId())
                .partnerGroupId(pool.getPartnerGroupId()).currencyCode(pool.getCurrencyCode())
                .creditLimit(plain(pool.getCreditLimit())).depositAmount(plain(pool.getDepositAmount()))
                .guaranteeAmount(plain(pool.getGuaranteeAmount())).tempLimit(plain(pool.getTempLimit()))
                .tempLimitExpireTime(pool.getTempLimitExpireTime())
                .prepaidBalance(plain(pool.getPrepaidBalance())).frozenAmount(plain(pool.getFrozenAmount()))
                .occupiedAmount(plain(pool.getOccupiedAmount()))
                .effectiveLimit(effectiveLimit(pool).toPlainString())
                .availableAmount(available(pool).toPlainString())
                .warningRatioL1(plain(pool.getWarningRatioL1())).warningRatioL2(plain(pool.getWarningRatioL2()))
                .frozenFlag(pool.getFrozenFlag()).status(pool.getStatus()).version(pool.getVersion()).build();
    }

    private CreditDtos.PrecheckResult blocked(boolean managed, String reason, Long poolId) {
        return CreditDtos.PrecheckResult.builder().allowed(false).managed(managed).reason(reason)
                .poolId(poolId).build();
    }

    private void refreshAllocStatus(FinCreditInvoiceAlloc alloc) {
        BigDecimal creditRemaining = nz(alloc.getCreditOccupied()).subtract(nz(alloc.getReversedCredit()))
                .subtract(nz(alloc.getReleasedCredit()));
        BigDecimal prepaidRemaining = nz(alloc.getPrepaidOccupied()).subtract(nz(alloc.getReversedPrepaid()))
                .subtract(nz(alloc.getReleasedPrepaid()));
        if (creditRemaining.signum() <= 0 && prepaidRemaining.signum() <= 0) {
            alloc.setStatus("SETTLED");
        } else if (nz(alloc.getReversedCredit()).add(nz(alloc.getReversedPrepaid()))
                .add(nz(alloc.getReleasedCredit())).add(nz(alloc.getReleasedPrepaid())).signum() > 0) {
            alloc.setStatus("PARTIAL");
        } else {
            alloc.setStatus("OPEN");
        }
    }

    private BigDecimal proportionalPart(BigDecimal amount, BigDecimal part, BigDecimal total, BigDecimal cap) {
        if (amount.signum() <= 0 || total.signum() <= 0 || part.signum() <= 0) {
            return ZERO;
        }
        return amount.multiply(part).divide(total, 2, RoundingMode.HALF_UP).min(cap).max(ZERO);
    }

    private CreditDtos.FreezeCommand copyCommand(CreditDtos.FreezeCommand command) {
        CreditDtos.FreezeCommand copy = new CreditDtos.FreezeCommand();
        copy.setPartnerId(command.getPartnerId());
        copy.setLegalEntityCode(command.getLegalEntityCode());
        copy.setCurrencyCode(command.getCurrencyCode());
        copy.setRoleCode(command.getRoleCode());
        copy.setAmount(command.getAmount());
        copy.setSourceType(command.getSourceType());
        copy.setSourceId(command.getSourceId());
        copy.setOrderId(command.getOrderId());
        copy.setSourceNo(command.getSourceNo());
        copy.setActionId(command.getActionId());
        copy.setRemark(command.getRemark());
        return copy;
    }

    private BigDecimal resolveTarget(BigDecimal current, BigDecimal delta, BigDecimal target) {
        if (target != null) {
            return target;
        }
        if (delta != null) {
            return current.add(delta);
        }
        throw new BusinessException(400, "增量与目标金额不能同时为空");
    }

    private BigDecimal nonNegative(BigDecimal value) {
        return value.signum() < 0 ? ZERO : value;
    }

    private BigDecimal scale(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private String plain(BigDecimal value) {
        return value == null ? "0.00" : value.toPlainString();
    }

    private String currentUsername() {
        try {
            ServiceRequestIdentity identity = ServiceIdentityContext.require();
            return identity.username() == null ? "system" : identity.username();
        } catch (RuntimeException exception) {
            return "system";
        }
    }

    /** 订单当前冻结状态。 */
    private record OrderFreezeState(boolean hasOrderLedgers, BigDecimal netFrozen, FinCreditLedger orderFreeze) {
    }

    /** 收款释放目标项。 */
    private record ReceiptTarget(Long poolId, Long invoiceId, BigDecimal amount) {
    }
}
