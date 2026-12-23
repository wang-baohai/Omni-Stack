package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.dto.ArDtos;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.entity.FinReceiptAllocation;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinArInvoiceLineMapper;
import com.omni.finance.mapper.FinArInvoiceMapper;
import com.omni.finance.mapper.FinArQuotaMapper;
import com.omni.finance.mapper.FinCreditNoteMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinReceiptAllocationMapper;
import com.omni.finance.mapper.FinReceiptMapper;
import com.omni.finance.service.CreditControlService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.support.PartnerMasterGuard;
import com.omni.finance.service.support.PaymentTermResolver;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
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
 * 应收收款取消与信控回滚原子协同单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ArCreditLifecycleAtomicityTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        for (Class<?> entity : List.of(FinReceipt.class, FinReceiptAllocation.class,
                FinArBalance.class, FinLedger.class)) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                    new MybatisConfiguration(), "ar-lifecycle-test");
            assistant.setCurrentNamespace("com.omni.finance.ar." + entity.getSimpleName());
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Mock private FinArInvoiceMapper invoiceMapper;
    @Mock private FinArInvoiceLineMapper invoiceLineMapper;
    @Mock private FinArBalanceMapper balanceMapper;
    @Mock private FinArQuotaMapper quotaMapper;
    @Mock private FinReceiptMapper receiptMapper;
    @Mock private FinReceiptAllocationMapper allocationMapper;
    @Mock private FinCreditNoteMapper creditNoteMapper;
    @Mock private FinLedgerMapper ledgerMapper;
    @Mock private SalesInternalClient salesClient;
    @Mock private LedgerPostingService ledgerPostingService;
    @Mock private CreditControlService creditControlService;
    @Mock private ProjectProfitAccounting profitAccounting;
    @Mock private PartnerMasterGuard partnerMasterGuard;
    @Mock private PaymentTermResolver paymentTermResolver;
    @InjectMocks private ArServiceImpl arService;

    /** 取消已确认收款必须恢复未清应收、触发信控回滚、冲销原总账凭证并落 CANCELLED 状态。 */
    @Test
    void cancelReceiptShouldRestoreBalanceRollbackCreditAndReverseVoucher() {
        FinReceipt receipt = confirmedReceipt();
        FinLedger ledger = ledger();
        FinReceiptAllocation alloc = new FinReceiptAllocation();
        alloc.setId(11L);
        alloc.setReceiptId(300L);
        alloc.setArBalanceId(9L);
        alloc.setAmount(new BigDecimal("30.00"));
        FinArBalance balance = new FinArBalance();
        balance.setId(9L);
        balance.setInvoiceId(100L);
        balance.setReceivedAmount(new BigDecimal("30.00"));
        balance.setOutstandingAmount(new BigDecimal("30.00"));
        balance.setStatus("OPEN");

        when(receiptMapper.selectOne(any())).thenReturn(receipt);
        when(ledgerMapper.selectOne(any())).thenReturn(ledger);
        when(allocationMapper.selectList(any())).thenReturn(List.of(alloc));
        when(balanceMapper.selectForUpdate(1L, 9L)).thenReturn(balance);
        LedgerDtos.VoucherView reversal = new LedgerDtos.VoucherView();
        reversal.setId(999L);
        when(ledgerPostingService.reverse(eq(1L), eq(500L), any())).thenReturn(reversal);

        ArDtos.CancelReceiptCmd cmd = new ArDtos.CancelReceiptCmd();
        cmd.setRequestId("CANCEL-REQ-1");
        cmd.setReason("银行退票冲销");

        ArDtos.ReceiptView view = arService.cancelReceipt(1L, 300L, cmd);

        assertThat(view.getStatus()).isEqualTo("CANCELLED");
        assertThat(view.getReversalVoucherId()).isEqualTo(999L);
        assertThat(view.getCancelReason()).isEqualTo("银行退票冲销");
        verify(balanceMapper).update(eq(null), any());
        verify(creditControlService).rollbackOnReceiptCancel(eq(1L), eq(ledger), eq(receipt), eq(List.of(alloc)));
        verify(ledgerPostingService).reverse(eq(1L), eq(500L), any());
    }

    /** 相同 requestId 重放取消必须幂等返回，不得重复冲销或回滚。 */
    @Test
    void cancelReceiptShouldReplayIdempotentlyWithSameRequestId() {
        FinReceipt receipt = confirmedReceipt();
        receipt.setStatus("CANCELLED");
        receipt.setCancelRequestId("CANCEL-REQ-1");
        receipt.setCancelReason("银行退票冲销");
        receipt.setReversalVoucherId(999L);
        when(receiptMapper.selectOne(any())).thenReturn(receipt);

        ArDtos.CancelReceiptCmd cmd = new ArDtos.CancelReceiptCmd();
        cmd.setRequestId("CANCEL-REQ-1");
        cmd.setReason("银行退票冲销");

        ArDtos.ReceiptView view = arService.cancelReceipt(1L, 300L, cmd);

        assertThat(view.getStatus()).isEqualTo("CANCELLED");
        verify(creditControlService, never()).rollbackOnReceiptCancel(any(), any(), any(), any());
        verify(ledgerPostingService, never()).reverse(any(), any(), any());
    }

    /** 已取消收款使用不同 requestId 再次取消必须抛出 409。 */
    @Test
    void cancelReceiptShouldRejectDifferentRequestIdWhenAlreadyCancelled() {
        FinReceipt receipt = confirmedReceipt();
        receipt.setStatus("CANCELLED");
        receipt.setCancelRequestId("CANCEL-REQ-1");
        when(receiptMapper.selectOne(any())).thenReturn(receipt);

        ArDtos.CancelReceiptCmd cmd = new ArDtos.CancelReceiptCmd();
        cmd.setRequestId("CANCEL-REQ-OTHER");
        cmd.setReason("重复取消");

        assertThatThrownBy(() -> arService.cancelReceipt(1L, 300L, cmd))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo(409);
    }

    private FinReceipt confirmedReceipt() {
        FinReceipt receipt = new FinReceipt();
        receipt.setId(300L);
        receipt.setTenantId(1L);
        receipt.setLedgerId(1L);
        receipt.setReceiptNo("RC-1-300");
        receipt.setPartnerId(2L);
        receipt.setAmount(new BigDecimal("30.00"));
        receipt.setCurrencyCode("CNY");
        receipt.setStatus("CONFIRMED");
        receipt.setVoucherId(500L);
        return receipt;
    }

    private FinLedger ledger() {
        FinLedger ledger = new FinLedger();
        ledger.setId(1L);
        ledger.setTenantId(1L);
        ledger.setLegalEntityCode("LE-PILOT-01");
        ledger.setBaseCurrency("CNY");
        return ledger;
    }
}
