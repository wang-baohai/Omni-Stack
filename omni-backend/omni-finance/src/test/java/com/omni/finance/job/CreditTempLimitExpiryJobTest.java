package com.omni.finance.job;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinCreditInvoiceAlloc;
import com.omni.finance.entity.FinCreditLedger;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinCreditInvoiceAllocMapper;
import com.omni.finance.mapper.FinCreditLedgerMapper;
import com.omni.finance.mapper.FinCreditPoolMapper;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 临时额度到期回收任务测试（含跨租户扫描与到期触发预警）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CreditTempLimitExpiryJobTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        for (Class<?> entity : List.of(FinCreditPool.class, FinCreditLedger.class,
                FinCreditInvoiceAlloc.class, FinArBalance.class)) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                    new MybatisConfiguration(), "credit-expiry-test");
            assistant.setCurrentNamespace("com.omni.finance.expiry." + entity.getSimpleName());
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

    /** 默认允许乐观锁更新成功。 */
    @BeforeEach
    void setUp() {
        when(poolMapper.updateById(any(FinCreditPool.class))).thenReturn(1);
    }

    /** 清理线程上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 已到期临时额度必须清零并写入 TEMP_EXPIRE 流水。 */
    @Test
    void shouldExpireTempLimitAndWriteLedger() {
        FinCreditPool candidate = pool(BigDecimal.ZERO);
        FinCreditPool locked = pool(BigDecimal.ZERO);
        when(poolMapper.selectExpiredTempLimitPoolsAcrossTenants(any())).thenReturn(List.of(candidate));
        when(poolMapper.selectOne(any())).thenReturn(locked);
        when(ledgerMapper.selectOne(any())).thenReturn(null);

        int expired = service.expireTempLimits();

        assertThat(expired).isEqualTo(1);
        ArgumentCaptor<FinCreditPool> poolCaptor = ArgumentCaptor.forClass(FinCreditPool.class);
        verify(poolMapper).updateById(poolCaptor.capture());
        assertThat(poolCaptor.getValue().getTempLimit()).isEqualByComparingTo("0.00");
        ArgumentCaptor<FinCreditLedger> ledgerCaptor = ArgumentCaptor.forClass(FinCreditLedger.class);
        verify(ledgerMapper).insert(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getActionType()).isEqualTo("TEMP_EXPIRE");
        assertThat(ledgerCaptor.getValue().getAmount()).isEqualByComparingTo("500.00");
    }

    /** 临时额度到期清零导致使用率跨过 L2/L3 阈值时必须触发预警 Outbox。 */
    @Test
    void shouldEmitAlertWhenExpiryPushesUtilizationOverThreshold() {
        FinCreditPool candidate = pool(new BigDecimal("96.00"));
        FinCreditPool locked = pool(new BigDecimal("96.00"));
        when(poolMapper.selectExpiredTempLimitPoolsAcrossTenants(any())).thenReturn(List.of(candidate));
        when(poolMapper.selectOne(any())).thenReturn(locked);

        int expired = service.expireTempLimits();

        assertThat(expired).isEqualTo(1);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(reliableMessageRelay).send(eq("finance-domain-out-0"), captor.capture(), eq(1L));
        assertThat(captor.getValue().get("eventType")).isEqualTo("finance.credit.alert.v1");
        assertThat(captor.getValue().get("alertLevel")).isEqualTo("L2");
    }

    private FinCreditPool pool(BigDecimal occupied) {
        FinCreditPool pool = new FinCreditPool();
        pool.setId(5L);
        pool.setTenantId(1L);
        pool.setPoolCode("CP-1");
        pool.setPoolScope("ENTITY_SINGLE");
        pool.setLegalEntityCode("LE-PILOT-01");
        pool.setPartnerId(2L);
        pool.setCurrencyCode("CNY");
        pool.setCreditLimit(new BigDecimal("100.00"));
        pool.setTempLimit(new BigDecimal("500.00"));
        pool.setTempLimitExpireTime(LocalDateTime.now().minusMinutes(5));
        pool.setPrepaidBalance(BigDecimal.ZERO);
        pool.setFrozenAmount(BigDecimal.ZERO);
        pool.setOccupiedAmount(occupied);
        pool.setWarningRatioL1(new BigDecimal("0.8000"));
        pool.setWarningRatioL2(new BigDecimal("0.9500"));
        pool.setFrozenFlag(0);
        pool.setStatus(1);
        pool.setVersion(0);
        pool.setDeleted(0);
        return pool;
    }
}
