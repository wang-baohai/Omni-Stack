package com.omni.pricing.security;

import com.omni.common.service.persistence.TenantTablePolicy;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 产品、运价与票证租户表边界：仅拦截 prc_ 前缀业务表，放行 sys_mq_message 供跨租户中继扫描。
 *
 * @author Omni-Stack Team
 */
@Component
public class PricingTenantTablePolicy implements TenantTablePolicy {

    /** {@inheritDoc} */
    @Override
    public boolean appliesTo(String tableName) {
        return tableName != null && tableName.toLowerCase(Locale.ROOT).startsWith("prc_");
    }
}
