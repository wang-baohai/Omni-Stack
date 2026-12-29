package com.omni.pricing.config;

import com.omni.pricing.cache.PricingGroupCacheManager;
import com.omni.pricing.service.FaceChargeSwitchService;
import com.omni.pricing.service.impl.FaceChargeSwitchServiceImpl;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.adapter.MessageListenerAdapter;

/**
 * 运价缓存与动态开关跨节点 Redis Pub/Sub 监听配置。
 *
 * @author Omni-Stack Team
 */
@Configuration
@ConditionalOnBean(RedisConnectionFactory.class)
public class PricingCacheConfig {

    /** 注册运价缓存失效与国内票面价开关跨节点同步订阅容器 */
    @Bean
    public RedisMessageListenerContainer pricingCacheEvictListenerContainer(
            RedisConnectionFactory connectionFactory,
            PricingGroupCacheManager groupCacheManager,
            FaceChargeSwitchService faceChargeSwitchService) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);

        MessageListenerAdapter evictAdapter = new MessageListenerAdapter(groupCacheManager, "onBroadcastEvictMessage");
        evictAdapter.afterPropertiesSet();
        container.addMessageListener(evictAdapter, new ChannelTopic(PricingGroupCacheManager.EVICT_CHANNEL));

        MessageListenerAdapter switchAdapter = new MessageListenerAdapter(faceChargeSwitchService, "onSyncMessage");
        switchAdapter.afterPropertiesSet();
        container.addMessageListener(switchAdapter, new ChannelTopic(FaceChargeSwitchServiceImpl.REDIS_SYNC_CHANNEL));
        return container;
    }
}
