package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.config.JacksonConfig;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.mqlog.mapper.SysMqMessageMapper;
import com.omni.common.mqlog.metrics.MqLogMetrics;
import com.omni.common.mqlog.template.ReliableMessageTemplate;
import com.omni.inventory.client.MasterInventoryIdentityClient;
import com.omni.inventory.controller.InternalInventoryController;
import com.omni.inventory.dto.InventoryOperationViews;
import com.omni.inventory.dto.InventoryRequests;
import com.omni.inventory.mapper.InvBatchMapper;
import com.omni.inventory.mapper.InvInboxEventMapper;
import com.omni.inventory.mapper.InvIssueValuationExceptionMapper;
import com.omni.inventory.mapper.InvProductionAllocationMapper;
import com.omni.inventory.mapper.InvReservationMapper;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvStocktakeMapper;
import com.omni.inventory.mapper.InvTransferMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.security.InventoryTenantTablePolicy;
import com.omni.inventory.service.InventoryIssueValuation;
import com.omni.inventory.service.InventoryReceiptService.ReceiptResult;
import com.omni.inventory.service.InventoryStockMovementPublisher;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 使用真实库存入口和同一隔离 MySQL 事务检验 C-04 和 C-14 入队。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "inventory")
class InventoryMovementMySqlTest {

    private static final String WAREHOUSE = "WH-FIX-R04";
    private static final String ENTITY = "LE-FIX-R04";
    private static final String SKU = "SKU-FIX-R04";
    private static final String RECEIPT_LINE = "1000000000000000412";
    private static final String RECEIPT = "1000000000000000411";
    private static final String PURCHASE_ORDER_LINE = "1000000000000000413";
    private static final String PURCHASE_RETURN = "ERP-FIX-R04-RETURN";
    private static final long ENTITY_ID = 1_000_000_000_000_000_401L;
    private static final long SKU_ID = 1_000_000_000_000_000_402L;
    private static final String C04_BINDING = "inventory-stock-movement-out-0";
    private static final String C14_BINDING = "inventory-supplier-return-out-0";

    private long tenant;
    private long warehouseId;
    private JdbcTemplate jdbc;
    private TransactionTemplate transactions;
    private TransactionTemplate productionTransactions;
    private ObjectMapper json;
    private InventoryReceiptServiceImpl receipts;
    private InventoryReturnServiceImpl returns;
    private InternalInventoryController production;
    private MasterInventoryIdentityClient master;

    @BeforeEach
    void connectIsolatedSchema() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_inventory?"));
        assertTrue(user != null && user.matches("ef_r_inventory_[0-9a-f]{8}"));
        UnpooledDataSource source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        assertEquals("erp_fix_inventory", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        var transactionManager = new DataSourceTransactionManager(source);
        transactions = new TransactionTemplate(transactionManager);
        productionTransactions = new TransactionTemplate(transactionManager);
        productionTransactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);
        warehouseId = 1_020_000_000_000_000_000L + tenant;
        jdbc.update("""
                INSERT INTO inv_warehouse (id, tenant_id, warehouse_code, warehouse_name, legal_entity_code)
                VALUES (?, ?, ?, 'ERP 修复夹具', ?)
                """, warehouseId, tenant, WAREHOUSE, ENTITY);

        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("inventory-fixture", new SpringManagedTransactionFactory(), source));
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        InventoryTenantTablePolicy tenantTables = new InventoryTenantTablePolicy();
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                return new LongValue(tenant);
            }

            @Override
            public boolean ignoreTable(String tableName) {
                return !tenantTables.appliesTo(tableName);
            }
        }));
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        configuration.addMappers("com.omni.inventory.mapper");
        configuration.addMapper(SysMqMessageMapper.class);
        SqlSessionTemplate session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));

        var beans = new DefaultListableBeanFactory();
        json = new JacksonConfig(beans.getBeanProvider(com.fasterxml.jackson.databind.Module.class),
                beans.getBeanProvider(tools.jackson.databind.JacksonModule.class)).objectMapper();
        var relay = new ReliableMessageTemplate(session.getMapper(SysMqMessageMapper.class), json, mock(MqLogMetrics.class));
        ReflectionTestUtils.setField(relay, "serviceName", "omni-inventory");
        master = mock(MasterInventoryIdentityClient.class);
        when(master.resolve(tenant, tenant, ENTITY, SKU)).thenReturn(R.ok(
                new MasterInventoryIdentityClient.Identity(tenant, ENTITY_ID, ENTITY, "EUR", SKU_ID, SKU)));
        var publisher = new InventoryStockMovementPublisher(relay, master);
        var warehouses = session.getMapper(InvWarehouseMapper.class);
        var balances = session.getMapper(InvStockBalanceMapper.class);
        var movements = session.getMapper(InvStockMovementMapper.class);
        var inbox = session.getMapper(InvInboxEventMapper.class);
        receipts = new InventoryReceiptServiceImpl(warehouses, movements, balances, inbox, json, publisher);
        returns = new InventoryReturnServiceImpl(warehouses, balances, movements, inbox, relay, json, publisher);
        var operations = new InventoryOperationsServiceImpl(warehouses, balances, movements,
                session.getMapper(InvReservationMapper.class), session.getMapper(InvStocktakeMapper.class),
                session.getMapper(InvTransferMapper.class), session.getMapper(InvBatchMapper.class),
                session.getMapper(InvProductionAllocationMapper.class), publisher,
                new InventoryIssueValuation(session.getMapper(InvIssueValuationExceptionMapper.class), transactionManager));
        production = new InternalInventoryController(receipts, operations, null, null, null);
    }

    @Test
    void releaseAndSupplierReturnKeepTheirSourceIdentityAndShareOneLocalCommit() throws Exception {
        var received = receiptEvent("received", "confirmed", "PENDING", "EUR");
        transactions.executeWithoutResult(status -> {
            receipts.applyEvent(received);
            assertEquals(1, movementCount());
            assertEquals(1, outboxCount());
            status.setRollbackOnly();
        });
        assertEquals(0, movementCount());
        assertEquals(0, outboxCount());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM inv_stock_balance WHERE tenant_id = ?", Integer.class, tenant));

        transactions.executeWithoutResult(status -> receipts.applyEvent(received));
        var released = receiptEvent("released", "quality-released", "PASS", "EUR");
        transactions.executeWithoutResult(status -> receipts.applyEvent(released));
        transactions.executeWithoutResult(status -> receipts.applyEvent(released));
        JsonNode release = payload(C04_BINDING, "PROCUREMENT:" + RECEIPT_LINE + ":RELEASE:RELEASE");
        assertIdentity(release);
        assertEquals("112.50", release.path("value").asText());
        assertEquals(RECEIPT, release.path("sourceDocumentId").asText());
        assertEquals(RECEIPT_LINE, release.path("sourceLineId").asText());
        assertEquals("RELEASE", release.path("movementType").asText());

        var requested = supplierReturn("returned");
        transactions.executeWithoutResult(status -> returns.applyEvent(requested));
        transactions.executeWithoutResult(status -> returns.applyEvent(requested));
        transactions.executeWithoutResult(status -> returns.applyEvent(supplierReturn("returned-again")));
        assertEquals(3, movementCount());
        assertEquals(4, outboxCount());

        JsonNode reversal = payload(C04_BINDING, "PROCUREMENT:" + PURCHASE_RETURN + ":REVERSAL");
        assertIdentity(reversal);
        assertEquals("REVERSAL", reversal.path("movementType").asText());
        assertEquals("C-14", reversal.path("postingContract").asText());
        assertEquals("37.50", reversal.path("value").asText());
        assertEquals(RECEIPT_LINE + ":RELEASE", reversal.path("reversalOfSourceActionId").asText());
        assertEquals(release.path("movementId"), reversal.path("reversalOfMovementId"));
        JsonNode confirmedReturn = payload(C14_BINDING, PURCHASE_RETURN).path("payload");
        assertIdentity(confirmedReturn);
        assertEquals(reversal.path("movementId"), confirmedReturn.path("movementId"));
        assertEquals(reversal.path("value"), confirmedReturn.path("value"));
        assertEquals(PURCHASE_ORDER_LINE, confirmedReturn.path("purchaseOrderLineId").asText());
        assertEquals(new BigDecimal("75.00"), jdbc.queryForObject(
                "SELECT value FROM inv_stock_balance WHERE tenant_id = ?", BigDecimal.class, tenant));
        assertEquals(new BigDecimal("2.000000"), jdbc.queryForObject(
                "SELECT available_qty FROM inv_stock_balance WHERE tenant_id = ?", BigDecimal.class, tenant));
    }

    @Test
    void waitsForEveryOriginalReceiptLineAndCompletesTheQualityEventOnce() throws Exception {
        String secondLine = "1000000000000000414";
        var release = receiptEvent("out-of-order", "quality-released", "PASS", "EUR", List.of(RECEIPT_LINE, secondLine));
        assertEquals(ReceiptResult.WAITING_RECEIPT, receive(release));
        assertEquals(ReceiptResult.WAITING_RECEIPT, receive(release));
        var differentPayload = receiptEvent("out-of-order", "quality-released", "PASS", "EUR", List.of(RECEIPT_LINE));
        assertEquals(409, assertThrows(BusinessException.class, () -> receive(differentPayload)).getCode());
        long inboxId = receiptInboxId("out-of-order");
        assertEquals(0, movementCount());
        assertEquals(0, outboxCount());
        assertEquals(ReceiptResult.PROCESSED, receive(receiptEvent("first-arrival", "confirmed", "PENDING", "EUR")));
        makeRetryDue(inboxId);
        assertEquals(ReceiptResult.WAITING_RECEIPT, retryReceipt(inboxId));
        assertEquals(1, movementCount());
        assertEquals(1, outboxCount());
        assertEquals(new BigDecimal("0.000000"), availableQuantity());

        assertEquals(ReceiptResult.PROCESSED,
                receive(receiptEvent("second-arrival", "confirmed", "PENDING", "EUR", List.of(secondLine))));
        makeRetryDue(inboxId);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> retryReceipt(inboxId));
            var second = workers.submit(() -> retryReceipt(inboxId));
            assertEquals(Set.of(ReceiptResult.PROCESSED, ReceiptResult.IGNORED),
                    Set.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)));
        }
        assertEquals(ReceiptResult.PROCESSED, receive(release));
        assertEquals(ReceiptResult.PROCESSED,
                receive(receiptEvent("release-replay", "quality-released", "PASS", "EUR", List.of(RECEIPT_LINE, secondLine))));
        assertEquals(4, movementCount());
        assertEquals(4, outboxCount());
        assertEquals(new BigDecimal("6.000000"), availableQuantity());
        assertEquals(new BigDecimal("0.000000"), jdbc.queryForObject(
                "SELECT pending_qty FROM inv_stock_balance WHERE tenant_id=?", BigDecimal.class, tenant));
        assertEquals("112.50", payload(C04_BINDING, "PROCUREMENT:" + secondLine + ":RELEASE:RELEASE").path("value").asText());
        assertNull(jdbc.queryForObject("SELECT receipt_payload FROM inv_inbox_event WHERE id=?", String.class, inboxId));
    }

    @Test
    void retriesEarlyRejectionAndKeepsConflictingQualitySeparateFromOtherReceipts() {
        var rejected = receiptEvent("early-rejection", "quality-rejected", "FAIL", "EUR");
        assertEquals(ReceiptResult.WAITING_RECEIPT, receive(rejected));
        long rejectionId = receiptInboxId("early-rejection");
        assertEquals(ReceiptResult.PROCESSED, receive(receiptEvent("arrival", "confirmed", "PENDING", "EUR")));
        makeRetryDue(rejectionId);
        assertEquals(ReceiptResult.PROCESSED, retryReceipt(rejectionId));
        assertEquals(new BigDecimal("3.000000"), jdbc.queryForObject(
                "SELECT rejected_qty FROM inv_stock_balance WHERE tenant_id=?", BigDecimal.class, tenant));

        String anotherLine = "1000000000000000415";
        var wrong = receiptEvent("early-release", "quality-released", "PASS", "EUR", List.of(anotherLine));
        assertEquals(ReceiptResult.WAITING_RECEIPT, receive(wrong));
        long releaseId = receiptInboxId("early-release");
        assertEquals(ReceiptResult.PROCESSED,
                receive(receiptEvent("already-rejected", "confirmed", "FAIL", "EUR", List.of(anotherLine))));
        makeRetryDue(releaseId);
        assertEquals(ReceiptResult.FAILED, retryReceipt(releaseId));
        assertNotNull(jdbc.queryForObject("SELECT receipt_payload FROM inv_inbox_event WHERE id=?", String.class, releaseId));
        assertEquals(3, movementCount());
        assertEquals(new BigDecimal("6.000000"), jdbc.queryForObject(
                "SELECT rejected_qty FROM inv_stock_balance WHERE tenant_id=?", BigDecimal.class, tenant));
        assertEquals(new BigDecimal("0.000000"), availableQuantity());
    }

    @Test
    void legacyReceiptWithoutProvenSkuAndAmountCurrencyDoesNotInventThem() throws Exception {
        when(master.resolve(tenant, tenant, ENTITY, SKU)).thenReturn(R.ok(
                new MasterInventoryIdentityClient.Identity(tenant, ENTITY_ID, ENTITY, "EUR", null, null)));
        var received = receiptEvent("legacy", "confirmed", "PASS", null);
        transactions.executeWithoutResult(status -> receipts.applyEvent(received));

        JsonNode event = payload(C04_BINDING, "PROCUREMENT:" + RECEIPT_LINE + ":RECEIPT:RECEIPT_AVAILABLE");
        assertTrue(event.path("skuId").isNull());
        assertTrue(event.path("currencyCode").isNull());
        assertEquals(Long.toString(ENTITY_ID), event.path("legalEntityId").asText());
    }

    @Test
    void lastSalesIssueAbsorbsOneCentInTheActualMovementAndClearsTheBalance() throws Exception {
        seedProductionStock("1", "33.34", "33.330000");
        var request = new InventoryRequests.IssueRequest();
        request.setWarehouseCode(WAREHOUSE);
        request.setSkuCode(SKU);
        request.setQuantity("1");
        request.setSourceActionId("ERP-B05-S01-SALES");
        request.setSourceDocumentId("ERP-B05-S01-SO");
        request.setBusinessDate("2026-11-20 10:00:00");
        var result = transactions.execute(status -> production.issue(tenant, tenant, request).getData());

        assertNotNull(result);
        assertEquals("33.34", result.getValue());
        assertEquals(new BigDecimal("0.000000"), availableQuantity());
        assertEquals(new BigDecimal("0.00"), jdbc.queryForObject(
                "SELECT value FROM inv_stock_balance WHERE tenant_id = ?", BigDecimal.class, tenant));
        assertEquals(1, movementCount());
        assertEquals(1, outboxCount());
        assertEquals("33.34", payload(C04_BINDING, "SALES:ERP-B05-S01-SALES:ISSUE").path("value").asText());
    }

    @Test
    void overLimitProductionIssueRetainsFirstEvidenceAndCanRetryItsOriginalActionAfterCorrection() {
        seedProductionStock("1", "33.35", "33.330000");
        seedProductionBatch("B05", "1", "33.35", null, "2026-11-19 08:00:00");
        var request = issueRequest("ERP-B05-S01-PRODUCTION", "1", "B05");
        assertEquals(409, assertThrows(BusinessException.class, () -> issue(request)).getCode());
        assertThrows(BusinessException.class, () -> issue(request));
        var denied = jdbc.queryForMap("""
                SELECT expected_value, booked_value FROM inv_issue_valuation_exception
                 WHERE tenant_id = ? AND source_domain = 'MANUFACTURING' AND source_action_id = ?
                """, tenant, request.getSourceActionId());
        assertEquals(new BigDecimal("33.33"), denied.get("expected_value"));
        assertEquals(new BigDecimal("33.35"), denied.get("booked_value"));
        assertEquals(new BigDecimal("1.000000"), availableQuantity());
        assertEquals(new BigDecimal("1.000000"), batchQuantity("B05"));
        assertEquals(0, movementCount());
        assertEquals(0, outboxCount());

        // 对照当前账面金额更正此隔离用例故意设置的错误成本，保留首次拒绝记录。
        jdbc.update("UPDATE inv_stock_balance SET avg_cost = 33.350000 WHERE tenant_id = ?", tenant);
        assertEquals("33.35", issue(request).getValue());
        assertEquals(new BigDecimal("0.000000"), availableQuantity());
        assertEquals(1, movementCount());
        assertEquals(1, outboxCount());
    }

    @Test
    void fifoUsesOriginalReceiptOrderAndConcurrentReplaysReturnTheSameAllocations() throws Exception {
        seedProductionStock("7", "110.00", "15.714286");
        LocalDate today = LocalDate.now();
        seedProductionBatch("A", "3", "30.00", today.plusDays(30), "2026-11-01 08:00:00");
        seedProductionBatch("B", "4", "80.00", today.plusDays(7), "2026-11-01 09:00:00");

        String actionId = "ERP-FIX-R05-S01-" + "a".repeat(112);
        var request = issueRequest(actionId, "5", null);
        InventoryOperationViews.IssueVO applied;
        try (var workers = Executors.newFixedThreadPool(2)) {
            CountDownLatch allReady = new CountDownLatch(2);
            var first = workers.submit(() -> concurrentIssue(allReady, request));
            var second = workers.submit(() -> concurrentIssue(allReady, request));
            applied = first.get(15, TimeUnit.SECONDS);
            assertEquals(applied, second.get(15, TimeUnit.SECONDS));
        }
        assertEquals(applied, issue(request));
        assertEquals("78.57", applied.getValue());
        assertEquals(List.of("A", "B"), applied.getBatchAllocations().stream()
                .map(InventoryOperationViews.BatchAllocationVO::batchNo).toList());
        assertEquals(List.of("3.000000", "2.000000"), applied.getBatchAllocations().stream()
                .map(InventoryOperationViews.BatchAllocationVO::quantity).toList());
        assertEquals(List.of("47.14", "31.43"), applied.getBatchAllocations().stream()
                .map(InventoryOperationViews.BatchAllocationVO::value).toList());
        assertEquals(new BigDecimal("0.000000"), batchQuantity("A"));
        assertEquals(new BigDecimal("2.000000"), batchQuantity("B"));
        assertEquals(new BigDecimal("40.00"), jdbc.queryForObject(
                "SELECT value FROM inv_batch WHERE tenant_id = ? AND batch_no = 'B'", BigDecimal.class, tenant));
        assertEquals(new BigDecimal("2.000000"), availableQuantity());
        assertEquals(new BigDecimal("31.43"), jdbc.queryForObject(
                "SELECT value FROM inv_stock_balance WHERE tenant_id = ?", BigDecimal.class, tenant));
        JsonNode event = payload(C04_BINDING, "MANUFACTURING:movement:" + applied.getMovementId() + ":PROD_ISSUE");
        assertEquals(actionId, event.path("sourceActionId").asText());
        assertEquals(actionId, event.path("sourceLineId").asText());
        assertEquals("78.57", event.path("value").asText());

        assertThrows(BusinessException.class, () -> issue(issueRequest(actionId, "4", null)));
        assertThrows(BusinessException.class, () -> issue(issueRequest("ERP-FIX-R05-S01-empty", "1", "A")));
        jdbc.update("UPDATE inv_batch SET expiry_date = ? WHERE tenant_id = ? AND batch_no = 'B'",
                today.minusDays(1), tenant);
        assertThrows(BusinessException.class, () -> issue(issueRequest("ERP-FIX-R05-S01-expired", "1", null)));
        jdbc.update("UPDATE inv_batch SET expiry_date = ? WHERE tenant_id = ? AND batch_no = 'B'",
                today.plusDays(7), tenant);
        assertEquals(1, movementCount());
        assertEquals(1, outboxCount());
        assertEquals(new BigDecimal("2.000000"), availableQuantity());
        assertEquals(new BigDecimal("2.000000"), batchQuantity("B"));
        assertEquals(2, allocationCount());
    }

    @Test
    void explicitAndUnbatchedIssuesAreIdentifiableWhileHistoricalAllocationRemainsUnknown() {
        seedProductionStock("7", "70.00", "10.000000");
        var unbatched = issue(issueRequest("ERP-FIX-R05-S01-unbatched", "1", null));
        assertEquals("UNBATCHED", unbatched.getBatchAllocations().getFirst().kind());
        assertNull(unbatched.getBatchAllocations().getFirst().batchId());

        seedProductionBatch("A", "3", "30.00", null, "2026-11-01 08:00:00");
        seedProductionBatch("B", "3", "30.00", null, "2026-11-01 09:00:00");
        var explicit = issue(issueRequest("ERP-FIX-R05-S01-explicit", "2", "B"));
        assertEquals("B", explicit.getBatchAllocations().getFirst().batchNo());
        assertEquals(new BigDecimal("3.000000"), batchQuantity("A"));
        assertEquals(new BigDecimal("1.000000"), batchQuantity("B"));

        jdbc.update("""
                INSERT INTO inv_stock_movement
                    (tenant_id, legal_entity_code, warehouse_id, sku_code, movement_type, quantity,
                     unit_cost, value, source_domain, source_action_id, source_document_id, source_line_id)
                VALUES (?, ?, ?, ?, 'PROD_ISSUE', 1, 10, 10, 'MANUFACTURING',
                        'ERP-FIX-R05-S01-historical', '', 'ERP-FIX-R05-S01-historical')
                """, tenant, ENTITY, warehouseId, SKU);
        var historical = issue(issueRequest("ERP-FIX-R05-S01-historical", "1", null));
        assertNull(historical.getBatchAllocations());
        assertEquals(3, movementCount());
        assertEquals(2, outboxCount());
        assertEquals(2, allocationCount());
    }

    @Test
    void returnsReferenceOriginalBatchAllocationsAndKeepFinishedReceiptCompatible() throws Exception {
        seedProductionStock("7", "110.00", "15.714286");
        seedProductionBatch("A", "3", "30.00", null, "2026-11-01 08:00:00");
        seedProductionBatch("B", "4", "80.00", null, "2026-11-01 09:00:00");
        String issueAction = "ERP-FIX-R05-S02-ISSUE";
        var issued = issue(issueRequest(issueAction, "5", null));
        String returnAction = "ERP-FIX-R05-S02-RETURN";
        var requested = returnRequest(returnAction, issueAction, "1", "B");
        var returned = returnMaterials(requested);
        assertEquals(returned, returnMaterials(requested));
        assertEquals(issueAction, returned.getOriginalIssueActionId());
        assertEquals("15.71", returned.getValue());
        var returnPart = returned.getBatchAllocations().getFirst();
        assertEquals("B", returnPart.batchNo());
        assertEquals(issued.getBatchAllocations().getLast().allocationId(), returnPart.originalIssueAllocationId());
        assertEquals(new BigDecimal("3.000000"), batchQuantity("B"));
        assertEquals(new BigDecimal("3.000000"), availableQuantity());
        assertEquals(2, movementCount());
        assertEquals(2, outboxCount());
        assertEquals(3, allocationCount());

        assertThrows(BusinessException.class, () -> returnMaterials(
                returnRequest("ERP-FIX-R05-S02-EXCESS", issueAction, "2", "B")));
        assertThrows(BusinessException.class, () -> returnMaterials(
                returnRequest(returnAction, "ERP-FIX-R05-S02-DIFFERENT", "1", "B")));
        assertEquals(new BigDecimal("3.000000"), batchQuantity("B"));
        assertEquals(2, movementCount());
        assertEquals(2, outboxCount());
        assertEquals(3, allocationCount());
        JsonNode reversal = payload(C04_BINDING, "MANUFACTURING:" + returnAction + ":PROD_RETURN");
        assertEquals(issued.getMovementId().toString(), reversal.path("reversalOfMovementId").asText());
        assertEquals(issueAction, reversal.path("reversalOfSourceActionId").asText());

        var remaining = returnMaterials(returnRequest("ERP-FIX-R05-S02-REST", issueAction, "4", null));
        assertEquals(List.of("A", "B"), remaining.getBatchAllocations().stream()
                .map(InventoryOperationViews.BatchAllocationVO::batchNo).toList());
        assertEquals(List.of("3.000000", "1.000000"), remaining.getBatchAllocations().stream()
                .map(InventoryOperationViews.BatchAllocationVO::quantity).toList());
        assertEquals(new BigDecimal("3.000000"), batchQuantity("A"));
        assertEquals(new BigDecimal("4.000000"), batchQuantity("B"));
        assertEquals(new BigDecimal("7.000000"), availableQuantity());
        assertEquals(new BigDecimal("110.00"), jdbc.queryForObject(
                "SELECT value FROM inv_stock_balance WHERE tenant_id = ? AND sku_code = ?", BigDecimal.class, tenant, SKU));

        String finishedSku = "SKU-FIX-R05-FG";
        when(master.resolve(tenant, tenant, ENTITY, finishedSku)).thenReturn(R.ok(
                new MasterInventoryIdentityClient.Identity(tenant, ENTITY_ID, ENTITY, "EUR", SKU_ID + 1, finishedSku)));
        var receipt = new InventoryRequests.ProductionReceiptRequest();
        receipt.setWarehouseCode(WAREHOUSE);
        receipt.setSkuCode(finishedSku);
        receipt.setQuantity("2");
        receipt.setUnitCost("15");
        receipt.setBatchNo("ERP-FIX-R05-FG-BATCH");
        receipt.setSourceActionId("ERP-FIX-R05-S02-FG");
        receipt.setSourceDocumentId("ERP-FIX-R05-WO");
        receipt.setBusinessDate("2026-11-19 10:00:00");
        var completed = productionTransactions.execute(
                status -> production.productionReceipt(tenant, tenant, receipt).getData());
        var duplicate = productionTransactions.execute(
                status -> production.productionReceipt(tenant, tenant, receipt).getData());
        assertEquals(completed.getMovementId(), duplicate.getMovementId());
        assertEquals("30.00", completed.getValue());
        assertEquals(new BigDecimal("2.000000"), batchQuantity(receipt.getBatchNo()));
        JsonNode finished = payload(C04_BINDING, "MANUFACTURING:ERP-FIX-R05-S02-FG:FG_RECEIPT");
        assertEquals(completed.getMovementId().toString(), finished.path("movementId").asText());
        assertEquals("FG_RECEIPT", finished.path("movementType").asText());
        assertEquals("30.00", finished.path("value").asText());
        assertEquals(4, movementCount());
        assertEquals(4, outboxCount());
    }

    @Test
    void historicalExplicitBatchCanBeRestoredButUnknownBatchDoesNotCreateStock() {
        seedProductionStock("2", "20.00", "10.000000");
        seedProductionBatch("A", "2", "30.00", null, "2026-11-01 08:00:00");
        seedProductionIssueWithoutAllocation("ERP-FIX-R05-S02-LEGACY-A", "A");
        seedProductionIssueWithoutAllocation("ERP-FIX-R05-S02-LEGACY-UNKNOWN", null);
        assertThrows(BusinessException.class, () -> returnMaterials(
                returnRequest("ERP-FIX-R05-S02-WRONG-BATCH", "ERP-FIX-R05-S02-LEGACY-A", "1", "B")));
        assertThrows(BusinessException.class, () -> returnMaterials(
                returnRequest("ERP-FIX-R05-S02-NO-PROOF", "ERP-FIX-R05-S02-LEGACY-UNKNOWN", "1", "A")));
        assertEquals(2, movementCount());
        assertEquals(0, outboxCount());
        assertEquals(new BigDecimal("2.000000"), availableQuantity());

        var restored = returnMaterials(returnRequest(
                "ERP-FIX-R05-S02-LEGACY-RETURN", "ERP-FIX-R05-S02-LEGACY-A", "1", null));
        assertEquals("A", restored.getBatchAllocations().getFirst().batchNo());
        assertNull(restored.getBatchAllocations().getFirst().originalIssueAllocationId());
        assertEquals(new BigDecimal("3.000000"), batchQuantity("A"));
        assertEquals(new BigDecimal("30.00"), jdbc.queryForObject(
                "SELECT value FROM inv_batch WHERE tenant_id = ? AND batch_no = 'A'", BigDecimal.class, tenant));

        assertThrows(BusinessException.class, () -> returnMaterials(returnRequest(
                "ERP-FIX-R05-S02-LEGACY-EXCESS", "ERP-FIX-R05-S02-LEGACY-A", "1", null)));
        assertEquals(3, movementCount());
        assertEquals(1, outboxCount());
    }

    private void seedProductionIssueWithoutAllocation(String action, String batchNo) {
        jdbc.update("""
                INSERT INTO inv_stock_movement
                    (tenant_id, legal_entity_code, warehouse_id, sku_code, movement_type, quantity,
                     unit_cost, value, batch_no, source_domain, source_action_id, source_document_id, source_line_id)
                VALUES (?, ?, ?, ?, 'PROD_ISSUE', 1, 10, 10, ?, 'MANUFACTURING', ?, 'ERP-FIX-R05-WO', ?)
                """, tenant, ENTITY, warehouseId, SKU, batchNo, action, action);
    }

    private InventoryOperationViews.ReturnVO returnMaterials(InventoryRequests.ProductionReturnRequest request) {
        return productionTransactions.execute(status -> production.productionReturn(tenant, tenant, request).getData());
    }

    private InventoryRequests.ProductionReturnRequest returnRequest(
            String action, String originalAction, String quantity, String batchNo) {
        var request = new InventoryRequests.ProductionReturnRequest();
        request.setWarehouseCode(WAREHOUSE);
        request.setSkuCode(SKU);
        request.setQuantity(quantity);
        request.setBatchNo(batchNo);
        request.setSourceActionId(action);
        request.setOriginalIssueActionId(originalAction);
        request.setSourceDocumentId("ERP-FIX-R05-WO");
        request.setBusinessDate("2026-11-19 10:00:00");
        return request;
    }

    private InventoryOperationViews.IssueVO concurrentIssue(CountDownLatch ready,
                                                            InventoryRequests.ProductionIssueRequest request)
            throws InterruptedException {
        ready.countDown();
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        return issue(request);
    }

    private InventoryOperationViews.IssueVO issue(InventoryRequests.ProductionIssueRequest request) {
        return productionTransactions.execute(status -> production.productionIssue(tenant, tenant, request).getData());
    }

    private InventoryRequests.ProductionIssueRequest issueRequest(String action, String quantity, String batchNo) {
        var request = new InventoryRequests.ProductionIssueRequest();
        request.setWarehouseCode(WAREHOUSE);
        request.setSkuCode(SKU);
        request.setQuantity(quantity);
        request.setBatchNo(batchNo);
        request.setSourceActionId(action);
        request.setSourceDocumentId("ERP-FIX-R05-WO");
        request.setBusinessDate("2026-11-19 10:00:00");
        return request;
    }

    private void seedProductionStock(String quantity, String value, String unitCost) {
        jdbc.update("""
                INSERT INTO inv_stock_balance
                    (tenant_id, legal_entity_code, warehouse_id, sku_code, available_qty, value, avg_cost)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, tenant, ENTITY, warehouseId, SKU, new BigDecimal(quantity),
                new BigDecimal(value), new BigDecimal(unitCost));
    }

    private void seedProductionBatch(String batchNo, String quantity, String value, LocalDate expiryDate,
                                     String receivedAt) {
        jdbc.update("""
                INSERT INTO inv_batch
                    (tenant_id, legal_entity_code, warehouse_id, sku_code, batch_no, quantity, value,
                     expiry_date, source_action_id, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenant, ENTITY, warehouseId, SKU, batchNo, new BigDecimal(quantity),
                new BigDecimal(value), expiryDate, "ERP-FIX-R05-S01-RECEIPT-" + batchNo, receivedAt);
    }

    private BigDecimal batchQuantity(String batchNo) {
        return jdbc.queryForObject("SELECT quantity FROM inv_batch WHERE tenant_id = ? AND batch_no = ?",
                BigDecimal.class, tenant, batchNo);
    }

    private BigDecimal availableQuantity() {
        return jdbc.queryForObject("SELECT available_qty FROM inv_stock_balance WHERE tenant_id = ?",
                BigDecimal.class, tenant);
    }

    private int allocationCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM inv_production_allocation WHERE tenant_id = ?",
                Integer.class, tenant);
    }

    private void assertIdentity(JsonNode event) {
        assertTrue(event.path("warehouseId").isTextual());
        assertTrue(event.path("legalEntityId").isTextual());
        assertTrue(event.path("skuId").isTextual());
        assertEquals(Long.toString(warehouseId), event.path("warehouseId").asText());
        assertEquals(Long.toString(ENTITY_ID), event.path("legalEntityId").asText());
        assertEquals(Long.toString(SKU_ID), event.path("skuId").asText());
        assertEquals(WAREHOUSE, event.path("warehouseCode").asText());
        assertEquals(ENTITY, event.path("legalEntityCode").asText());
        assertEquals(SKU, event.path("skuCode").asText());
        assertEquals("EUR", event.path("currencyCode").asText());
    }

    private JsonNode payload(String binding, String key) throws Exception {
        String payload = jdbc.queryForObject("""
                SELECT payload FROM sys_mq_message
                WHERE tenant_id = ? AND binding_name = ? AND msg_key = ?
                """, String.class, tenant, binding, key);
        assertNotNull(payload);
        return json.readTree(payload);
    }

    private int movementCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM inv_stock_movement WHERE tenant_id = ?", Integer.class, tenant);
    }

    private int outboxCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM sys_mq_message WHERE tenant_id = ?", Integer.class, tenant);
    }

    private Map<String, Object> receiptEvent(String eventId, String eventAction, String quality, String currency) {
        return receiptEvent(eventId, eventAction, quality, currency, List.of(RECEIPT_LINE));
    }

    private Map<String, Object> receiptEvent(String eventId, String eventAction, String quality,
                                             String currency, List<String> lineIds) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("legalEntityCode", ENTITY);
        payload.put("warehouseCode", WAREHOUSE);
        payload.put("goodsReceiptId", RECEIPT);
        payload.put("businessDate", "2026-11-10 09:00:00");
        if (currency != null) {
            payload.put("currencyCode", currency);
        }
        payload.put("lines", lineIds.stream().map(lineId -> Map.of("goodsReceiptLineId", lineId, "skuCode", SKU,
                "receivedQuantity", "3", "unitPrice", "37.50", "qualityStatus", quality)).toList());
        return Map.of("eventId", tenant + ":" + eventId, "tenantId", tenant,
                "eventType", "procurement.warehouse-receipt." + eventAction + ".v1", "payload", payload);
    }

    private ReceiptResult receive(Map<String, Object> event) {
        return productionTransactions.execute(status -> receipts.applyEvent(event));
    }

    private ReceiptResult retryReceipt(long inboxId) {
        return productionTransactions.execute(status -> receipts.retryQualityReceipt(tenant, inboxId));
    }

    private long receiptInboxId(String eventId) {
        return jdbc.queryForObject("SELECT id FROM inv_inbox_event WHERE tenant_id=? AND event_id=?",
                Long.class, tenant, tenant + ":" + eventId);
    }

    private void makeRetryDue(long inboxId) {
        assertEquals(1, jdbc.update("UPDATE inv_inbox_event SET next_retry_at='2000-01-01 00:00:00' WHERE id=? AND tenant_id=?",
                inboxId, tenant));
    }

    private Map<String, Object> supplierReturn(String eventId) {
        return Map.of("eventId", tenant + ":" + eventId, "tenantId", tenant,
                "eventType", "procurement.supplier-return.requested.v1", "payload", Map.of(
                        "requestId", PURCHASE_RETURN, "returnNo", "RET-R04", "receiptLineId", RECEIPT_LINE,
                        "purchaseOrderLineId", PURCHASE_ORDER_LINE,
                        "originalReceiptActionId", RECEIPT_LINE + ":RECEIPT", "legalEntityCode", ENTITY,
                        "warehouseCode", WAREHOUSE, "skuCode", SKU, "quantity", "1",
                        "businessDate", "2026-11-11 09:00:00"));
    }
}
