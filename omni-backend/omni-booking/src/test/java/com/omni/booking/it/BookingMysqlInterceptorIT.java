package com.omni.booking.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.omni.booking.security.BookingDataPermissionHandler;
import com.omni.booking.security.BookingTenantTablePolicy;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.Data;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WP-01 真实 MySQL 8.4 拦截器与表约束集成测试。
 * <p>
 * 仅在传入 {@code -Dcargo.it.mysql.enabled=true} 且指向已由 {@code omni-db-migrator} 迁移的 MySQL 8.4 时运行。
 * </p>
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class BookingMysqlInterceptorIT {

    private static String jdbcUrl;
    private static String username;
    private static String password;
    private static SqlSessionFactory sqlSessionFactory;

    @BeforeAll
    static void setUp() {
        jdbcUrl = System.getProperty("cargo.it.mysql.url");
        username = System.getProperty("cargo.it.mysql.username", "root");
        password = System.getProperty("cargo.it.mysql.password", "root123");

        UnpooledDataSource dataSource = new UnpooledDataSource(
                "com.mysql.cj.jdbc.Driver", jdbcUrl, username, password);

        BookingTenantTablePolicy tenantPolicy = new BookingTenantTablePolicy();
        BookingDataPermissionHandler dataScopeHandler = new BookingDataPermissionHandler();

        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                return new LongValue(ServiceIdentityContext.requireTenantId());
            }

            @Override
            public boolean ignoreTable(String tableName) {
                return !tenantPolicy.appliesTo(tableName);
            }
        }));
        interceptor.addInnerInterceptor(new DataPermissionInterceptor(dataScopeHandler));
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));

        MybatisConfiguration config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addInterceptor(interceptor);
        config.addMapper(TestReservationMapper.class);
        config.addMapper(TestSegmentMapper.class);
        config.addMapper(TestMqMessageMapper.class);

        Environment env = new Environment("mysql-it", new JdbcTransactionFactory(), dataSource);
        config.setEnvironment(env);
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDownContext() {
        ServiceDataScopeContext.clear();
        ServiceIdentityContext.clear();
    }

    @Test
    void activeAwbKeyShouldEnforceUniqueActiveAwbAndAllowNullAndSoftDeleteRebook() throws Exception {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanTestData(conn);

            // 1. 插入有效运单号 112-80000014（tenant=101）
            long id1 = insertReservationRaw(conn, 101L, "RES-IT-001", "112", "80000014", "B", 10L, 100L, 0);
            assertThat(id1).isPositive();

            // 2. 同租户同有效运单号重复插入必须被唯一索引 uk_bkg_reservation_active_awb 拒绝
            assertThatThrownBy(() ->
                    insertReservationRaw(conn, 101L, "RES-IT-002", "112", "80000014", "B", 10L, 100L, 0))
                    .isInstanceOf(SQLException.class);

            // 3. 无运单（awb_no IS NULL）允许同租户存在多条
            long noAwb1 = insertReservationRaw(conn, 101L, "RES-IT-003", "112", null, "A", 10L, 100L, 0);
            long noAwb2 = insertReservationRaw(conn, 101L, "RES-IT-004", "112", null, "A", 10L, 100L, 0);
            assertThat(noAwb1).isPositive();
            assertThat(noAwb2).isPositive();

            // 4. 逻辑删除原运单后，active_awb_key 变为 NULL，允许重新订同运单号
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE bkg_reservation SET deleted = 1 WHERE id = ?")) {
                ps.setLong(1, id1);
                ps.executeUpdate();
            }
            long rebooked = insertReservationRaw(conn, 101L, "RES-IT-005", "112", "80000014", "B", 10L, 100L, 0);
            assertThat(rebooked).isPositive();

            cleanTestData(conn);
        }
    }

    @Test
    void tenantLineAndDataPermissionAndPaginationShouldWorkInOrderAndSkipSysMqMessage() throws Exception {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanTestData(conn);

            // 种子 3 条 tenant=101 订舱（不同 owner_user_id / owner_unit_id）与 1 条 tenant=202 订舱
            long r1 = insertReservationRaw(conn, 101L, "RES-IT-T1-U10", "112", "80000110", "B", 10L, 100L, 0);
            long r2 = insertReservationRaw(conn, 101L, "RES-IT-T1-U11", "112", "80000121", "B", 11L, 100L, 0);
            long r3 = insertReservationRaw(conn, 101L, "RES-IT-T1-U20", "112", "80000132", "B", 20L, 200L, 0);
            long r4 = insertReservationRaw(conn, 202L, "RES-IT-T2-U10", "112", "80000110", "B", 10L, 100L, 0);

            insertSegmentRaw(conn, 101L, r1);
            insertSegmentRaw(conn, 101L, r2);
            insertSegmentRaw(conn, 101L, r3);
            insertSegmentRaw(conn, 202L, r4);

            insertMqMessageRaw(conn, 101L, "EVT-IT-101");
            insertMqMessageRaw(conn, 202L, "EVT-IT-202");

            // A. SELF 范围：tenant=101, user=10 仅看到 1 条，且分页 total == 1
            setIdentityAndScope(101L, 10L, 100L, "SELF", Set.of(100L));
            try (SqlSession session = sqlSessionFactory.openSession()) {
                TestReservationMapper resMapper = session.getMapper(TestReservationMapper.class);
                TestSegmentMapper segMapper = session.getMapper(TestSegmentMapper.class);
                TestMqMessageMapper mqMapper = session.getMapper(TestMqMessageMapper.class);

                IPage<TestReservationRow> selfPage = resMapper.selectPage(
                        new Page<>(1, 10), new LambdaQueryWrapper<TestReservationRow>()
                                .likeRight(TestReservationRow::getReservationNo, "RES-IT-"));
                assertThat(selfPage.getTotal()).isEqualTo(1L);
                assertThat(selfPage.getRecords()).extracting(TestReservationRow::getId).containsExactly(r1);

                // 子表 bkg_segment 通过 EXISTS 继承根表范围，仅返回 r1 航段
                List<TestSegmentRow> selfSegs = segMapper.selectList(
                        new LambdaQueryWrapper<TestSegmentRow>().in(TestSegmentRow::getResId, List.of(r1, r2, r3, r4)));
                assertThat(selfSegs).hasSize(1);
                assertThat(selfSegs.getFirst().getResId()).isEqualTo(r1);

                // sys_mq_message 不受 TenantLine 拦截，可扫描两个租户记录
                List<TestMqMessageRow> mqRows = mqMapper.selectList(
                        new LambdaQueryWrapper<TestMqMessageRow>().in(TestMqMessageRow::getMsgKey,
                                List.of("EVT-IT-101", "EVT-IT-202")));
                assertThat(mqRows).hasSize(2);
            }

            // B. DEPT 范围：tenant=101, unit=100 看到 r1 + r2（total == 2），且 pageSize=1 时 total 仍为 2
            setIdentityAndScope(101L, 10L, 100L, "DEPT", Set.of(100L));
            try (SqlSession session = sqlSessionFactory.openSession()) {
                TestReservationMapper resMapper = session.getMapper(TestReservationMapper.class);
                IPage<TestReservationRow> deptPage = resMapper.selectPage(
                        new Page<>(1, 1), new LambdaQueryWrapper<TestReservationRow>()
                                .likeRight(TestReservationRow::getReservationNo, "RES-IT-"));
                assertThat(deptPage.getTotal()).isEqualTo(2L);
                assertThat(deptPage.getRecords()).hasSize(1);
            }

            // C. ALL 范围：tenant=101 看到本租户全部 3 条，看不到 tenant=202 的 r4
            setIdentityAndScope(101L, 10L, 100L, "ALL", Set.of(100L, 200L));
            try (SqlSession session = sqlSessionFactory.openSession()) {
                TestReservationMapper resMapper = session.getMapper(TestReservationMapper.class);
                IPage<TestReservationRow> allPage = resMapper.selectPage(
                        new Page<>(1, 10), new LambdaQueryWrapper<TestReservationRow>()
                                .likeRight(TestReservationRow::getReservationNo, "RES-IT-"));
                assertThat(allPage.getTotal()).isEqualTo(3L);
                assertThat(allPage.getRecords()).extracting(TestReservationRow::getId)
                        .containsExactlyInAnyOrder(r1, r2, r3);
            }

            // 验证种子开关已由 Liquibase 正确落库
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM bkg_config_flag WHERE tenant_id = 1")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isGreaterThanOrEqualTo(6);
            }

            cleanTestData(conn);
        }
    }

    private void setIdentityAndScope(Long tenantId, Long userId, Long unitId,
                                     String scope, Set<Long> units) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(userId, tenantId, "it-user"));
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                userId, tenantId, "booking:reservation:list", unitId, scope, units, 1L));
    }

    private long insertReservationRaw(Connection conn, Long tenantId, String resNo, String prefix,
                                      String awbNo, String awbType, Long ownerUserId, Long ownerUnitId,
                                      int deleted) throws SQLException {
        String sql = "INSERT INTO bkg_reservation (tenant_id, reservation_no, awb_prefix, awb_no, awb_type, "
                + "own_participant_code, origin, dest, di, pieces, weight, charge_weight, volume, cargo_desc, "
                + "owner_user_id, owner_unit_id, deleted) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, tenantId);
            ps.setString(2, resNo);
            ps.setString(3, prefix);
            ps.setString(4, awbNo);
            ps.setString(5, awbType);
            ps.setString(6, "AGT-IT");
            ps.setString(7, "PVG");
            ps.setString(8, "PEK");
            ps.setString(9, "D");
            ps.setInt(10, 5);
            ps.setBigDecimal(11, new BigDecimal("100.000"));
            ps.setBigDecimal(12, new BigDecimal("100.000"));
            ps.setBigDecimal(13, new BigDecimal("0.500"));
            ps.setString(14, "IT CARGO");
            ps.setLong(15, ownerUserId);
            ps.setLong(16, ownerUnitId);
            ps.setInt(17, deleted);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private void insertSegmentRaw(Connection conn, Long tenantId, Long resId) throws SQLException {
        String sql = "INSERT INTO bkg_segment (tenant_id, res_id, dep_airport_code, arr_airport_code, "
                + "carrier_code, flight_no, flight_date, req_pieces, req_weight, req_charge_weight, req_volume) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tenantId);
            ps.setLong(2, resId);
            ps.setString(3, "PVG");
            ps.setString(4, "PEK");
            ps.setString(5, "MU");
            ps.setString(6, "5101");
            ps.setObject(7, LocalDate.now().plusDays(2));
            ps.setInt(8, 5);
            ps.setBigDecimal(9, new BigDecimal("100.000"));
            ps.setBigDecimal(10, new BigDecimal("100.000"));
            ps.setBigDecimal(11, new BigDecimal("0.500"));
            ps.executeUpdate();
        }
    }

    private void insertMqMessageRaw(Connection conn, Long tenantId, String key) throws SQLException {
        String sql = "INSERT INTO sys_mq_message (tenant_id, msg_id, topic, binding_name, msg_key, broker_type, "
                + "payload, status, retry_count, max_retry, service_name) VALUES (?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tenantId);
            ps.setString(2, "uuid-" + key);
            ps.setString(3, "booking-domain-event");
            ps.setString(4, "booking-domain-out-0");
            ps.setString(5, key);
            ps.setString(6, "rocketmq");
            ps.setString(7, "{}");
            ps.setInt(8, 0);
            ps.setInt(9, 0);
            ps.setInt(10, 3);
            ps.setString(11, "omni-booking");
            ps.executeUpdate();
        }
    }

    private void cleanTestData(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_segment WHERE tenant_id IN (101, 202)");
            st.executeUpdate("DELETE FROM bkg_reservation WHERE tenant_id IN (101, 202)");
            st.executeUpdate("DELETE FROM sys_mq_message WHERE msg_key IN ('EVT-IT-101', 'EVT-IT-202')");
        }
    }

    @Data
    @TableName("bkg_reservation")
    static class TestReservationRow {
        @TableId(type = IdType.AUTO)
        private Long id;
        private Long tenantId;
        private String reservationNo;
        private String awbPrefix;
        private String awbNo;
        private Long ownerUserId;
        private Long ownerUnitId;
        @TableLogic
        private Integer deleted;
    }

    @Data
    @TableName("bkg_segment")
    static class TestSegmentRow {
        @TableId(type = IdType.AUTO)
        private Long id;
        private Long tenantId;
        private Long resId;
        @TableLogic
        private Integer deleted;
    }

    @Data
    @TableName("sys_mq_message")
    static class TestMqMessageRow {
        @TableId(type = IdType.AUTO)
        private Long id;
        private Long tenantId;
        private String msgKey;
    }

    interface TestReservationMapper extends BaseMapper<TestReservationRow> {
    }

    interface TestSegmentMapper extends BaseMapper<TestSegmentRow> {
    }

    interface TestMqMessageMapper extends BaseMapper<TestMqMessageRow> {
    }
}
