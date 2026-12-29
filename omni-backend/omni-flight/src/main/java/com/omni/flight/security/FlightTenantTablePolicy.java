package com.omni.flight.security;

import com.omni.common.service.persistence.TenantTablePolicy;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 运力与航班动态租户表边界：仅拦截 flt_ 前缀业务表，放行 sys_mq_message 供跨租户中继扫描。
 *
 * @author Omni-Stack Team
 */
@Component
public class FlightTenantTablePolicy implements TenantTablePolicy {

    /** {@inheritDoc} */
    @Override
    public boolean appliesTo(String tableName) {
        return tableName != null && tableName.toLowerCase(Locale.ROOT).startsWith("flt_");
    }
}
