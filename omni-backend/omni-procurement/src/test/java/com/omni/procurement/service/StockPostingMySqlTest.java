package com.omni.procurement.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.mqlog.posting.StockPostingEvent;
import com.omni.common.mqlog.posting.StockPostingEvent.SourceKind;
import com.omni.procurement.mapper.ProcEventInboxMapper;
import com.omni.procurement.mapper.ProcStockPostingMapper;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 使用隔离 MySQL 验证本域实际来源、收件原子性和过账结果。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "procurement")
class StockPostingMySqlTest {

    private long tenant;
    private JdbcTemplate jdbc;
    private TransactionTemplate transactions;
    private ProcStockPostingService service;

    @BeforeEach
    void connectFixture() {
        String schema = System.getenv("OMNI_ERP_TEST_SCHEMA");
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue("erp_fix_procurement".equals(schema) || "omni_procurement".equals(schema));
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/" + schema + "?"));
        assertTrue(user != null && user.matches("ef_r_procurement_[0-9a-f]{8}"));
        var dataSource = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(dataSource);
        assertEquals(schema, jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("projection-fixture", new SpringManagedTransactionFactory(), dataSource));
        configuration.addMappers("com.omni.procurement.mapper");
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        service = new ProcStockPostingService(session.getMapper(ProcStockPostingMapper.class),
                session.getMapper(ProcEventInboxMapper.class), new ObjectMapper());
    }

    @Test
    void keepsReceiptAndReturnProjectionsWithVerifiedParents() {
        jdbc.update("""
                INSERT INTO proc_goods_receipt
                    (tenant_id, gr_no, po_id, receiver_user_id, receive_time, status, owner_user_id, owner_unit_id)
                VALUES (?, 'ERP-FIX-R04-GR', 11, 1, CURRENT_TIMESTAMP, 'CONFIRMED', 1, 1)
                """, tenant);
        long document = jdbc.queryForObject("SELECT id FROM proc_goods_receipt WHERE tenant_id = ?", Long.class, tenant);
        jdbc.update("""
                INSERT INTO proc_goods_receipt_line
                    (tenant_id, goods_receipt_id, line_no, po_line_id, material_id, material_code, material_name,
                     category_code, unit, ordered_quantity, received_quantity, quality_status)
                VALUES (?, ?, 1, 12, 13, 'R04-MAT', '夹具物料', 'R04', '件', 2, 2, 'PASS')
                """, tenant, document);
        long line = jdbc.queryForObject("SELECT id FROM proc_goods_receipt_line WHERE tenant_id = ?", Long.class, tenant);

        consume(stock("r04-received", line + ":RECEIPT", Long.toString(document), line,
                "RECEIPT_PENDING", "1000000000000403100"), true);
        var release = stock("r04-released", line + ":RELEASE", Long.toString(document), line,
                "RELEASE", "1000000000000403101");
        consume(release, true);
        consume(release, true);
        consume(finance("r04-purchase-posted", "PROCUREMENT", line + ":RELEASE", "GOODS_RECEIPT_ACCRUAL",
                "1000000000000403102"), false);
        var receipts = service.bySources(tenant, SourceKind.PURCHASE_RECEIPT_LINE, List.of(line)).get(line);
        assertEquals(2, receipts.size());
        assertEquals("NOT_APPLICABLE", receipts.getFirst().financeStatus());
        assertEquals("POSTED", receipts.getLast().financeStatus());
        assertEquals(1000000000000403101L, receipts.getLast().movementId());
        assertEquals(1000000000000403102L, receipts.getLast().voucherId());

        var wrong = new LinkedHashMap<>(release);
        wrong.put("eventId", "r04-wrong-parent");
        wrong.put("sourceDocumentId", Long.toString(document + 1));
        assertThrows(BusinessException.class, () -> consume(wrong, true));
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM proc_event_inbox WHERE tenant_id = ?", Integer.class, tenant));

        jdbc.update("""
                INSERT INTO proc_purchase_return
                    (tenant_id, return_no, po_id, receipt_id, receipt_line_id, po_line_id, material_id, material_code,
                     material_name, unit, legal_entity_code, warehouse_code, quantity, reason, status, request_id,
                     owner_user_id, owner_unit_id)
                VALUES (?, 'ERP-FIX-R04-RETURN-NO', 11, ?, ?, 12, 13, 'R04-MAT', '夹具物料', '件',
                        'LE-PILOT-01', 'WH-PILOT-01', 1, '夹具退货', 'REQUESTED', 'ERP-FIX-R04-RETURN', 1, 1)
                """, tenant, document, line);
        long returned = jdbc.queryForObject("SELECT id FROM proc_purchase_return WHERE tenant_id = ?", Long.class, tenant);
        var reversal = stock("r04-returned", "ERP-FIX-R04-RETURN", "ERP-FIX-R04-RETURN-NO", line,
                "REVERSAL", "1000000000000403103");
        reversal.put("postingContract", "C-14");
        consume(reversal, true);
        consume(finance("r04-return-posted", "PROCUREMENT_RETURN", "ERP-FIX-R04-RETURN", "PURCHASE_RETURN",
                "1000000000000403104"), false);
        var result = service.bySources(tenant, SourceKind.PURCHASE_RETURN, List.of(returned)).get(returned).getFirst();
        assertEquals("POSTED", result.financeStatus());
        assertEquals(1000000000000403103L, result.movementId());
        assertEquals(1000000000000403104L, result.voucherId());
        assertEquals("REQUESTED", jdbc.queryForObject("SELECT status FROM proc_purchase_return WHERE tenant_id = ?", String.class, tenant));
        assertTrue(service.bySources(tenant + 1_000_000_000L, SourceKind.PURCHASE_RETURN, List.of(returned)).isEmpty());
    }

    @Test
    void closingCountsSourceActionsBeforeTheFirstProjectionAndUsesMatchedReceipts() {
        String entity = "LE-CL-01";
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate cutoff = LocalDate.of(2026, 11, 30);
        jdbc.update("""
                INSERT INTO proc_purchase_order (tenant_id, po_no, source_type, legal_entity_code, supplier_id,
                    supplier_name_snapshot, title, total_amount, currency_code, status, delivery_address,
                    contact_name, contact_phone, owner_user_id, owner_unit_id)
                VALUES (?, 'ERP-CL-PO', 'DIRECT', ?, 1, '夹具供应商', '夹具订单', 5.0040, 'CNY', 'CONFIRMED',
                    '夹具地址', '夹具联系人', 'fixture', 1, 1)
                """, tenant, entity);
        long order = jdbc.queryForObject("SELECT id FROM proc_purchase_order WHERE tenant_id=?", Long.class, tenant);
        long priced = orderLine(order, 1, "5.0000");
        long roundsToZero = orderLine(order, 2, "0.0040");
        var received = receiptLine(order, priced, "ERP-CL-PASS", cutoff, "PASS");
        var pending = receiptLine(order, priced, "ERP-CL-QC", cutoff, "PENDING");
        var zero = receiptLine(order, roundsToZero, "ERP-CL-ZERO", cutoff, "PASS");
        receiptLine(order, priced, "ERP-CL-OLD", from.minusDays(1), "PASS");
        receiptLine(order, priced, "ERP-CL-LATER", cutoff.plusDays(1), "PASS");
        jdbc.update("""
                INSERT INTO proc_purchase_return
                    (tenant_id, return_no, po_id, receipt_id, receipt_line_id, po_line_id, material_id, material_code,
                     material_name, unit, legal_entity_code, warehouse_code, quantity, reason, status, request_id,
                     owner_user_id, owner_unit_id, create_time)
                VALUES (?, 'ERP-CL-RETURN-NO', ?, ?, ?, ?, 13, 'CL-MAT', '夹具物料', '件', ?, 'WH-PILOT-01',
                        1, '夹具退货', 'REQUESTED', 'ERP-CL-RETURN', 1, 1, ?)
                """, tenant, order, received.document(), received.line(), priced, entity, cutoff.atTime(23, 59));

        var missing = service.closingStockActions(tenant, entity, from, cutoff).progress();
        assertEquals(4, missing.actionCount());
        assertEquals(4, missing.pendingCount());
        assertEquals("PURCHASE_RETURN:ERP-CL-RETURN", missing.firstPendingAction());
        assertTrue(missing.watermark().matches("[0-9a-f]{64}"));

        consume(stock("cl-pending", pending.line() + ":RECEIPT", Long.toString(pending.document()),
                pending.line(), "RECEIPT_PENDING", "1000000000000503001"), true);
        consume(stock("cl-available-zero", zero.line() + ":RECEIPT", Long.toString(zero.document()),
                zero.line(), "RECEIPT_AVAILABLE", "1000000000000503002"), true);
        consume(stock("cl-release", received.line() + ":RELEASE", Long.toString(received.document()),
                received.line(), "RELEASE", "1000000000000503003"), true);
        var partial = service.closingStockActions(tenant, entity, from, cutoff).progress();
        assertEquals(2, partial.pendingCount());
        assertNotEquals(missing.watermark(), partial.watermark());

        consume(finance("cl-posted", "PROCUREMENT", received.line() + ":RELEASE", "GOODS_RECEIPT_ACCRUAL",
                "1000000000000503004"), false);
        consume(finance("cl-return-finance", "PROCUREMENT_RETURN", "ERP-CL-RETURN", "PURCHASE_RETURN",
                "1000000000000503005"), false);
        assertEquals(1, service.closingStockActions(tenant, entity, from, cutoff).progress().pendingCount());
        jdbc.update("""
                UPDATE proc_purchase_return SET status='CONFIRMED', inventory_movement_id=1000000000000503006, value=5.00
                WHERE tenant_id=? AND request_id='ERP-CL-RETURN'
                """, tenant);
        var complete = service.closingStockActions(tenant, entity, from, cutoff).progress();
        assertEquals(4, complete.actionCount());
        assertEquals(0, complete.pendingCount());
        assertEquals(complete, service.closingStockActions(tenant, entity, from, cutoff).progress());
        assertEquals(1, service.closingStockActions(tenant, entity, null, cutoff).progress().pendingCount());
        var outside = service.closingStockActions(tenant, "OTHER-ENTITY", from, cutoff).progress();
        assertEquals(0, outside.actionCount());
        assertEquals("0".repeat(64), outside.watermark());
    }

    private long orderLine(long order, long lineNo, String unitPrice) {
        jdbc.update("""
                INSERT INTO proc_purchase_order_line (tenant_id, po_id, line_no, material_id, material_code,
                    material_name, category_code, unit, quantity, unit_price, total_price)
                VALUES (?, ?, ?, 13, 'CL-MAT', '夹具物料', 'CL', '件', 1, ?, ?)
                """, tenant, order, lineNo, unitPrice, unitPrice);
        return jdbc.queryForObject("SELECT id FROM proc_purchase_order_line WHERE tenant_id=? AND po_id=? AND line_no=?",
                Long.class, tenant, order, lineNo);
    }

    private ReceiptLine receiptLine(long order, long orderLine, String number, LocalDate date, String quality) {
        jdbc.update("""
                INSERT INTO proc_goods_receipt (tenant_id, gr_no, po_id, receiver_user_id, receive_time,
                    status, owner_user_id, owner_unit_id)
                VALUES (?, ?, ?, 1, ?, 'CONFIRMED', 1, 1)
                """, tenant, number, order, date.atTime(23, 59));
        long document = jdbc.queryForObject("SELECT id FROM proc_goods_receipt WHERE tenant_id=? AND gr_no=?",
                Long.class, tenant, number);
        jdbc.update("""
                INSERT INTO proc_goods_receipt_line (tenant_id, goods_receipt_id, line_no, po_line_id, material_id,
                    material_code, material_name, category_code, unit, ordered_quantity, received_quantity, quality_status)
                VALUES (?, ?, 1, ?, 13, 'CL-MAT', '夹具物料', 'CL', '件', 1, 1, ?)
                """, tenant, document, orderLine, quality);
        long line = jdbc.queryForObject("SELECT id FROM proc_goods_receipt_line WHERE tenant_id=? AND goods_receipt_id=?",
                Long.class, tenant, document);
        return new ReceiptLine(document, line);
    }

    private record ReceiptLine(long document, long line) {
    }

    private void consume(Map<String, Object> payload, boolean stock) {
        transactions.executeWithoutResult(status -> service.receive(
                stock ? StockPostingEvent.stock(payload, false) : StockPostingEvent.finance(payload, false), payload));
    }

    private Map<String, Object> stock(String eventId, String action, String document,
                                      long line, String movementType, String movementId) {
        return new LinkedHashMap<>(Map.of("eventType", "inventory.stock-movement.confirmed.v1",
                "eventId", eventId, "tenantId", Long.toString(tenant), "sourceDomain", "PROCUREMENT",
                "sourceActionId", action, "sourceDocumentId", document, "sourceLineId", Long.toString(line),
                "movementType", movementType, "movementId", movementId));
    }

    private Map<String, Object> finance(String eventId, String domain, String action, String type, String voucher) {
        return Map.of("eventType", "finance.posting.result.v1", "eventId", eventId, "tenantId", tenant,
                "sourceDomain", domain, "sourceActionId", action, "postingType", type, "status", "POSTED",
                "occurredAt", "2026-11-19T10:00:00", "period", "2026-11", "voucherId", voucher);
    }
}
