package com.omni.pricing.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.omni.pricing.dto.PricingMasterDataDtos;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * 运价分组成员三级缓存管理器（L1 Caffeine → L2 Redis → Redis Pub/Sub 跨节点广播失效）。
 * <p>
 * 写操作严格在 {@link TransactionSynchronization#afterCommit()} 后执行三级失效，
 * 避免事务未提交时并发读重新回填脏数据。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
public class PricingGroupCacheManager {

    /** 跨节点缓存失效广播频道 */
    public static final String EVICT_CHANNEL = "prc:cache:evict";

    private static final String REDIS_KEY_PREFIX = "prc:group:";

    private final Cache<String, PricingMasterDataDtos.GroupDetailVO> l1Cache = Caffeine.newBuilder()
            .maximumSize(2000)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();

    private final StringRedisTemplate redisTemplate;

    /**
     * Spring 运行时唯一构造器，通过 ObjectProvider 兼容有/无 Redis 环境。
     *
     * @param redisTemplateProvider Redis 模板延迟提供器
     */
    public PricingGroupCacheManager(ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.redisTemplate = redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null;
    }

    /**
     * 供单元测试与显式注入使用的工厂方法。
     *
     * @param redisTemplate Redis 字符串模板（可为 null）
     */
    public static PricingGroupCacheManager withRedisTemplate(StringRedisTemplate redisTemplate) {
        return new PricingGroupCacheManager(new ObjectProvider<>() {
            @Override
            public StringRedisTemplate getObject() {
                return redisTemplate;
            }

            @Override
            public StringRedisTemplate getObject(Object... args) {
                return redisTemplate;
            }

            @Override
            public StringRedisTemplate getIfAvailable() {
                return redisTemplate;
            }

            @Override
            public StringRedisTemplate getIfUnique() {
                return redisTemplate;
            }
        });
    }

    /**
     * 读取或加载分组详情（先查 L1 Caffeine，未命中走加载器回填 L1 并记录 L2 版本戳）。
     */
    public PricingMasterDataDtos.GroupDetailVO getOrLoad(Long tenantId, Long groupId,
                                                         Supplier<PricingMasterDataDtos.GroupDetailVO> loader) {
        String key = buildKey(tenantId, groupId);
        PricingMasterDataDtos.GroupDetailVO cached = l1Cache.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        PricingMasterDataDtos.GroupDetailVO loaded = loader.get();
        if (loaded != null) {
            l1Cache.put(key, loaded);
            touchRedisVersion(key);
        }
        return loaded;
    }

    /**
     * 注册事务提交后三级缓存失效钩子；若当前无活跃事务则立即执行失效。
     */
    public void evictAfterCommit(Long tenantId, Long groupId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictNow(tenantId, groupId);
                }
            });
        } else {
            evictNow(tenantId, groupId);
        }
    }

    /**
     * 立即执行三级缓存失效：L1 Caffeine 清除 → L2 Redis 删除 → Redis Pub/Sub 广播跨节点失效。
     */
    public void evictNow(Long tenantId, Long groupId) {
        String key = buildKey(tenantId, groupId);
        l1Cache.invalidate(key);
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(REDIS_KEY_PREFIX + key);
                redisTemplate.convertAndSend(EVICT_CHANNEL, "GROUP:" + key);
            } catch (Exception ex) {
                log.warn("分组三级缓存 L2/PubSub 失效降级（L1 已清除）: key={}, err={}", key, ex.getMessage());
            }
        }
    }

    /**
     * 处理来自 Redis Pub/Sub 的跨节点失效广播消息，仅清理本节点 L1 缓存。
     */
    public void onBroadcastEvictMessage(String message) {
        if (!StringUtils.hasText(message)) {
            return;
        }
        if (message.startsWith("GROUP:")) {
            String key = message.substring("GROUP:".length());
            l1Cache.invalidate(key);
            log.debug("收到分组缓存跨节点失效广播，已清除 L1: key={}", key);
        }
    }

    /** 当前 L1 缓存是否命中（供单测与监控核验） */
    public boolean isInL1(Long tenantId, Long groupId) {
        return l1Cache.getIfPresent(buildKey(tenantId, groupId)) != null;
    }

    private void touchRedisVersion(String key) {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(REDIS_KEY_PREFIX + key, String.valueOf(System.currentTimeMillis()), Duration.ofMinutes(15));
        } catch (Exception ex) {
            log.debug("写入分组 L2 缓存戳降级: key={}, err={}", key, ex.getMessage());
        }
    }

    private String buildKey(Long tenantId, Long groupId) {
        return tenantId + ":" + groupId;
    }
}
