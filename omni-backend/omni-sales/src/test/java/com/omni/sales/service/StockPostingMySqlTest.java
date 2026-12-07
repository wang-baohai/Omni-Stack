package com.omni.sales.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.mqlog.posting.StockPostingEvent;
import com.omni.sales.mapper.SalFulfillmentMapper;
import com.omni.sales.mapper.SalStockPostingMapper;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 使用隔离 MySQL 验证本域实际来源、收件原子性和过账结果。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "sales")
class StockPostingMySqlTest {

    private long tenant;
    private JdbcTemplate jdbc;
    private TransactionTemplate transactions;
    private SalStockPostingService service;

    @BeforeEach
    void connectFixture() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_sales?"));
        assertTrue(user != null && user.matches("ef_r_sales_[0-9a-f]{8}"));
        var dataSource = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(dataSource);
        assertEquals("erp_fix_sales", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("projection-fixture", new SpringManagedTransactionFactory(), dataSource));
        configuration.addMappers("com.omni.sales.mapper");
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        service = new SalStockPostingService(session.getMapper(SalFulfillmentMapper.class),
                session.getMapper(SalStockPostingMapper.class), new ObjectMapper());
    }

    @Test
    void replaysAnEarlyEventAndKeepsThePostedVoucherWhenFailureArrivesLate() {
        var failed = receipt("r04-early-failure", "FAILED", null, "2026-11-19T10:00:00");
        assertThrows(BusinessException.class, () -> consume(failed, false));
        assertEquals(0, inboxCount());

        jdbc.update("""
                INSERT INTO sal_fulfillment
                    (tenant_id, order_id, order_line_id, action_type, action_id, quantity, status, inventory_ref_id)
                VALUES (?, 91, 92, 'DELIVER', 'ERP-FIX-R04-DELIVER', 1, 'POSTED', 1000000000000403001)
                """, tenant);
        long fulfillment = jdbc.queryForObject("SELECT id FROM sal_fulfillment WHERE tenant_id = ?", Long.class, tenant);
        consume(failed, false);
        assertEquals("FAILED", service.byFulfillments(tenant, List.of(fulfillment)).get(fulfillment).getFirst().financeStatus());

        var stock = new LinkedHashMap<String, Object>();
        stock.put("eventId", "r04-c04-legacy");
        stock.put("tenantId", tenant);
        stock.put("sourceDomain", "SALES");
        stock.put("sourceActionId", "ERP-FIX-R04-DELIVER");
        stock.put("sourceDocumentId", "SO-91");
        stock.put("movementType", "ISSUE");
        stock.put("movementId", "1000000000000403001");
        consume(stock, true);
        consume(stock, true);

        var succeeded = receipt("r04-succeeded", "POSTED", "1000000000000403002", "2026-11-19T10:01:00");
        consume(succeeded, false);
        consume(receipt("r04-late-failure", "FAILED", null, "2026-11-19T10:02:00"), false);
        var result = service.byFulfillments(tenant, List.of(fulfillment)).get(fulfillment).getFirst();
        assertEquals("POSTED", result.financeStatus());
        assertEquals(1000000000000403001L, result.movementId());
        assertEquals(1000000000000403002L, result.voucherId());
        assertEquals("2026-11", result.periodCode());
        assertNull(result.failureCode());

        assertTrue(service.byFulfillments(tenant + 1_000_000_000L, List.of(fulfillment)).isEmpty());
        succeeded.put("voucherId", "1000000000000403004");
        assertThrows(BusinessException.class, () -> consume(succeeded, false));
        assertEquals(4, inboxCount());
        assertEquals("POSTED", jdbc.queryForObject("SELECT status FROM sal_fulfillment WHERE tenant_id = ?", String.class, tenant));
    }

    @Test
    void closingRequiresCostReceiptsOnlyForScopedPostedFulfillment() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate cutoff = LocalDate.of(2026, 11, 30);
        String entity = "LE-CL-01";
        long order = order(entity, 91);
        long foreignOrder = order("OTHER-ENTITY", 92);
        fulfillment(order, "DELIVER", "ERP-FIX-R04-DELIVER", cutoff, 100, 1000000000000503010L);
        fulfillment(order, "RETURN", "ERP-CL-SALES-RETURN", cutoff, 20, 1000000000000503011L);
        fulfillment(order, "RETURN", "ERP-CL-ZERO-COST", cutoff, 0, 1000000000000503012L);
        fulfillment(order, "DELIVER", "ERP-CL-SALES-OLD", from.minusDays(1), 100, 1000000000000503013L);
        fulfillment(order, "DELIVER", "ERP-CL-SALES-NEXT", cutoff.plusDays(1), 100, 1000000000000503014L);
        fulfillment(foreignOrder, "DELIVER", "ERP-CL-SALES-FOREIGN", cutoff, 100, 1000000000000503015L);

        var missing = service.closingStockActions(tenant, entity, from, cutoff).progress();
        assertEquals(3, missing.actionCount());
        assertEquals(2, missing.pendingCount());
        assertEquals("DELIVER:ERP-FIX-R04-DELIVER", missing.firstPendingAction());
        consume(receipt("cl-sales-cost", "POSTED", "1000000000000503016", "2026-11-30T10:01:00"), false);
        var partial = service.closingStockActions(tenant, entity, from, cutoff).progress();
        assertEquals(1, partial.pendingCount());
        assertEquals("RETURN:ERP-CL-SALES-RETURN", partial.firstPendingAction());
        var restored = receipt("cl-sales-return", "POSTED", "1000000000000503017", "2026-11-30T10:02:00");
        restored.put("sourceActionId", "ERP-CL-SALES-RETURN");
        restored.put("postingType", "SALES_RETURN");
        consume(restored, false);
        var complete = service.closingStockActions(tenant, entity, from, cutoff).progress();
        assertEquals(0, complete.pendingCount());
        assertNotEquals(partial.watermark(), complete.watermark());
        assertEquals(1, service.closingStockActions(tenant, entity, null, cutoff).progress().pendingCount());
        assertEquals(1, service.closingStockActions(tenant, "OTHER-ENTITY", from, cutoff).progress().actionCount());
        assertEquals(0, service.closingStockActions(tenant + 1_000_000_000L, entity, from, cutoff).progress().actionCount());
    }

    @Test
    void closingUsesTheVerifiedInventoryDateForLegacyFulfillment() {
        LocalDate cutoff = LocalDate.of(2026, 11, 30);
        String entity = "LE-CL-01";
        String action = "ERP-CL-LEGACY-DATE";
        long order = order(entity, 91);
        long movement = 1000000000000503030L;
        fulfillment(order, "DELIVER", action, null, 0, movement);
        jdbc.update("UPDATE sal_fulfillment SET create_time=? WHERE tenant_id=? AND action_id=?",
                cutoff.plusDays(1).atStartOfDay(), tenant, action);

        var uncertain = service.closingStockActions(tenant, entity, null, cutoff).progress();
        assertEquals(1, uncertain.pendingCount());
        var receipt = Map.<String, Object>of("eventType", "inventory.stock-movement.confirmed.v1",
                "eventId", "cl-legacy-date", "tenantId", tenant, "sourceDomain", "SALES",
                "sourceActionId", action, "sourceDocumentId", "SO-" + order, "movementType", "ISSUE",
                "movementId", Long.toString(movement), "businessDate", cutoff + " 23:59:00");
        consume(receipt, true);

        var actual = service.closingStockActions(tenant, entity, null, cutoff).progress();
        assertEquals(1, actual.actionCount());
        assertEquals(0, actual.pendingCount());
        assertNotEquals(uncertain.watermark(), actual.watermark());
        var prior = service.closingStockActions(tenant, entity, null, cutoff.minusDays(1)).progress();
        assertEquals(0, prior.actionCount());
        assertEquals("0".repeat(64), prior.watermark());
        assertNull(jdbc.queryForObject("SELECT business_date FROM sal_fulfillment WHERE tenant_id=? AND action_id=?",
                LocalDate.class, tenant, action));
    }

    private long order(String entity, long quote) {
        jdbc.update("""
                INSERT INTO sal_order (tenant_id, legal_entity_code, quote_id, opportunity_id, partner_id, order_no,
                    currency_code, total_amount, confirm_request_id)
                VALUES (?, ?, ?, 1, 1, ?, 'CNY', 120.00, ?)
                """, tenant, entity, quote, "ERP-CL-SO-" + quote, "ERP-CL-SO-REQUEST-" + quote);
        return jdbc.queryForObject("SELECT id FROM sal_order WHERE tenant_id=? AND quote_id=?", Long.class, tenant, quote);
    }

    private void fulfillment(long order, String actionType, String action, LocalDate date, int value, long movement) {
        jdbc.update("""
                INSERT INTO sal_fulfillment (tenant_id, order_id, order_line_id, action_type, action_id, quantity, status,
                    inventory_ref_id, business_date, value)
                VALUES (?, ?, 1, ?, ?, 1, 'POSTED', ?, ?, ?)
                """, tenant, order, actionType, action, movement, date, value);
    }

    private int inboxCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM sal_stock_posting_inbox WHERE tenant_id = ?", Integer.class, tenant);
    }

    private void consume(Map<String, Object> payload, boolean stock) {
        transactions.executeWithoutResult(status -> service.receive(
                stock ? StockPostingEvent.stock(payload, true) : StockPostingEvent.finance(payload, true), payload));
    }

    private Map<String, Object> receipt(String event, String status, String voucher, String time) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", "finance.posting.result.v1");
        payload.put("eventId", event);
        payload.put("tenantId", Long.toString(tenant));
        payload.put("sourceDomain", "SALES");
        payload.put("sourceActionId", "ERP-FIX-R04-DELIVER");
        payload.put("postingType", "SALES_COGS");
        payload.put("status", status);
        payload.put("occurredAt", time);
        payload.put("period", "2026-11");
        payload.put("voucherId", voucher);
        payload.put("failureCode", voucher == null ? "PERIOD_NOT_OPEN" : null);
        return payload;
    }
}
