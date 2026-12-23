package com.omni.master.security;

import java.util.Collections;
import java.util.Set;

/**
 * 主数据服务当前请求已授权的法人身份上下文（供行级权限校验使用）。
 * <p>配合 {@code MasterDataPermissionHandler} 对法人及其下属业务对象执行隔离，
 * 必须在 {@code finally} 块中调用 {@link #clear()} 或恢复旧快照。</p>
 *
 * @author Omni-Stack Team
 */
public final class MasterLegalEntityScopeContext {

    private static final ThreadLocal<ScopeSnapshot> CONTEXT = new ThreadLocal<>();

    private MasterLegalEntityScopeContext() {
    }

    /**
     * 设置当前线程允许访问的法人快照。
     *
     * @param snapshot 法人快照；传入 {@code null} 表示未限制/未绑定
     */
    public static void set(ScopeSnapshot snapshot) {
        if (snapshot == null) {
            CONTEXT.remove();
            return;
        }
        CONTEXT.set(new ScopeSnapshot(
                snapshot.accessibleEntityIds() == null ? Collections.emptySet() : Set.copyOf(snapshot.accessibleEntityIds()),
                snapshot.accessibleEntityCodes() == null ? Collections.emptySet() : Set.copyOf(snapshot.accessibleEntityCodes())
        ));
    }

    /**
     * 读取当前线程的法人快照，未绑定返回 {@code null}。
     *
     * @return 法人快照或 {@code null}
     */
    public static ScopeSnapshot get() {
        return CONTEXT.get();
    }

    /**
     * 清理当前线程上下文，防止线程复用泄漏。
     */
    public static void clear() {
        CONTEXT.remove();
    }

    /**
     * 法人授权快照。
     *
     * @param accessibleEntityIds 可访问法人 ID 集合
     * @param accessibleEntityCodes 可访问法人编码集合
     */
    public record ScopeSnapshot(Set<Long> accessibleEntityIds, Set<String> accessibleEntityCodes) {
    }
}