package com.omni.dbmigrator.migration;

import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 在标准 Compose MySQL 里准备单服务的隔离 Schema，并验证夹具账号权限。
 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET",
        matches = "asset|auth|finance|hr|inventory|manufacturing|master|procurement|project|sales")
class ErpRepairSchemaTest {

    @Test
    void preparesIsolatedSchemaWithItsOwnChangelogAndRuntimeAccount() throws Exception {
        String service = requiredEnv("OMNI_ERP_TEST_TARGET");
        MigrationTarget target = MigrationTargetCatalog.targets().stream()
                .filter(candidate -> !candidate.vendor() && candidate.id().equals(service))
                .findFirst()
                .orElseThrow();
        String schema = requiredEnv("OMNI_ERP_TEST_SCHEMA");
        assertTrue(schema.equals("erp_fix_" + service) || schema.equals(target.database()));
        String inaccessibleSchema = schema.equals(target.database())
                ? MigrationTargetCatalog.targets().stream()
                        .filter(candidate -> !candidate.vendor() && !candidate.id().equals(service))
                        .findFirst().orElseThrow().database()
                : target.database();
        String url = requiredEnv("OMNI_ERP_TEST_URL");
        assertEquals("jdbc:mysql://mysql:3306/" + schema
                + "?serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&sslMode=DISABLED", url);
        String migrationUser = requiredEnv("OMNI_ERP_TEST_MIGRATION_USER");
        String runtimeUser = requiredEnv("OMNI_ERP_TEST_USER");
        assertTrue(migrationUser.matches("ef_m_" + service + "_[0-9a-f]{8}"));
        assertTrue(runtimeUser.matches("ef_r_" + service + "_[0-9a-f]{8}"));

        try (Connection connection = DriverManager.getConnection(url, migrationUser,
                requiredEnv("OMNI_ERP_TEST_MIGRATION_PASSWORD"))) {
            requireIdentity(connection, schema, migrationUser);
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            try (ClassLoaderResourceAccessor accessor = new ClassLoaderResourceAccessor();
                 Liquibase liquibase = new Liquibase(target.changelog(), accessor, database)) {
                liquibase.update(new Contexts(service), new LabelExpression());
            }
        }

        try (Connection connection = DriverManager.getConnection(url, runtimeUser,
                requiredEnv("OMNI_ERP_TEST_PASSWORD")); Statement statement = connection.createStatement()) {
            requireIdentity(connection, schema, runtimeUser);
            try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM DATABASECHANGELOG")) {
                assertTrue(rows.next());
                assertTrue(rows.getInt(1) > 0, "夹具的正式服务 changelog 未生效");
            }
            assertEquals(0, statement.executeUpdate("UPDATE DATABASECHANGELOG SET ID = ID WHERE 1 = 0"));
            requireDenied(statement, "SELECT ID FROM " + inaccessibleSchema + ".DATABASECHANGELOG WHERE 1 = 0");
            requireDenied(statement, "UPDATE " + inaccessibleSchema + ".DATABASECHANGELOG SET ID = ID WHERE 1 = 0");
            requireDenied(statement, "CREATE TEMPORARY TABLE ERP_REPAIR_DDL_PROBE (id INTEGER)");
        }
    }

    private static void requireIdentity(Connection connection, String schema, String username) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT DATABASE(), CURRENT_USER()")) {
            assertTrue(rows.next());
            assertEquals(schema, rows.getString(1));
            assertEquals(username + "@%", rows.getString(2));
        }
    }

    private static void requireDenied(Statement statement, String sql) {
        SQLException denied = assertThrows(SQLException.class, () -> statement.execute(sql));
        assertTrue(denied.getErrorCode() == 1044 || denied.getErrorCode() == 1142,
                "预期 MySQL 权限拒绝，实际错误码 " + denied.getErrorCode());
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        assertNotNull(value, name);
        assertTrue(!value.isBlank(), name);
        return value;
    }
}
