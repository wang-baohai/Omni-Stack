package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.omni.inventory.dto.InventoryViews;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.mapper.InvBatchMapper;
import com.omni.inventory.mapper.InvReplenishmentPolicyMapper;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvStocktakeMapper;
import com.omni.inventory.mapper.InvTransferMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.InventoryStockMovementPublisher;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 使用 R01 的隔离 MySQL 和真实库存 Mapper 证明历史时点、余额差异与放行流水。
 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "inventory")
class InventoryValuationMySqlTest {

    private static final String WAREHOUSE = "ERP-FIX-R02";
    private static final String SKU = "ERP-FIX-R02-A";
    private static final String ENTITY = "ERP-FIX-LE";

    @Test
    void readsTheSameHistoricalSkuPositionsForTotalsAndLines() throws SQLException {
        try (SqlSession session = isolatedSession()) {
            Connection connection = session.getConnection();
            long tenant = fixtureTenant();
            long warehouseId = tenant + 1;
            LocalDate first = LocalDate.now().minusDays(4);
            LocalDate second = first.plusDays(1);
            LocalDate third = first.plusDays(2);
            try {
                insertWarehouse(connection, tenant, warehouseId);
                addMovement(connection, tenant, warehouseId, SKU, "RECEIPT_PENDING",
                        3, "30.00", "P1", "PROCUREMENT", first.atStartOfDay());
                addMovement(connection, tenant, warehouseId, SKU, "RECEIPT_PENDING",
                        1, null, "P2", "PROCUREMENT", first.atTime(8, 0));
                addMovement(connection, tenant, warehouseId, SKU, "RELEASE",
                        3, "30.00", "RELEASE", "PROCUREMENT", first.atTime(23, 59, 59));
                addMovement(connection, tenant, warehouseId, SKU, "ISSUE",
                        1, "10.00", "ISSUE", "SALES", second.atStartOfDay());
                addMovement(connection, tenant, warehouseId, SKU, "ADJUST",
                        1, "10.00", "COUNT", "STOCKTAKE", third.atStartOfDay());
                execute(connection, """
                        INSERT INTO inv_stocktake
                            (tenant_id, warehouse_id, legal_entity_code, sku_code, book_qty, actual_qty,
                             difference_qty, reason, source_document_id, business_date)
                        VALUES (?, ?, ?, ?, 2, 1, -1, 'ERP 测试', 'ERP-FIX-R02-COUNT', ?)
                        """, tenant, warehouseId, ENTITY, SKU, third.atStartOfDay());
                addMovement(connection, tenant, warehouseId, "ERP-FIX-R02-B", "RECEIPT_AVAILABLE",
                        5, "50.00", "B", "PROCUREMENT", third.atStartOfDay());
                insertBalance(connection, tenant, warehouseId, SKU, 1, 1, "10.00");
                insertBalance(connection, tenant, warehouseId, "ERP-FIX-R02-B", 5, 0, "50.00");

                InventoryValuationServiceImpl service = valuationService(session);
                assertPosition(service.valuation(tenant, WAREHOUSE, first), "4.000000", "30.00");
                assertPosition(service.valuation(tenant, WAREHOUSE, second), "3.000000", "20.00");
                InventoryViews.ValuationVO later = service.valuation(tenant, WAREHOUSE, third);
                assertEquals("7.000000", later.getTotalQty());
                assertEquals("60.00", later.getTotalValue());
                assertTrue(later.getValuationComplete());
                InventoryViews.ValuationVO future = service.valuation(tenant, WAREHOUSE, LocalDate.now().plusDays(1));
                assertEquals(LocalDate.now().toString(), future.getEffectiveAsOfDate());
                assertEquals(ENTITY, future.getLegalEntityCode());
                assertEquals("60.00", future.getTotalValue());

                execute(connection, "UPDATE inv_stock_balance SET value = value + 1 WHERE tenant_id = ? AND sku_code = ?",
                        tenant, SKU);
                session.clearCache();
                InventoryViews.ValuationVO incomplete = service.valuation(tenant, WAREHOUSE, second);
                assertFalse(incomplete.getValuationComplete());
                assertEquals(SKU, incomplete.getIncompleteSkuCodes().getFirst());
                assertEquals("20.00", incomplete.getTotalValue());
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void usesDailyClosingQuantitiesForMixedTimestampGranularity() throws SQLException {
        try (SqlSession session = isolatedSession()) {
            Connection connection = session.getConnection();
            long tenant = fixtureTenant();
            long warehouseId = tenant + 1;
            LocalDate first = LocalDate.now().minusDays(4);
            LocalDate shortage = first.plusDays(1);
            LocalDate recovered = first.plusDays(2);
            try {
                insertWarehouse(connection, tenant, warehouseId);
                addMovement(connection, tenant, warehouseId, SKU, "RECEIPT_PENDING",
                        6, null, "SAME-DAY-PENDING", "PROCUREMENT", first.atTime(9, 0));
                addMovement(connection, tenant, warehouseId, SKU, "RELEASE",
                        6, "60.00", "SAME-DAY-RELEASE", "PROCUREMENT", first.atTime(9, 0));
                addMovement(connection, tenant, warehouseId, SKU, "ISSUE",
                        4, "40.00", "SAME-DAY-ISSUE", "SALES", first.atStartOfDay());
                addMovement(connection, tenant, warehouseId, SKU, "ISSUE",
                        3, "30.00", "CROSS-DAY-ISSUE", "SALES", shortage.atStartOfDay());
                addMovement(connection, tenant, warehouseId, SKU, "RECEIPT_AVAILABLE",
                        4, "40.00", "CROSS-DAY-RECEIPT", "PROCUREMENT", recovered.atTime(9, 0));
                insertBalance(connection, tenant, warehouseId, SKU, 3, 0, "30.00");

                var service = valuationService(session);
                var sameDay = service.valuation(tenant, WAREHOUSE, first);
                assertTrue(sameDay.getValuationComplete());
                assertEquals("2.000000", sameDay.getTotalQty());
                assertEquals("20.00", sameDay.getTotalValue());
                var overnight = service.valuation(tenant, WAREHOUSE, shortage);
                assertFalse(overnight.getValuationComplete());
                assertEquals(SKU, overnight.getIncompleteSkuCodes().getFirst());
                assertEquals("-1.000000", overnight.getTotalQty());
                var later = service.valuation(tenant, WAREHOUSE, recovered);
                assertFalse(later.getValuationComplete());
                assertEquals(SKU, later.getIncompleteSkuCodes().getFirst());
                assertEquals("30.00", later.getTotalValue());
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void releasingABatchRecordsOneDatedMovementInTheSameWrite() throws SQLException {
        try (SqlSession session = isolatedSession()) {
            Connection connection = session.getConnection();
            long tenant = fixtureTenant();
            long warehouseId = tenant + 1;
            long batchId = tenant + 2;
            try {
                insertWarehouse(connection, tenant, warehouseId);
                insertBalance(connection, tenant, warehouseId, SKU, 0, 3, "0.00");
                execute(connection, """
                        INSERT INTO inv_batch
                            (id, tenant_id, warehouse_id, legal_entity_code, sku_code, batch_no, quantity, value,
                             quality_status, source_action_id, source_document_id)
                        VALUES (?, ?, ?, ?, ?, 'ERP-FIX-R02-BATCH', 3, 30, 'QUARANTINED', 'ERP-FIX-R02-PENDING', 'ERP-FIX-R02')
                        """, batchId, tenant, warehouseId, ENTITY, SKU);
                InvStockMovementMapper movementMapper = session.getMapper(InvStockMovementMapper.class);
                InventoryWarehouseServiceImpl service = new InventoryWarehouseServiceImpl(
                        session.getMapper(InvWarehouseMapper.class), session.getMapper(InvStockBalanceMapper.class),
                        session.getMapper(InvTransferMapper.class), movementMapper, session.getMapper(InvBatchMapper.class),
                        session.getMapper(InvReplenishmentPolicyMapper.class), mock(InventoryStockMovementPublisher.class));
                service.releaseBatch(tenant, batchId);
                service.releaseBatch(tenant, batchId);
                var release = movementMapper.selectList(new LambdaQueryWrapper<InvStockMovement>()
                        .eq(InvStockMovement::getTenantId, tenant)
                        .eq(InvStockMovement::getMovementType, "RELEASE"));
                assertEquals(1, release.size());
                assertNotNull(release.getFirst().getBusinessDate());
                assertEquals("ERP-FIX-R02-BATCH", release.getFirst().getBatchNo());
                assertEquals(0, new BigDecimal("30.00").compareTo(release.getFirst().getValue()));
                assertEquals("30.00", valuationService(session).valuation(tenant, WAREHOUSE, null).getTotalValue());
            } finally {
                connection.rollback();
            }
        }
    }

    private static void assertPosition(InventoryViews.ValuationVO result, String totalQty, String value) {
        assertTrue(result.getValuationComplete(), () -> "历史不完整品项 " + result.getIncompleteSkuCodes());
        assertEquals(ENTITY, result.getLegalEntityCode());
        assertEquals(totalQty, result.getTotalQty());
        assertEquals("1.000000", result.getPendingQty());
        assertEquals(value, result.getTotalValue());
        assertEquals(1, result.getLines().size());
        assertNull(result.getLines().getFirst().getReservedQty());
        assertEquals(value, result.getLines().getFirst().getValue());
        assertEquals(0, new BigDecimal(totalQty).compareTo(new BigDecimal(result.getLines().getFirst().getAvailableQty())
                .add(new BigDecimal(result.getLines().getFirst().getPendingQty()))));
    }

    private static InventoryValuationServiceImpl valuationService(SqlSession session) {
        return new InventoryValuationServiceImpl(session.getMapper(InvWarehouseMapper.class),
                session.getMapper(InvStockBalanceMapper.class), session.getMapper(InvStockMovementMapper.class),
                session.getMapper(InvStocktakeMapper.class));
    }

    private static SqlSession isolatedSession() throws SQLException {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_inventory?"));
        assertTrue(user != null && user.matches("ef_r_inventory_[0-9a-f]{8}"));
        UnpooledDataSource dataSource = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("inventory-fixture", new JdbcTransactionFactory(), dataSource));
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        configuration.addMappers("com.omni.inventory.mapper");
        SqlSession session = new MybatisSqlSessionFactoryBuilder().build(configuration).openSession(false);
        try (PreparedStatement statement = session.getConnection().prepareStatement("SELECT DATABASE(), CURRENT_USER()");
             ResultSet row = statement.executeQuery()) {
            assertTrue(row.next());
            assertEquals("erp_fix_inventory", row.getString(1));
            assertEquals(user + "@%", row.getString(2));
        } catch (SQLException | AssertionError failure) {
            session.close();
            throw failure;
        }
        return session;
    }

    private static long fixtureTenant() {
        return ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);
    }

    private static void insertWarehouse(Connection connection, long tenant, long warehouse) throws SQLException {
        execute(connection, """
                INSERT INTO inv_warehouse (id, tenant_id, warehouse_code, warehouse_name, legal_entity_code)
                VALUES (?, ?, ?, 'ERP 修复夹具', ?)
                """, warehouse, tenant, WAREHOUSE, ENTITY);
    }

    private static void insertBalance(Connection connection, long tenant, long warehouse, String sku,
                                      int available, int pending, String value) throws SQLException {
        execute(connection, """
                INSERT INTO inv_stock_balance
                    (tenant_id, warehouse_id, legal_entity_code, sku_code, available_qty, pending_qty, value)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, tenant, warehouse, ENTITY, sku, available, pending, new BigDecimal(value));
    }

    private static void addMovement(Connection connection, long tenant, long warehouse, String sku,
                                    String type, int quantity, String value, String suffix,
                                    String domain, LocalDateTime date) throws SQLException {
        String source = "ERP-FIX-R02-" + suffix;
        execute(connection, """
                INSERT INTO inv_stock_movement
                    (tenant_id, warehouse_id, legal_entity_code, sku_code, movement_type, quantity, value,
                     source_domain, source_action_id, source_document_id, source_line_id, business_date)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenant, warehouse, ENTITY, sku, type, quantity, value == null ? null : new BigDecimal(value),
                domain, source, source, source, date);
    }

    private static void execute(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) {
                statement.setObject(index + 1, values[index]);
            }
            statement.executeUpdate();
        }
    }
}
