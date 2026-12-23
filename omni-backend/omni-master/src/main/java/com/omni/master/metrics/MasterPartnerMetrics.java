package com.omni.master.metrics;

import com.omni.master.mapper.MdMatchReviewMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 主数据同步与客商治理领域指标（固定低基数标签，严禁携带客商 ID/单号）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
public class MasterPartnerMetrics {

    private final MeterRegistry registry;
    private final MdMatchReviewMapper matchReviewMapper;

    /**
     * 注册指标与零值基线。
     *
     * @param registry          指标注册器
     * @param matchReviewMapper 映射复核 Mapper（待复核计数）
     */
    public MasterPartnerMetrics(MeterRegistry registry, MdMatchReviewMapper matchReviewMapper) {
        this.registry = registry;
        this.matchReviewMapper = matchReviewMapper;
        for (String domain : new String[]{"CRM", "SRM", "PROCUREMENT"}) {
            for (String action : new String[]{"processed", "duplicate", "review", "error"}) {
                registry.counter("omni_master_partner_sync_total", "domain", domain, "action", action);
            }
        }
        for (String mode : new String[]{"DIRECT", "APPROVAL"}) {
            for (String result : new String[]{"SUBMITTED", "APPROVED", "REJECTED", "CANCELLED"}) {
                registry.counter("omni_master_partner_change_total", "mode", mode, "result", result);
            }
        }
        Gauge.builder("omni_master_partner_review_pending", this, MasterPartnerMetrics::pendingReviewCount)
                .description("待人工复核的来源映射数量")
                .register(registry);
    }

    /**
     * 累计一次上游同步事件。
     *
     * @param domain 来源域
     * @param action 结果动作
     */
    public void sync(String domain, String action) {
        String safeDomain = domain == null ? "UNKNOWN" : domain.toUpperCase(Locale.ROOT);
        String safeAction = action == null ? "unknown" : action.toLowerCase(Locale.ROOT);
        registry.counter("omni_master_partner_sync_total", "domain", safeDomain, "action", safeAction).increment();
    }

    /**
     * 累计一次客商变更治理动作。
     *
     * @param mode   治理模式
     * @param result 结果
     */
    public void change(String mode, String result) {
        String safeMode = mode == null ? "APPROVAL" : mode.toUpperCase(Locale.ROOT);
        String safeResult = result == null ? "SUBMITTED" : result.toUpperCase(Locale.ROOT);
        registry.counter("omni_master_partner_change_total", "mode", safeMode, "result", safeResult).increment();
    }

    /** 跨租户查询待人工复核数量（失败时降级为 0，避免拖垮 Prometheus 抓取端点）。 */
    private double pendingReviewCount() {
        try {
            return matchReviewMapper.countAllPendingReviewsAcrossTenants();
        } catch (RuntimeException exception) {
            log.debug("读取待复核数量失败: {}", exception.getMessage());
            return 0D;
        }
    }
}
