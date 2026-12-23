package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.MasterPartnerInternalClient;
import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinCreditInvoiceAlloc;
import com.omni.finance.entity.FinCreditLedger;
import com.omni.finance.entity.FinCreditNote;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.entity.FinReceiptAllocation;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinCreditInvoiceAllocMapper;
import com.omni.finance.mapper.FinCreditLedgerMapper;
import com.omni.finance.mapper.FinCreditPoolMapper;
import com.omni.finance.service.support.CreditPoolResolver;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 信控资金池引擎单元测试：预检、冻结/解冻、FIFO 占用、红冲、Option A 核销与取消回滚、预警与乐观锁冲突。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CreditControlEngineUnitTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        for (Class<?> entity : List.of(FinCreditPool.class, FinCreditLedger.class, FinCreditInvoiceAlloc.class,
                FinArBalance.class, FinArInvoice.class, FinCreditNote.class, FinReceipt.class,
                FinReceiptAllocation.class)) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                    new MybatisConfiguration(), "credit-engine-test");
            assistant.setCurrentNamespace("com.omni.finance.credit." + entity.getSimpleName());
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Mock private FinCreditPoolMapper poolMapper;
    @Mock private FinCreditLedgerMapper ledgerMapper;
    @Mock private FinCreditInvoiceAllocMapper allocMapper;
    @Mock private FinArBalanceMapper balanceMapper;
    @Mock private CreditPoolResolver poolResolver;
    @Mock private ReliableMessageRelay reliableMessageRelay;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private CreditControlServiceImpl service;

    /** 初始化租户身份与默认绑定路由。 */
    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "tester"));
        MasterPartnerInternalClient.Binding binding = binding();
        when(poolResolver.binding(any(), any(), any(), any())).thenReturn(binding);
        when(poolResolver.poolKey(any(), any(), any(), any()))
                .thenReturn(new CreditPoolResolver.PoolKey("ENTITY_SINGLE", "LE-PILOT-01", 2L, 0L, "CNY"));
        when(poolMapper.updateById(any(FinCreditPool.class))).thenReturn(1);
        when(allocMapper.updateById(any(FinCreditInvoiceAlloc.class))).thenReturn(1);
    }

    /** 清理上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 可用额度不足时预检必须拒绝且不标记信控冻结。 */
    @Test
    void precheckShouldRejectWhenAvailableInsufficient() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("0.00"),
                new BigDecimal("0.00"), new BigDecimal("0.00"));
        when(poolMapper.selectOne(any())).thenReturn(pool);

        CreditDtos.PrecheckResult result = service.precheck(precheck("120.00"));

        assertThat(result.isAllowed()).isFalse();
        assertThat(result.getReason()).isEqualTo("CREDIT_INSUFFICIENT");
        assertThat(result.getAvailableAmount()).isEqualTo("100.00");
    }

    /** 预检并冻结命中既有 actionId 时必须直接幂等重放，不受当前余额归零影响。 */
    @Test
    void precheckAndFreezeShouldReplayBeforePrecheck() {
        FinCreditPool pool = pool(new BigDecimal("0.00"), new BigDecimal("0.00"),
                new BigDecimal("0.00"), new BigDecimal("90.00"));
        FinCreditLedger existing = new FinCreditLedger();
        existing.setId(88L);
        existing.setPoolId(5L);
        when(ledgerMapper.selectOne(any())).thenReturn(existing);
        when(poolMapper.selectOne(any())).thenReturn(pool);

        CreditDtos.FreezeResult result = service.precheckAndFreeze(freeze("SO_FREEZE:1:req"));

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.isReplayed()).isTrue();
        assertThat(result.getLedgerId()).isEqualTo(88L);
        verify(poolResolver, never()).binding(any(), any(), any(), any());
    }

    /** 重复冻结命令按 sourceActionId 幂等重放，不重复变更余额。 */
    @Test
    void freezeShouldReplayByIdempotencyKey() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("0.00"),
                new BigDecimal("0.00"), new BigDecimal("0.00"));
        when(poolResolver.requirePool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        FinCreditLedger existing = new FinCreditLedger();
        existing.setId(88L);
        when(ledgerMapper.selectOne(any())).thenReturn(existing);

        CreditDtos.FreezeResult result = service.freeze(freeze("SO_FREEZE:1:req"));

        assertThat(result.isReplayed()).isTrue();
        assertThat(result.getLedgerId()).isEqualTo(88L);
        verify(poolMapper, never()).updateById(any(FinCreditPool.class));
        verify(ledgerMapper, never()).insert(any(FinCreditLedger.class));
    }

    /** PREPAID 结算模式下冻结必须受限于 prepaidBalance - frozenAmount，不能透支 creditLimit。 */
    @Test
    void freezeShouldEnforcePrepaidModeCap() {
        MasterPartnerInternalClient.Binding prepaidBinding = binding();
        prepaidBinding.setSettlementMode("PREPAID");
        when(poolResolver.binding(any(), any(), any(), any())).thenReturn(prepaidBinding);
        FinCreditPool pool = pool(new BigDecimal("500.00"), new BigDecimal("100.00"),
                new BigDecimal("0.00"), new BigDecimal("30.00"));
        when(poolResolver.requirePool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectOne(any())).thenReturn(null);

        CreditDtos.FreezeResult result = service.freeze(freeze("SO_FREEZE:PREPAID:1"));

        assertThat(result.isAllowed()).isFalse();
        assertThat(result.getReason()).isEqualTo("CREDIT_PREPAID_INSUFFICIENT");
        assertThat(result.getAvailableAmount()).isEqualTo("70.00");
        verify(poolMapper, never()).updateById(any(FinCreditPool.class));
    }

    /** 冻结净额并触发 L1 预警 Outbox（时间格式 yyyy-MM-dd HH:mm:ss）。 */
    @Test
    void freezeShouldWriteLedgerAndRaiseAlert() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("0.00"),
                new BigDecimal("0.00"), new BigDecimal("0.00"));
        when(poolResolver.requirePool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectOne(any())).thenReturn(null);

        CreditDtos.FreezeResult result = service.freeze(freeze("SO_FREEZE:1:req"));

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.getFrozenAmount()).isEqualTo("90.00");
        verify(ledgerMapper).insert(any(FinCreditLedger.class));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Map<String, Object>> captor = ArgumentCaptor.forClass(java.util.Map.class);
        verify(reliableMessageRelay).send(eq("finance-domain-out-0"), captor.capture(), eq(1L));
        assertThat(captor.getValue().get("eventType")).isEqualTo("finance.credit.alert.v1");
        assertThat(captor.getValue().get("alertLevel")).isEqualTo("L1");
        assertThat(String.valueOf(captor.getValue().get("occurredAt")))
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
    }

    /** 乐观锁更新返回 0 行时必须抛出 409 冲突。 */
    @Test
    void updatePoolShouldThrow409OnOptimisticLockConflict() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("0.00"),
                new BigDecimal("0.00"), new BigDecimal("0.00"));
        when(poolResolver.requirePool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectOne(any())).thenReturn(null);
        when(poolMapper.updateById(any(FinCreditPool.class))).thenReturn(0);

        assertThatThrownBy(() -> service.freeze(freeze("SO_FREEZE:LOCK:1")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo(409);
    }

    /** 部分与全额解冻应按可用余额上限释放冻结。 */
    @Test
    void unfreezeShouldReleaseFrozenAmount() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("0.00"),
                new BigDecimal("0.00"), new BigDecimal("100.00"));
        when(poolResolver.requirePool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectOne(any())).thenReturn(null);
        CreditDtos.FreezeCommand command = freeze("SO_UNFREEZE:1:req");
        command.setAmount(new BigDecimal("40.00"));

        CreditDtos.FreezeResult result = service.unfreeze(command);

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.getFrozenAmount()).isEqualTo("60.00");
        verify(ledgerMapper).insert(any(FinCreditLedger.class));
    }

    /** 开票占用优先消耗预收缓冲，不足部分占用授信额度并释放订单冻结。 */
    @Test
    void occupyOnInvoiceShouldUsePrepaidFirstThenCredit() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("50.00"),
                new BigDecimal("0.00"), new BigDecimal("60.00"));
        when(poolResolver.findPool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectOne(any())).thenReturn(null);
        when(allocMapper.selectOne(any())).thenReturn(null);
        FinCreditLedger freezeLedger = new FinCreditLedger();
        freezeLedger.setId(55L);
        freezeLedger.setActionType("FREEZE");
        freezeLedger.setFrozenDelta(new BigDecimal("60.00"));
        when(ledgerMapper.selectList(any())).thenReturn(List.of(freezeLedger));
        when(allocMapper.selectList(any())).thenReturn(List.of());
        FinArInvoice invoice = new FinArInvoice();
        invoice.setId(100L);
        invoice.setInvoiceNo("INV-1");
        invoice.setPartnerId(2L);
        invoice.setLegalEntityCode("LE-PILOT-01");
        invoice.setCurrencyCode("CNY");
        invoice.setTotalAmount(new BigDecimal("60.00"));

        service.occupyOnInvoice(1L, ledger(), invoice, 9L);

        ArgumentCaptor<FinCreditInvoiceAlloc> allocCaptor = ArgumentCaptor.forClass(FinCreditInvoiceAlloc.class);
        verify(allocMapper).insert(allocCaptor.capture());
        assertThat(allocCaptor.getValue().getPrepaidOccupied()).isEqualByComparingTo("50.00");
        assertThat(allocCaptor.getValue().getCreditOccupied()).isEqualByComparingTo("10.00");
        ArgumentCaptor<FinCreditPool> poolCaptor = ArgumentCaptor.forClass(FinCreditPool.class);
        verify(poolMapper).updateById(poolCaptor.capture());
        assertThat(poolCaptor.getValue().getFrozenAmount()).isEqualByComparingTo("0.00");
        assertThat(poolCaptor.getValue().getPrepaidBalance()).isEqualByComparingTo("0.00");
        assertThat(poolCaptor.getValue().getOccupiedAmount()).isEqualByComparingTo("10.00");
        ArgumentCaptor<FinCreditLedger> ledgerCaptor = ArgumentCaptor.forClass(FinCreditLedger.class);
        verify(ledgerMapper).insert(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getRefInvoiceId()).isEqualTo(100L);
    }

    /** 贷项红冲按原分摊比例精准冲正预收与授信占用，且 creditDelta 保持 0。 */
    @Test
    void reverseOnCreditNoteShouldReverseProportionallyWithZeroCreditDelta() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("50.00"),
                new BigDecimal("10.00"), new BigDecimal("0.00"));
        when(poolResolver.findPool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectOne(any())).thenReturn(null);
        FinCreditInvoiceAlloc alloc = openAlloc();
        when(allocMapper.selectOne(any())).thenReturn(alloc);
        FinCreditNote note = new FinCreditNote();
        note.setId(200L);
        note.setInvoiceId(100L);
        note.setCreditNo("CN-1");
        note.setAmount(new BigDecimal("30.00"));
        FinArBalance balance = balance();

        service.reverseOnCreditNote(1L, ledger(), note, balance);

        assertThat(alloc.getReversedCredit()).isEqualByComparingTo("5.00");
        assertThat(alloc.getReversedPrepaid()).isEqualByComparingTo("25.00");
        assertThat(alloc.getStatus()).isEqualTo("PARTIAL");
        ArgumentCaptor<FinCreditPool> poolCaptor = ArgumentCaptor.forClass(FinCreditPool.class);
        verify(poolMapper).updateById(poolCaptor.capture());
        assertThat(poolCaptor.getValue().getOccupiedAmount()).isEqualByComparingTo("5.00");
        assertThat(poolCaptor.getValue().getPrepaidBalance()).isEqualByComparingTo("75.00");
        ArgumentCaptor<FinCreditLedger> ledgerCaptor = ArgumentCaptor.forClass(FinCreditLedger.class);
        verify(ledgerMapper).insert(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getCreditDelta()).isEqualByComparingTo("0.00");
        assertThat(ledgerCaptor.getValue().getRefInvoiceId()).isEqualTo(100L);
    }

    /** Option A：收款核销释放授信占用并同步返还已释放预收缓冲至 prepaidBalance。 */
    @Test
    void releaseOnReceiptShouldReleaseOccupiedAndRestorePrepaidBuffer() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("50.00"),
                new BigDecimal("10.00"), new BigDecimal("0.00"));
        when(poolResolver.findPool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectCount(any())).thenReturn(0L);
        FinCreditInvoiceAlloc alloc = openAlloc();
        when(allocMapper.selectOne(any())).thenReturn(alloc);
        when(balanceMapper.selectById(9L)).thenReturn(balance());
        FinReceiptAllocation allocation = new FinReceiptAllocation();
        allocation.setArBalanceId(9L);
        allocation.setAmount(new BigDecimal("30.00"));
        FinReceipt receipt = new FinReceipt();
        receipt.setId(300L);
        receipt.setReceiptNo("RC-1");

        service.releaseOnReceipt(1L, ledger(), receipt, List.of(allocation));

        assertThat(alloc.getReleasedCredit()).isEqualByComparingTo("5.00");
        assertThat(alloc.getReleasedPrepaid()).isEqualByComparingTo("25.00");
        assertThat(alloc.getStatus()).isEqualTo("PARTIAL");
        ArgumentCaptor<FinCreditPool> poolCaptor = ArgumentCaptor.forClass(FinCreditPool.class);
        verify(poolMapper).updateById(poolCaptor.capture());
        assertThat(poolCaptor.getValue().getOccupiedAmount()).isEqualByComparingTo("5.00");
        assertThat(poolCaptor.getValue().getPrepaidBalance()).isEqualByComparingTo("75.00");
        ArgumentCaptor<FinCreditLedger> ledgerCaptor = ArgumentCaptor.forClass(FinCreditLedger.class);
        verify(ledgerMapper).insert(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getActionType()).isEqualTo("RECEIPT_RELEASE");
        assertThat(ledgerCaptor.getValue().getRefInvoiceId()).isEqualTo(100L);
        assertThat(ledgerCaptor.getValue().getPrepaidDelta()).isEqualByComparingTo("25.00");
        assertThat(ledgerCaptor.getValue().getOccupiedDelta()).isEqualByComparingTo("-5.00");
    }

    /** 收款取消回滚必须精准恢复 occupiedAmount、扣减已返还预收缓冲并还原分摊状态。 */
    @Test
    void rollbackOnReceiptCancelShouldRestoreOccupiedAndDeductPrepaid() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("75.00"),
                new BigDecimal("5.00"), new BigDecimal("0.00"));
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectCount(any())).thenReturn(0L);
        FinCreditLedger releaseLedger = new FinCreditLedger();
        releaseLedger.setId(400L);
        releaseLedger.setPoolId(5L);
        releaseLedger.setRefInvoiceId(100L);
        releaseLedger.setOccupiedDelta(new BigDecimal("-5.00"));
        releaseLedger.setPrepaidDelta(new BigDecimal("25.00"));
        when(ledgerMapper.selectList(any())).thenReturn(List.of(releaseLedger));
        FinCreditInvoiceAlloc alloc = openAlloc();
        alloc.setReleasedCredit(new BigDecimal("5.00"));
        alloc.setReleasedPrepaid(new BigDecimal("25.00"));
        alloc.setStatus("PARTIAL");
        when(allocMapper.selectOne(any())).thenReturn(alloc);
        FinReceipt receipt = new FinReceipt();
        receipt.setId(300L);
        receipt.setReceiptNo("RC-1");

        service.rollbackOnReceiptCancel(1L, ledger(), receipt, List.of());

        assertThat(pool.getOccupiedAmount()).isEqualByComparingTo("10.00");
        assertThat(pool.getPrepaidBalance()).isEqualByComparingTo("50.00");
        assertThat(alloc.getReleasedCredit()).isEqualByComparingTo("0.00");
        assertThat(alloc.getReleasedPrepaid()).isEqualByComparingTo("0.00");
        assertThat(alloc.getStatus()).isEqualTo("OPEN");
        ArgumentCaptor<FinCreditLedger> ledgerCaptor = ArgumentCaptor.forClass(FinCreditLedger.class);
        verify(ledgerMapper).insert(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getActionType()).isEqualTo("RECEIPT_ROLLBACK");
        assertThat(ledgerCaptor.getValue().getPrepaidDelta()).isEqualByComparingTo("-25.00");
        assertThat(ledgerCaptor.getValue().getOccupiedDelta()).isEqualByComparingTo("5.00");
    }

    /** 预收余额不足以回滚收款返还时必须以 409 拦截，避免 prepaidBalance 变为负数。 */
    @Test
    void rollbackOnReceiptCancelShouldRejectWhenPrepaidShortfall() {
        FinCreditPool pool = pool(new BigDecimal("100.00"), new BigDecimal("10.00"),
                new BigDecimal("5.00"), new BigDecimal("0.00"));
        when(poolMapper.selectOne(any())).thenReturn(pool);
        when(ledgerMapper.selectCount(any())).thenReturn(0L);
        FinCreditLedger releaseLedger = new FinCreditLedger();
        releaseLedger.setId(400L);
        releaseLedger.setPoolId(5L);
        releaseLedger.setRefInvoiceId(100L);
        releaseLedger.setOccupiedDelta(new BigDecimal("-5.00"));
        releaseLedger.setPrepaidDelta(new BigDecimal("25.00"));
        when(ledgerMapper.selectList(any())).thenReturn(List.of(releaseLedger));
        when(allocMapper.selectOne(any())).thenReturn(openAlloc());
        FinReceipt receipt = new FinReceipt();
        receipt.setId(300L);
        receipt.setReceiptNo("RC-1");

        assertThatThrownBy(() -> service.rollbackOnReceiptCancel(1L, ledger(), receipt, List.of()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("CREDIT_PREPAID_ROLLBACK_SHORTFALL");
        verify(poolMapper, never()).updateById(any(FinCreditPool.class));
    }

    private FinCreditInvoiceAlloc openAlloc() {
        FinCreditInvoiceAlloc alloc = new FinCreditInvoiceAlloc();
        alloc.setId(7L);
        alloc.setTenantId(1L);
        alloc.setPoolId(5L);
        alloc.setInvoiceId(100L);
        alloc.setCreditOccupied(new BigDecimal("10.00"));
        alloc.setPrepaidOccupied(new BigDecimal("50.00"));
        alloc.setReversedCredit(BigDecimal.ZERO);
        alloc.setReversedPrepaid(BigDecimal.ZERO);
        alloc.setReleasedCredit(BigDecimal.ZERO);
        alloc.setReleasedPrepaid(BigDecimal.ZERO);
        alloc.setStatus("OPEN");
        return alloc;
    }

    private CreditDtos.PrecheckCommand precheck(String amount) {
        CreditDtos.PrecheckCommand command = new CreditDtos.PrecheckCommand();
        command.setPartnerId(2L);
        command.setLegalEntityCode("LE-PILOT-01");
        command.setCurrencyCode("CNY");
        command.setAmount(new BigDecimal(amount));
        return command;
    }

    private CreditDtos.FreezeCommand freeze(String actionId) {
        CreditDtos.FreezeCommand command = new CreditDtos.FreezeCommand();
        command.setPartnerId(2L);
        command.setLegalEntityCode("LE-PILOT-01");
        command.setCurrencyCode("CNY");
        command.setRoleCode("CUSTOMER");
        command.setAmount(new BigDecimal("90.00"));
        command.setSourceType("SALES_ORDER");
        command.setSourceId(9L);
        command.setSourceNo("SO-1");
        command.setActionId(actionId);
        return command;
    }

    private MasterPartnerInternalClient.Binding binding() {
        MasterPartnerInternalClient.Binding binding = new MasterPartnerInternalClient.Binding();
        binding.setPartnerId(2L);
        binding.setBound(true);
        binding.setCooperationStatus("ACTIVE");
        binding.setBusinessStatus("ACTIVE");
        binding.setApprovalStatus("APPROVED");
        binding.setBlacklisted(0);
        binding.setIsInternal(0);
        binding.setSettlementMode("CREDIT");
        binding.setCreditPoolMode("ENTITY_SINGLE");
        return binding;
    }

    private FinCreditPool pool(BigDecimal creditLimit, BigDecimal prepaid, BigDecimal occupied, BigDecimal frozen) {
        FinCreditPool pool = new FinCreditPool();
        pool.setId(5L);
        pool.setTenantId(1L);
        pool.setPoolCode("CP-1");
        pool.setPoolScope("ENTITY_SINGLE");
        pool.setLegalEntityCode("LE-PILOT-01");
        pool.setPartnerId(2L);
        pool.setPartnerGroupId(0L);
        pool.setCurrencyCode("CNY");
        pool.setCreditLimit(creditLimit);
        pool.setDepositAmount(BigDecimal.ZERO);
        pool.setGuaranteeAmount(BigDecimal.ZERO);
        pool.setTempLimit(BigDecimal.ZERO);
        pool.setPrepaidBalance(prepaid);
        pool.setFrozenAmount(frozen);
        pool.setOccupiedAmount(occupied);
        pool.setWarningRatioL1(new BigDecimal("0.8000"));
        pool.setWarningRatioL2(new BigDecimal("0.9500"));
        pool.setFrozenFlag(0);
        pool.setStatus(1);
        pool.setVersion(0);
        pool.setDeleted(0);
        return pool;
    }

    private FinLedger ledger() {
        FinLedger ledger = new FinLedger();
        ledger.setId(1L);
        ledger.setTenantId(1L);
        ledger.setLegalEntityCode("LE-PILOT-01");
        ledger.setBaseCurrency("CNY");
        return ledger;
    }

    private FinArBalance balance() {
        FinArBalance balance = new FinArBalance();
        balance.setId(9L);
        balance.setTenantId(1L);
        balance.setPartnerId(2L);
        balance.setCurrencyCode("CNY");
        balance.setInvoiceId(100L);
        balance.setStatus("OPEN");
        return balance;
    }
}
