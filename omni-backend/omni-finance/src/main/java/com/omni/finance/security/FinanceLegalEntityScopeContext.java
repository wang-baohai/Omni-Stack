package com.omni.finance.security;

import java.util.Collections;
import java.util.Set;

/**
 * 财务服务当前请求已授权的我方法人编码上下文。
 * <p>配合 {@link FinanceDataPermissionHandler} 对信控资金池、流水、额度申请、账期规则与客商汇率
 * 执行法人级行权限隔离，必须在 {@code finally} 块中调用 {@link #clear()} 或恢复旧快照。</p>
 *
 * @author Omni-Stack Team
 */
public final class FinanceLegalEntityScopeContext {

    private static final ThreadLocal<Set<String>> CONTEXT = new ThreadLocal<>();

    private FinanceLegalEntityScopeContext() {
    }

    /**
     * 设置当前线程允许访问的我方法人编码集合。
     *
     * @param codes 法人编码集合；传入 {@code null} 表示未绑定
     */
    public static void set(Set<String> codes) {
        if (codes == null) {
            CONTEXT.remove();
            return;
        }
        CONTEXT.set(codes.isEmpty() ? Collections.emptySet() : Set.copyOf(codes));
    }

    /**
     * 读取当前线程已绑定的法人编码集合，未绑定返回 {@code null}。
     *
     * @return 不可变法人编码集合或 {@code null}
     */
    public static Set<String> get() {
        return CONTEXT.get();
    }

    /**
     * 判断当前线程是否可维护指定法人的财务参数。
     * <p>未绑定法人集合（系统全量或非受限请求）时放行；受限请求必须精确命中已授权法人编码，
     * 空编码（租户级共享规则）与通配符均不放行。</p>
     *
     * @param legalEntityCode 目标法人编码
     * @return {@code true} 表示可维护
     */
    public static boolean permits(String legalEntityCode) {
        Set<String> allowed = CONTEXT.get();
        if (allowed == null) {
            return true;
        }
        return legalEntityCode != null && !legalEntityCode.isBlank() && !"*".equals(legalEntityCode)
                && allowed.contains(legalEntityCode);
    }

    /**
     * 清理当前线程上下文，防止线程复用泄漏。
     */
    public static void clear() {
        CONTEXT.remove();
    }
}
