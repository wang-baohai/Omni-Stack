package com.omni.finance.job;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.R;
import com.omni.finance.client.MasterPartnerInternalClient;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinCreditInvoiceAlloc;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.entity.FinCreditReconciliationLog;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinCreditInvoiceAllocMapper;
import com.omni.finance.mapper.FinCreditPoolMapper;
import com.omni.finance.mapper.FinCreditReconciliationLogMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.service.impl.CreditReconciliationServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 信控对账巡检任务测试（覆盖 Option A 预收缓冲口径与集团共享池）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CreditReconciliationJobTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        for (Class<?> entity : List.of(FinCreditPool.class, FinCreditInvoiceAlloc.class,
                FinArBalance.class, FinLedger.class, FinCreditReconciliationLog.class)) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                    new MybatisConfiguration(), "credit-reconciliation-test");
            assistant.setCurrentNamespace("com.omni.finance.recon." + entity.getSimpleName());
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Mock private FinCreditPoolMapper poolMapper;
    @Mock private FinCreditInvoiceAllocMapper allocMapper;
    @Mock private FinArBalanceMapper balanceMapper;
    @Mock private FinLedgerMapper ledgerMapper;
    @Mock private FinCreditReconciliationLogMapper reconciliationLogMapper;
    @Mock private SalesInternalClient salesInternalClient;
    @Mock private MasterPartnerInternalClient masterPartnerInternalClient;
    @Mock private ReliableMessageRelay reliableMessageRelay;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private CreditReconciliationServiceImpl service;

    /** Option A 口径：AR 未清 60 = 预收剩余 50 + 授信剩余 10，与池占用 10 一致时必须落 OK 且不告警。 */
    @Test
    void shouldRecordOkUnderOptionAPrepaidBufferAccounting() {
        FinCreditPool pool = pool(new BigDecimal("40.00"), new BigDecimal("10.00"));
        when(poolMapper.selectAllActivePoolsAcrossTenants()).thenReturn(List.of(pool));
        SalesInternalClient.OpenUnbilledSummary summary = new SalesInternalClient.OpenUnbilledSummary();
        summary.setTotalAmount("100.00");
        summary.setOrderCount(1);
        when(salesInternalClient.openUnbilledSummary(anyLong(), anyLong(), eq("LE-PILOT-01"), eq(2L), eq("CNY")))
                .thenReturn(R.ok(summary));
        FinCreditInvoiceAlloc alloc = new FinCreditInvoiceAlloc();
        alloc.setOrderId(9L);
        alloc.setCreditOccupied(new BigDecimal("10.00"));
        alloc.setPrepaidOccupied(new BigDecimal("50.00"));
        when(allocMapper.selectList(any())).thenReturn(List.of(alloc));
        FinLedger ledger = new FinLedger();
        ledger.setId(1L);
        ledger.setLegalEntityCode("LE-PILOT-01");
        when(ledgerMapper.selectList(any())).thenReturn(List.of(ledger));
        FinArBalance balance = new FinArBalance();
        balance.setOutstandingAmount(new BigDecimal("60.00"));
        when(balanceMapper.selectList(any())).thenReturn(List.of(balance));

        List<FinCreditReconciliationLog> logs = service.reconcileAll();

        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAlertLevel()).isEqualTo("OK");
        assertThat(logs.get(0).getFrozenDiff()).isEqualByComparingTo("0.00");
        assertThat(logs.get(0).getOccupiedDiff()).isEqualByComparingTo("0.00");
        verify(reconciliationLogMapper).insert(any(FinCreditReconciliationLog.class));
        verify(reliableMessageRelay, never()).send(any(), any(), any());
    }

    /** 冻结金额存在差额时必须记录 CRITICAL 并发射对账告警 Outbox（时间格式 yyyy-MM-dd HH:mm:ss）。 */
    @Test
    void shouldRecordCriticalAndEmitAlertOnDifference() {
        FinCreditPool pool = pool(new BigDecimal("30.00"), new BigDecimal("10.00"));
        when(poolMapper.selectAllActivePoolsAcrossTenants()).thenReturn(List.of(pool));
        SalesInternalClient.OpenUnbilledSummary summary = new SalesInternalClient.OpenUnbilledSummary();
        summary.setTotalAmount("100.00");
        when(salesInternalClient.openUnbilledSummary(anyLong(), anyLong(), eq("LE-PILOT-01"), eq(2L), eq("CNY")))
                .thenReturn(R.ok(summary));
        FinCreditInvoiceAlloc alloc = new FinCreditInvoiceAlloc();
        alloc.setOrderId(9L);
        alloc.setCreditOccupied(new BigDecimal("10.00"));
        alloc.setPrepaidOccupied(new BigDecimal("50.00"));
        when(allocMapper.selectList(any())).thenReturn(List.of(alloc));
        FinLedger ledger = new FinLedger();
        ledger.setId(1L);
        ledger.setLegalEntityCode("LE-PILOT-01");
        when(ledgerMapper.selectList(any())).thenReturn(List.of(ledger));
        FinArBalance balance = new FinArBalance();
        balance.setOutstandingAmount(new BigDecimal("60.00"));
        when(balanceMapper.selectList(any())).thenReturn(List.of(balance));

        List<FinCreditReconciliationLog> logs = service.reconcileAll();

        assertThat(logs.get(0).getAlertLevel()).isEqualTo("CRITICAL");
        assertThat(logs.get(0).getFrozenDiff()).isEqualByComparingTo("10.00");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Map<String, Object>> captor = ArgumentCaptor.forClass(java.util.Map.class);
        verify(reliableMessageRelay).send(eq("finance-domain-out-0"), captor.capture(), eq(1L));
        assertThat(captor.getValue().get("eventType")).isEqualTo("finance.credit.reconcile.alert.v1");
        assertThat(String.valueOf(captor.getValue().get("occurredAt")))
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
    }

    /** 集团共享池（GROUP_SHARED）必须按成员伙伴与账簿聚合校验，一致时返回 OK。 */
    @Test
    void shouldReconcileGroupSharedPoolAcrossMembers() {
        FinCreditPool pool = pool(new BigDecimal("80.00"), new BigDecimal("0.00"));
        pool.setPoolScope("GROUP_SHARED");
        pool.setLegalEntityCode("*");
        pool.setPartnerId(0L);
        pool.setPartnerGroupId(77L);
        when(poolMapper.selectAllActivePoolsAcrossTenants()).thenReturn(List.of(pool));
        FinLedger ledger = new FinLedger();
        ledger.setId(1L);
        ledger.setLegalEntityCode("LE-PILOT-01");
        when(ledgerMapper.selectList(any())).thenReturn(List.of(ledger));
        when(masterPartnerInternalClient.groupMemberIds(1L, 1L, 77L)).thenReturn(R.ok(List.of(10L, 11L)));
        SalesInternalClient.OpenUnbilledSummary s1 = new SalesInternalClient.OpenUnbilledSummary();
        s1.setTotalAmount("30.00");
        SalesInternalClient.OpenUnbilledSummary s2 = new SalesInternalClient.OpenUnbilledSummary();
        s2.setTotalAmount("50.00");
        when(salesInternalClient.openUnbilledSummary(1L, 1L, "LE-PILOT-01", 10L, "CNY")).thenReturn(R.ok(s1));
        when(salesInternalClient.openUnbilledSummary(1L, 1L, "LE-PILOT-01", 11L, "CNY")).thenReturn(R.ok(s2));
        when(allocMapper.selectList(any())).thenReturn(List.of());
        when(balanceMapper.selectList(any())).thenReturn(List.of());

        List<FinCreditReconciliationLog> logs = service.reconcileAll();

        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAlertLevel()).isEqualTo("OK");
        assertThat(logs.get(0).getFrozenDiff()).isEqualByComparingTo("0.00");
    }

    private FinCreditPool pool(BigDecimal frozen, BigDecimal occupied) {
        FinCreditPool pool = new FinCreditPool();
        pool.setId(5L);
        pool.setTenantId(1L);
        pool.setPoolCode("CP-1");
        pool.setPoolScope("ENTITY_SINGLE");
        pool.setLegalEntityCode("LE-PILOT-01");
        pool.setPartnerId(2L);
        pool.setCurrencyCode("CNY");
        pool.setFrozenAmount(frozen);
        pool.setOccupiedAmount(occupied);
        pool.setStatus(1);
        pool.setDeleted(0);
        return pool;
    }
}
