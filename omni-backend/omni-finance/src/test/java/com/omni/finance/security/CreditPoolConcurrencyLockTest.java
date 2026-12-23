package com.omni.finance.security;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinCreditInvoiceAlloc;
import com.omni.finance.entity.FinCreditLedger;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinCreditInvoiceAllocMapper;
import com.omni.finance.mapper.FinCreditLedgerMapper;
import com.omni.finance.mapper.FinCreditPoolMapper;
import com.omni.finance.metrics.CreditMetrics;
import com.omni.finance.service.impl.CreditControlServiceImpl;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 信控资金池并发安全回归测试：行锁 SQL、幂等重放与多线程并发冻结不超卖。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CreditPoolConcurrencyLockTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        for (Class<?> entity : List.of(FinCreditPool.class, FinCreditLedger.class,
                FinCreditInvoiceAlloc.class, FinArBalance.class)) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                    new MybatisConfiguration(), "credit-concurrency-test");
            assistant.setCurrentNamespace("com.omni.finance.concurrency." + entity.getSimpleName());
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Mock private FinCreditPoolMapper poolMapper;
    @Mock private FinCreditLedgerMapper ledgerMapper;
    @Mock private FinCreditInvoiceAllocMapper allocMapper;
    @Mock private FinArBalanceMapper balanceMapper;
    @Mock private CreditPoolResolver poolResolver;
    @Mock private ReliableMessageRelay reliableMessageRelay;
    @Mock private CreditMetrics creditMetrics;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private CreditControlServiceImpl service;

    /** 初始化租户上下文。 */
    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "tester"));
        when(poolMapper.updateById(any(FinCreditPool.class))).thenReturn(1);
    }

    /** 清理线程上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 资金池写入必须先以 FOR UPDATE 锁定行，重复幂等键不得重复更新余额。 */
    @Test
    void shouldLockPoolForUpdateAndReplayIdempotentFreeze() {
        FinCreditPool pool = pool();
        when(poolResolver.requirePool(any(), any(), any(), any(), any())).thenReturn(pool);
        when(poolMapper.selectOne(any())).thenReturn(pool);
        FinCreditLedger existing = new FinCreditLedger();
        existing.setId(99L);
        when(ledgerMapper.selectOne(any())).thenReturn(null, existing);

        CreditDtos.FreezeCommand command = freezeCmd("SO_FREEZE:9:req-1", "10.00");

        CreditDtos.FreezeResult first = service.freeze(command);
        CreditDtos.FreezeResult second = service.freeze(command);

        assertThat(first.isAllowed()).isTrue();
        assertThat(second.isReplayed()).isTrue();
        assertThat(second.getLedgerId()).isEqualTo(99L);
        verify(poolMapper, times(1)).updateById(any(FinCreditPool.class));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<FinCreditPool>> captor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(poolMapper, times(2)).selectOne(captor.capture());
        String lockSql = String.valueOf(captor.getAllValues().get(0).getSqlSegment());
        assertThat(lockSql).contains("FOR UPDATE");
        assertThat(lockSql).doesNotContain("LIMIT 1 FOR UPDATE");
    }

    /** 多线程并发冻结在行锁串行化保护下绝不超卖且最终冻结总额精确守恒。 */
    @Test
    void shouldPreventOversellUnderMultiThreadedContention() throws Exception {
        FinCreditPool sharedPool = pool();
        ReentrantLock rowLock = new ReentrantLock();
        Map<String, FinCreditLedger> ledgerStore = new ConcurrentHashMap<>();
        AtomicLong ledgerIdGen = new AtomicLong(1L);

        when(poolResolver.requirePool(any(), any(), any(), any(), any())).thenReturn(sharedPool);
        when(poolMapper.selectOne(any())).thenAnswer(inv -> sharedPool);
        when(ledgerMapper.selectOne(any())).thenReturn(null);
        when(ledgerMapper.insert(any(FinCreditLedger.class))).thenAnswer(inv -> {
            FinCreditLedger ledger = inv.getArgument(0);
            ledger.setId(ledgerIdGen.getAndIncrement());
            ledgerStore.put(ledger.getSourceActionId(), ledger);
            return 1;
        });

        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        List<Future<CreditDtos.FreezeResult>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "worker-" + idx));
                ready.countDown();
                start.await();
                rowLock.lock();
                try {
                    return service.freeze(freezeCmd("SO_FREEZE:MT:" + idx, "30.00"));
                } finally {
                    rowLock.unlock();
                    ServiceIdentityContext.clear();
                }
            }));
        }
        ready.await();
        start.countDown();
        int allowed = 0;
        int rejected = 0;
        for (Future<CreditDtos.FreezeResult> future : futures) {
            CreditDtos.FreezeResult res = future.get();
            if (res.isAllowed()) {
                allowed++;
            } else {
                rejected++;
            }
        }
        executor.shutdownNow();

        // 授信总额 100.00，每笔 30.00，最多允许 3 笔（共 90.00），其余 5 笔必被拒绝
        assertThat(allowed).isEqualTo(3);
        assertThat(rejected).isEqualTo(5);
        assertThat(sharedPool.getFrozenAmount()).isEqualByComparingTo("90.00");
        assertThat(ledgerStore).hasSize(3);
    }

    private CreditDtos.FreezeCommand freezeCmd(String actionId, String amount) {
        CreditDtos.FreezeCommand command = new CreditDtos.FreezeCommand();
        command.setPartnerId(2L);
        command.setLegalEntityCode("LE-PILOT-01");
        command.setCurrencyCode("CNY");
        command.setRoleCode("CUSTOMER");
        command.setAmount(new BigDecimal(amount));
        command.setSourceType("SALES_ORDER");
        command.setSourceId(9L);
        command.setSourceNo("SO-1");
        command.setActionId(actionId);
        return command;
    }

    private FinCreditPool pool() {
        FinCreditPool pool = new FinCreditPool();
        pool.setId(5L);
        pool.setTenantId(1L);
        pool.setPoolCode("CP-1");
        pool.setPoolScope("ENTITY_SINGLE");
        pool.setLegalEntityCode("LE-PILOT-01");
        pool.setPartnerId(2L);
        pool.setPartnerGroupId(0L);
        pool.setCurrencyCode("CNY");
        pool.setCreditLimit(new BigDecimal("100.00"));
        pool.setDepositAmount(BigDecimal.ZERO);
        pool.setGuaranteeAmount(BigDecimal.ZERO);
        pool.setTempLimit(BigDecimal.ZERO);
        pool.setPrepaidBalance(BigDecimal.ZERO);
        pool.setFrozenAmount(BigDecimal.ZERO);
        pool.setOccupiedAmount(BigDecimal.ZERO);
        pool.setWarningRatioL1(new BigDecimal("0.8000"));
        pool.setWarningRatioL2(new BigDecimal("0.9500"));
        pool.setFrozenFlag(0);
        pool.setStatus(1);
        pool.setVersion(0);
        pool.setDeleted(0);
        return pool;
    }
}
