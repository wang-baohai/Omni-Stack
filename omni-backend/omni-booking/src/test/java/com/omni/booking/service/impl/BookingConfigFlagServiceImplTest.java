package com.omni.booking.service.impl;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgConfigFlag;
import com.omni.booking.mapper.BkgConfigFlagMapper;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 订舱开关缓存读写、生效日期窗口与写删一致性单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingConfigFlagServiceImplTest {

    @Mock
    private BkgConfigFlagMapper configFlagMapper;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    @InjectMocks
    private BookingConfigFlagServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void isEnabledShouldReadThroughRedisAndToggleShouldEvictCache() {
        String todayKey = BookingConfigFlagServiceImpl.buildCacheKey(1L, LocalDate.now(), BookingSpaceDtos.FLAG_FLIGHT_DEP_SS);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(todayKey)).thenReturn(null);
        BkgConfigFlag row = new BkgConfigFlag();
        row.setId(1L);
        row.setFlagKey(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS);
        row.setEnabled(1);
        when(configFlagMapper.selectOne(any())).thenReturn(row);

        assertThat(service.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)).isTrue();
        verify(valueOps).set(eq(todayKey), eq("1"), any(Duration.class));

        BookingSpaceDtos.ConfigFlagToggleRequest toggle = new BookingSpaceDtos.ConfigFlagToggleRequest();
        toggle.setFlagKey(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS);
        toggle.setEnabled(false);
        service.toggleFlag(toggle);

        verify(configFlagMapper).updateById(any(BkgConfigFlag.class));
        verify(redisTemplate).delete(todayKey);
    }

    @Test
    void evaluateEnabledOnDateShouldRespectEffectiveAndExpireWindow() {
        BkgConfigFlag flag = new BkgConfigFlag();
        flag.setEnabled(1);
        flag.setEffectiveDate(LocalDate.of(2026, 5, 1));
        flag.setExpireDate(LocalDate.of(2026, 5, 31));

        assertThat(BookingConfigFlagServiceImpl.evaluateEnabledOnDate(flag, LocalDate.of(2026, 4, 30))).isFalse();
        assertThat(BookingConfigFlagServiceImpl.evaluateEnabledOnDate(flag, LocalDate.of(2026, 5, 15))).isTrue();
        assertThat(BookingConfigFlagServiceImpl.evaluateEnabledOnDate(flag, LocalDate.of(2026, 6, 1))).isFalse();
    }
}
