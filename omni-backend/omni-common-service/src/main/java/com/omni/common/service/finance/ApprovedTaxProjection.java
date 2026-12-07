package com.omni.common.service.finance;

import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.observability.InboxMetrics;
import io.micrometer.core.instrument.Metrics;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 单据服务在自有 Schema 中保存财务发布的、指定来源方向的配置版本。 */
public final class ApprovedTaxProjection {
    private static final String SELECT_VERSION = """
            SELECT payload_json FROM erp_tax_configuration_projection
            WHERE tenant_id = ? AND configuration_id = ?
            """;

    private final String direction;
    private final String consumer;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    /** 使用当前来源服务的数据源和本地配置投影。 */
    public ApprovedTaxProjection(String direction, JdbcTemplate jdbc, ObjectMapper json) {
        this.direction = direction;
        this.consumer = "erp-tax-configuration-" + direction.toLowerCase(java.util.Locale.ROOT);
        this.jdbc = jdbc;
        this.json = json;
    }

    /** 应用单一方向的已批准版本，同键冲突保留原版本并交由现有消息恢复流程处理。 */
    public void receive(Map<String, Object> raw) {
        try {
            var event = json.convertValue(raw, TaxConfigurationContracts.Published.class);
            var version = event.configuration();
            if (!TaxConfigurationContracts.EVENT_TYPE.equals(event.eventType())
                    || !TaxConfigurationContracts.PRODUCER.equals(event.producer())
                    || event.tenantId() == null || event.tenantId() <= 0
                    || version == null || version.id() == null || version.id() <= 0
                    || !List.of("PURCHASE", "SALE").contains(version.direction())) {
                throw new IllegalArgumentException("税务配置事件身份或版本无效");
            }
            if (!direction.equals(version.direction())) {
                return;
            }
            jdbc.update("""
                    INSERT INTO erp_tax_configuration_projection
                      (tenant_id, configuration_id, legal_entity_code, currency_code,
                       effective_from, effective_through, payload_json)
                    VALUES (?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE configuration_id = configuration_id
                    """, event.tenantId(), version.id(), version.legalEntityCode(), version.currencyCode(),
                    version.effectiveFrom(), version.effectiveThrough(), json.writeValueAsString(version));
            if (!version.equals(find(event.tenantId(), version.id()))) {
                throw new IllegalStateException("税务配置投影与原财务版本冲突");
            }
            InboxMetrics.record(consumer, "success");
        } catch (RuntimeException exception) {
            InboxMetrics.record(consumer, "retry");
            throw exception;
        }
    }

    /** 查找来源服务已经接收、在单据日期有效的配置。 */
    public List<TaxConfigurationContracts.Version> active(Long tenant, String entity, String currency, LocalDate date) {
        return jdbc.queryForList("""
                        SELECT payload_json FROM erp_tax_configuration_projection
                        WHERE tenant_id = ? AND legal_entity_code = ? AND currency_code = ?
                          AND effective_from <= ? AND effective_through >= ?
                        ORDER BY configuration_id
                        """, String.class, tenant, entity, currency, date, date)
                .stream().map(value -> json.readValue(value, TaxConfigurationContracts.Version.class)).toList();
    }

    /** 对明确选择配置的行冻结金额。兼容没有选择配置的历史路径。 */
    public String freeze(Long tenant, Long versionId, String entity, String currency, LocalDate date, BigDecimal net) {
        if (versionId == null) {
            return null;
        }
        try {
            var snapshot = TaxConfigurationContracts.Snapshot.estimate(find(tenant, versionId), entity, currency,
                    direction, date, net);
            String data = json.writeValueAsString(snapshot);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        metric("frozen");
                    }
                });
            }
            return data;
        } catch (BusinessException exception) {
            metric("rejected");
            throw exception;
        }
    }

    /** 解码单据所有服务保存在该行的原快照。 */
    public TaxConfigurationContracts.Snapshot snapshot(String data) {
        return data == null ? null : json.readValue(data, TaxConfigurationContracts.Snapshot.class);
    }

    /** 关联补货草稿保留原版本，并按新行金额重新计算估算值。 */
    public String inherit(String data, BigDecimal net) {
        var frozen = snapshot(data);
        return frozen == null ? null : json.writeValueAsString(frozen.withNetAmount(net));
    }

    /** 校验首次确定业务动作时，该版本仍适用于单据日期。 */
    public void requireEffective(String data, LocalDate date) {
        var frozen = snapshot(data);
        if (frozen != null && !frozen.configuration().effectiveOn(date)) {
            metric("rejected");
            throw new BusinessException(409, "单据行税务配置已超出批准的生效窗口");
        }
    }

    private void metric(String result) {
        Metrics.counter("omni.erp.tax.snapshot", "direction", direction, "result", result).increment();
    }

    private TaxConfigurationContracts.Version find(Long tenant, Long id) {
        return jdbc.queryForList(SELECT_VERSION, String.class, tenant, id).stream().findFirst()
                .map(value -> json.readValue(value, TaxConfigurationContracts.Version.class)).orElse(null);
    }
}
