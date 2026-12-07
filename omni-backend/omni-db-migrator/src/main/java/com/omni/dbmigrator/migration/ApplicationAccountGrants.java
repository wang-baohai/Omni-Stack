package com.omni.dbmigrator.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 收敛受管应用账号的库级授权。 */
final class ApplicationAccountGrants {

    private static final Set<String> DML = Set.of("SELECT", "INSERT", "UPDATE", "DELETE");
    private static final String DML_SQL = "SELECT, INSERT, UPDATE, DELETE";
    private static final String SCHEMA_GRANTS = """
            SELECT TABLE_SCHEMA, PRIVILEGE_TYPE, IS_GRANTABLE
              FROM information_schema.SCHEMA_PRIVILEGES
             WHERE GRANTEE = ?
             ORDER BY TABLE_SCHEMA, PRIVILEGE_TYPE
            """;

    private final Connection connection;
    private final boolean partialRevokes;

    ApplicationAccountGrants(Connection connection, Statement statement) throws SQLException {
        this.connection = connection;
        try (var result = statement.executeQuery("SELECT @@partial_revokes")) {
            if (!result.next()) {
                throw new IllegalStateException("无法读取数据库授权模式");
            }
            partialRevokes = result.getBoolean(1);
        }
    }

    void reconcile(Statement statement, MigrationTarget target, String account) throws SQLException {
        String database = target.database();
        String escaped = database.replace("_", "\\_");
        String expected = partialRevokes ? database : escaped;
        Set<String> ownScopes = database.equals(escaped) ? Set.of(database) : Set.of(database, escaped);
        inspectGrantKinds(statement, account, ownScopes);
        Map<String, List<Privilege>> before = schemaGrants(account);
        if (!ownScopes.containsAll(before.keySet())) {
            throw new IllegalStateException("业务账号存在非受管 Schema 授权: " + account);
        }

        // 先给出按字面匹配的运行权限，然后收敛旧版同目标的授权。
        statement.execute("GRANT " + DML_SQL + " ON " + scope(expected) + " TO " + account);
        for (var entry : before.entrySet()) {
            String schema = entry.getKey();
            List<Privilege> privileges = entry.getValue();
            if (privileges.stream().anyMatch(Privilege::grantable)) {
                statement.execute("REVOKE GRANT OPTION ON " + scope(schema) + " FROM " + account);
            }
            List<String> extra = privileges.stream().map(Privilege::name)
                    .filter(privilege -> !schema.equals(expected) || !DML.contains(privilege))
                    .sorted().toList();
            if (!extra.isEmpty()) {
                for (String privilege : extra) {
                    if (!privilege.matches("[A-Z ]+")) {
                        throw new IllegalStateException("业务账号具有无法识别的库级权限: " + account);
                    }
                }
                statement.execute("REVOKE " + String.join(", ", extra) + " ON " + scope(schema) + " FROM " + account);
            }
        }
        inspectGrantKinds(statement, account, Set.of(expected));
        Map<String, List<Privilege>> after = schemaGrants(account);
        List<Privilege> granted = after.getOrDefault(expected, List.of());
        if (!after.keySet().equals(Set.of(expected))
                || granted.stream().anyMatch(Privilege::grantable)
                || !granted.stream().map(Privilege::name).collect(Collectors.toSet()).equals(DML)) {
            throw new IllegalStateException("业务账号授权投影尚未收敛: " + account + ", schema=" + database);
        }
    }

    private Map<String, List<Privilege>> schemaGrants(String account) throws SQLException {
        try (var statement = connection.prepareStatement(SCHEMA_GRANTS)) {
            statement.setString(1, account);
            try (var result = statement.executeQuery()) {
                Map<String, List<Privilege>> grants = new LinkedHashMap<>();
                while (result.next()) {
                    grants.computeIfAbsent(result.getString("TABLE_SCHEMA"), schema -> new ArrayList<>())
                            .add(new Privilege(result.getString("PRIVILEGE_TYPE"),
                                    "YES".equals(result.getString("IS_GRANTABLE"))));
                }
                return grants;
            }
        }
    }

    private void inspectGrantKinds(Statement statement, String account, Set<String> allowedSchemas) throws SQLException {
        try (var result = statement.executeQuery("SHOW GRANTS FOR " + account)) {
            while (result.next()) {
                String grant = result.getString(1);
                if (grant.startsWith("GRANT USAGE ON *.* TO ") && !grant.endsWith(" WITH GRANT OPTION")) {
                    continue;
                }
                int on = grant.indexOf(" ON ");
                int to = on < 0 ? -1 : grant.indexOf(" TO ", on + 4);
                if (!grant.startsWith("GRANT ") || to < 0 || allowedSchemas.stream()
                        .noneMatch(schema -> scope(schema).equals(grant.substring(on + 4, to)))) {
                    throw new IllegalStateException("业务账号存在角色、全局或非本库授权，需核对: " + account);
                }
            }
        }
    }

    private static String scope(String schema) {
        return "`" + schema + "`.*";
    }

    private record Privilege(String name, boolean grantable) {
    }
}
