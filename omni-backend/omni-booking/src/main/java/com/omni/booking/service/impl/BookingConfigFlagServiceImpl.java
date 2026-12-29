package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgConfigFlag;
import com.omni.booking.mapper.BkgConfigFlagMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

/**
 * 订舱业务运行开关服务实现（支持生效/失效日期窗口 + 按日 Redis 缓存读 + 写后主动失效缓存）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingConfigFlagServiceImpl implements BookingConfigFlagService {

    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final BkgConfigFlagMapper configFlagMapper;
    private final StringRedisTemplate redisTemplate;

    /** {@inheritDoc} */
    @Override
    public List<BkgConfigFlag> listFlags() {
        return configFlagMapper.selectList(new LambdaQueryWrapper<BkgConfigFlag>()
                .orderByAsc(BkgConfigFlag::getFlagKey));
    }

    /** {@inheritDoc} */
    @Override
    public boolean isEnabled(String flagKey) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LocalDate today = LocalDate.now();
        String cacheKey = buildCacheKey(tenantId, today, flagKey);
        try {
            String cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached != null) {
                return "1".equals(cached);
            }
        } catch (Exception ex) {
            log.warn("读取订舱开关 Redis 缓存失败，回源数据库: key={}, err={}", cacheKey, ex.getMessage());
        }

        BkgConfigFlag entity = configFlagMapper.selectOne(new LambdaQueryWrapper<BkgConfigFlag>()
                .eq(BkgConfigFlag::getFlagKey, flagKey)
                .last("LIMIT 1"));
        boolean enabled = evaluateEnabledOnDate(entity, today);
        try {
            redisTemplate.opsForValue().set(cacheKey, enabled ? "1" : "0", CACHE_TTL);
        } catch (Exception ex) {
            log.warn("回写订舱开关 Redis 缓存失败: key={}, err={}", cacheKey, ex.getMessage());
        }
        return enabled;
    }

    /** 判定开关在指定日期是否处于开启且生效窗口内 */
    static boolean evaluateEnabledOnDate(BkgConfigFlag entity, LocalDate today) {
        if (entity == null || !Integer.valueOf(1).equals(entity.getEnabled())) {
            return false;
        }
        if (entity.getEffectiveDate() != null && today.isBefore(entity.getEffectiveDate())) {
            return false;
        }
        if (entity.getExpireDate() != null && today.isAfter(entity.getExpireDate())) {
            return false;
        }
        return true;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgConfigFlag toggleFlag(BookingSpaceDtos.ConfigFlagToggleRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String flagKey = request.getFlagKey().trim();
        BkgConfigFlag entity = configFlagMapper.selectOne(new LambdaQueryWrapper<BkgConfigFlag>()
                .eq(BkgConfigFlag::getFlagKey, flagKey)
                .last("LIMIT 1"));
        if (entity == null) {
            entity = new BkgConfigFlag();
            entity.setTenantId(tenantId);
            entity.setFlagKey(flagKey);
            entity.setFlagName(flagKey);
            entity.setEnabled(Boolean.TRUE.equals(request.getEnabled()) ? 1 : 0);
            entity.setEffectiveDate(request.getEffectiveDate());
            entity.setExpireDate(request.getExpireDate());
            entity.setDescription(request.getDescription());
            configFlagMapper.insert(entity);
        } else {
            entity.setEnabled(Boolean.TRUE.equals(request.getEnabled()) ? 1 : 0);
            entity.setEffectiveDate(request.getEffectiveDate());
            entity.setExpireDate(request.getExpireDate());
            if (request.getDescription() != null) {
                entity.setDescription(request.getDescription());
            }
            configFlagMapper.updateById(entity);
        }

        // 写入后主动删除当日与历史兼容缓存键，确保多实例一致性
        try {
            redisTemplate.delete(buildCacheKey(tenantId, LocalDate.now(), flagKey));
            redisTemplate.delete("booking:flag:" + tenantId + ":" + flagKey);
        } catch (Exception ex) {
            log.warn("失效订舱开关 Redis 缓存失败: flagKey={}, err={}", flagKey, ex.getMessage());
        }
        return entity;
    }

    static String buildCacheKey(Long tenantId, LocalDate date, String flagKey) {
        return "booking:flag:" + tenantId + ":" + date + ":" + flagKey;
    }
}
