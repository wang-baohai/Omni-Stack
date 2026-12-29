package com.omni.pricing.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * 运价引擎双层缓存（Caffeine L1 + Redis L2 随机抖动 TTL + CompletableFuture 单飞防击穿 + 空值缓存 + 5错熔断30秒降级 DB）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
public class PricingTwoLevelCache {

    private static final String NULL_SENTINEL = "__OMNI_PRC_NULL__";
    private static final int CIRCUIT_BREAKER_THRESHOLD = 5;
    private static final long CIRCUIT_OPEN_MS = 30_000L;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Cache<String, Object> l1Cache;
    private final ConcurrentHashMap<String, CompletableFuture<Object>> inFlight = new ConcurrentHashMap<>();
    private final AtomicInteger consecutiveRedisFailures = new AtomicInteger(0);
    private final AtomicLong circuitOpenUntilMs = new AtomicLong(0L);

    public PricingTwoLevelCache(ObjectProvider<StringRedisTemplate> redisProvider,
                                ObjectProvider<ObjectMapper> mapperProvider) {
        this.redisTemplate = redisProvider != null ? redisProvider.getIfAvailable() : null;
        this.objectMapper = mapperProvider != null && mapperProvider.getIfAvailable() != null
                ? mapperProvider.getIfAvailable() : new ObjectMapper().findAndRegisterModules();
        this.l1Cache = Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(Duration.ofMinutes(5))
                .build();
    }

    /** 供单测直接构造 */
    public static PricingTwoLevelCache withRedisTemplate(StringRedisTemplate template) {
        return new PricingTwoLevelCache(new ObjectProvider<>() {
            @Override
            public StringRedisTemplate getObject(Object... args) {
                return template;
            }

            @Override
            public StringRedisTemplate getIfAvailable() {
                return template;
            }

            @Override
            public StringRedisTemplate getIfUnique() {
                return template;
            }

            @Override
            public StringRedisTemplate getObject() {
                return template;
            }
        }, null);
    }

    /**
     * 双层读取 + 单飞合并回源。
     */
    @SuppressWarnings("unchecked")
    public <T> T getOrLoad(String key, TypeReference<T> typeRef, Supplier<T> dbLoader) {
        Object l1 = l1Cache.getIfPresent(key);
        if (l1 != null) {
            return l1 == NULL_SENTINEL ? null : (T) l1;
        }

        CompletableFuture<Object> myFuture = new CompletableFuture<>();
        CompletableFuture<Object> existing = inFlight.putIfAbsent(key, myFuture);
        if (existing != null) {
            Object joined = existing.join();
            return joined == NULL_SENTINEL ? null : (T) joined;
        }

        try {
            // 1. 尝试 Redis L2（未熔断时）
            boolean redisReadFailed = false;
            if (isRedisAvailable()) {
                try {
                    String json = redisTemplate.opsForValue().get(key);
                    consecutiveRedisFailures.set(0);
                    if (json != null) {
                        if (NULL_SENTINEL.equals(json)) {
                            l1Cache.put(key, NULL_SENTINEL);
                            myFuture.complete(NULL_SENTINEL);
                            return null;
                        }
                        T decoded = objectMapper.readValue(json, typeRef);
                        l1Cache.put(key, decoded);
                        myFuture.complete(decoded);
                        return decoded;
                    }
                } catch (Exception ex) {
                    redisReadFailed = true;
                    recordRedisFailure("get", key, ex);
                }
            }

            // 2. 回源 DB
            T loaded = dbLoader.get();
            Object cachedVal = loaded != null ? loaded : NULL_SENTINEL;
            l1Cache.put(key, cachedVal);

            // 3. 异步安全回写 Redis L2（带 240s~360s 随机抖动 TTL 防雪崩）
            if (!redisReadFailed && isRedisAvailable()) {
                try {
                    long jitterSec = loaded != null
                            ? ThreadLocalRandom.current().nextLong(240, 361)
                            : ThreadLocalRandom.current().nextLong(30, 61);
                    String serialized = loaded != null ? objectMapper.writeValueAsString(loaded) : NULL_SENTINEL;
                    redisTemplate.opsForValue().set(key, serialized, Duration.ofSeconds(jitterSec));
                    consecutiveRedisFailures.set(0);
                } catch (Exception ex) {
                    recordRedisFailure("set", key, ex);
                }
            }

            myFuture.complete(cachedVal);
            return loaded;
        } catch (Throwable t) {
            myFuture.completeExceptionally(t);
            throw t;
        } finally {
            inFlight.remove(key, myFuture);
        }
    }

    /** 清理指定前缀对应的 L1 缓存（发布协议/TACT/杂费时调用） */
    public void evictByPrefix(String prefix) {
        l1Cache.asMap().keySet().removeIf(k -> k.startsWith(prefix));
        if (isRedisAvailable()) {
            try {
                var keys = redisTemplate.keys(prefix + "*");
                if (keys != null && !keys.isEmpty()) {
                    redisTemplate.delete(keys);
                }
            } catch (Exception ex) {
                recordRedisFailure("evict", prefix, ex);
            }
        }
    }

    /** 清空全部 L1 缓存 */
    public void invalidateAllLocal() {
        l1Cache.invalidateAll();
    }

    /** 当前是否处于 Redis 熔断开启态（直通 DB） */
    public boolean isCircuitOpen() {
        return System.currentTimeMillis() < circuitOpenUntilMs.get();
    }

    private boolean isRedisAvailable() {
        return redisTemplate != null && !isCircuitOpen();
    }

    private void recordRedisFailure(String op, String key, Exception ex) {
        int fails = consecutiveRedisFailures.incrementAndGet();
        if (fails >= CIRCUIT_BREAKER_THRESHOLD) {
            circuitOpenUntilMs.set(System.currentTimeMillis() + CIRCUIT_OPEN_MS);
            consecutiveRedisFailures.set(0);
            log.warn("运价双层缓存 Redis 连续 {} 次异常，触发 30 秒熔断直通 DB: op={}, key={}, err={}",
                    fails, op, key, ex.getMessage());
        } else {
            log.debug("运价双层缓存 Redis 异常({}/{}): op={}, key={}, err={}",
                    fails, CIRCUIT_BREAKER_THRESHOLD, op, key, ex.getMessage());
        }
    }
}
