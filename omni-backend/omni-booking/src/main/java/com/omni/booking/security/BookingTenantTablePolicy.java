package com.omni.booking.security;

import com.omni.common.service.persistence.TenantTablePolicy;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 订舱租户表边界：仅拦截 bkg_ 前缀业务表，放行 sys_mq_message 供跨租户 Outbox 中继扫描。
 *
 * @author Omni-Stack Team
 */
@Component
public class BookingTenantTablePolicy implements TenantTablePolicy {

    /** {@inheritDoc} */
    @Override
    public boolean appliesTo(String tableName) {
        return tableName != null && tableName.toLowerCase(Locale.ROOT).startsWith("bkg_");
    }
}
