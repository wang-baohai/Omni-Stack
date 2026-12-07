package com.omni.master.security;

import com.omni.common.service.persistence.TenantTablePolicy;
import org.springframework.stereotype.Component;

/**
 * 主数据服务租户表边界，只允许公共 Starter 拦截本模块领域表。
 *
 * <p>由 @omni-stack/cli 0.6.1 生成，模板版本 1.5.1。</p>
 *
 * @author Omni-Stack Team
 */
@Component
public class MasterTenantTablePolicy implements TenantTablePolicy {

    /** {@inheritDoc} */
    @Override
    public boolean appliesTo(String tableName) {
        return tableName != null && tableName.toLowerCase().startsWith("md_");
    }
}
