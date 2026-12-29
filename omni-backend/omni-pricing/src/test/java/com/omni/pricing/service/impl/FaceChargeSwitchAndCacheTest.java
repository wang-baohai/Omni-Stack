package com.omni.pricing.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.omni.pricing.cache.PricingTwoLevelCache;
import com.omni.pricing.dto.PricingCalcV2Dtos;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * {@link FaceChargeSwitchServiceImpl} 与 {@link PricingTwoLevelCache} 单元测试。
 */
class FaceChargeSwitchAndCacheTest {

    @Test
    void faceChargeSwitchShouldDefaultOffPreserveScalesAndRefreshExchangeCharge() {
        FaceChargeSwitchServiceImpl sw = FaceChargeSwitchServiceImpl.withRedisTemplate(null);
        assertThat(sw.isEnabled()).isFalse();

        // 默认关闭不触发扣减
        PricingCalcV2Dtos.FaceChargeDeductionResult offRes = sw.applyDeductionIfEligible(
                "D", false, "WEIGHTLEVEL", "CONTRACT",
                new BigDecimal("1500.00"), new BigDecimal("1000.00"), new BigDecimal("100.00"),
                new BigDecimal("100.000"), new BigDecimal("10.0000"), new BigDecimal("1.000000"));
        assertThat(offRes.adjusted()).isFalse();

        // 开启后触发扣减：main = 1500 - 100 = 1400.00 (保留 2 位)，unitPrice = 14.0000 (保留 4 位)，同步刷新 exchangeCharge
        sw.enable();
        PricingCalcV2Dtos.FaceChargeDeductionResult onRes = sw.applyDeductionIfEligible(
                "D", false, "WEIGHTLEVEL", "CONTRACT",
                new BigDecimal("1500.00"), new BigDecimal("1000.00"), new BigDecimal("100.00"),
                new BigDecimal("100.000"), new BigDecimal("10.0000"), new BigDecimal("0.137931"));
        assertThat(onRes.adjusted()).isTrue();
        assertThat(onRes.adjustedMainCharge().toPlainString()).isEqualTo("1400.00");
        assertThat(onRes.adjustedUnitPrice().toPlainString()).isEqualTo("14.0000");
        assertThat(onRes.adjustedExchangeCharge()).isEqualByComparingTo("206.90");

        // 闭口政策 *BK 跳过扣减
        PricingCalcV2Dtos.FaceChargeDeductionResult bkRes = sw.applyDeductionIfEligible(
                "D", false, "WEIGHTLEVEL", "BLBK",
                new BigDecimal("1500.00"), new BigDecimal("1000.00"), BigDecimal.ZERO,
                new BigDecimal("100.000"), new BigDecimal("10.0000"), BigDecimal.ONE);
        assertThat(bkRes.adjusted()).isFalse();
    }

    @Test
    void twoLevelCacheShouldSingleFlightCoalesceAndCircuitBreakAfterFiveRedisErrors() throws Exception {
        PricingTwoLevelCache cache = PricingTwoLevelCache.withRedisTemplate(null);
        AtomicInteger dbCalls = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            Future<String> f1 = pool.submit(() -> cache.getOrLoad("k1", new TypeReference<>() {}, () -> {
                dbCalls.incrementAndGet();
                started.countDown();
                try {
                    release.await();
                } catch (InterruptedException ignored) {
                }
                return "VALUE-1";
            }));
            started.await();
            Future<String> f2 = pool.submit(() -> cache.getOrLoad("k1", new TypeReference<>() {}, () -> {
                dbCalls.incrementAndGet();
                return "VALUE-2";
            }));
            Thread.sleep(50);
            release.countDown();
            assertThat(f1.get()).isEqualTo("VALUE-1");
            assertThat(f2.get()).isEqualTo("VALUE-1");
            assertThat(dbCalls.get()).isEqualTo(1);
        }

        // 模拟 Redis 连续 5 次故障 → 熔断开启并平滑直通 DB
        StringRedisTemplate brokenRedis = Mockito.mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = Mockito.mock(ValueOperations.class);
        when(brokenRedis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenThrow(new RuntimeException("redis down"));

        PricingTwoLevelCache cbCache = PricingTwoLevelCache.withRedisTemplate(brokenRedis);
        for (int i = 0; i < 5; i++) {
            String v = cbCache.getOrLoad("cb-" + i, new TypeReference<>() {}, () -> "DB-OK");
            assertThat(v).isEqualTo("DB-OK");
        }
        assertThat(cbCache.isCircuitOpen()).isTrue();
    }
}
