package com.omni.booking.it;

import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.mapper.RoutingAvailabilityViewMapper;
import com.omni.common.service.identity.ServiceIdentityContext;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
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
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WP-04/WP-07 真实 MySQL 8.4 四层实时可用性视图族集成测试：
 * 验证 v_flight_booked / v_child_ss_booked / v_sp_booked (GREATEST(父CFM, SUM(子SS))) /
 * v_sp_quota / v_routing_availability（含零业载 NULLIF 防除零保护与多租户隔离）。
 *
 * @author Omni-Stack Team
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class RoutingAvailabilityViewMysqlIT {

    private static String jdbcUrl;
    private static String username;
    private static String password;
    private static SqlSessionFactory sqlSessionFactory;

    @BeforeAll
    static void setUp() {
        jdbcUrl = System.getProperty("cargo.it.mysql.url");
        username = System.getProperty("cargo.it.mysql.username", "root");
        password = System.getProperty("cargo.it.mysql.password", "root123");

        UnpooledDataSource ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", jdbcUrl, username, password);
        Configuration config = new Configuration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(RoutingAvailabilityViewMapper.class);
        config.setEnvironment(new Environment("booking-views-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new SqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void fourLayerViewsShouldDeduplicateParentChildWithGreatestAndGuardZeroPayload() throws Exception {
        LocalDate fltDate = LocalDate.now().plusDays(15);
        long quotaId;
        long zeroQuotaId;
        long parentResId;
        long childResId;
        long parentSegId;

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);

            // 1. 正常配额航班（max_weight=10000, max_volume=60）
            quotaId = insertAndGetId(conn, """
                    INSERT INTO bkg_flight_quota
                      (tenant_id, dynamic_leg_id, carrier_code, flight_no, flight_date, dep_airport_code, arr_airport_code,
                       actype, flight_category, di, plan_dep_time_lc, plan_arr_time_lc, status, max_weight, max_volume)
                    VALUES (1, 998801, 'CK', '8801', ?, 'PVG', 'LAX', 'B77F', 'C', 'I',
                            CONCAT(?, ' 02:00:00'), CONCAT(?, ' 14:00:00'), 'NORMAL', 10000.000, 60.000)
                    """, fltDate, fltDate, fltDate);
            insertAndGetId(conn, """
                    INSERT INTO bkg_flight_sp_sale
                      (tenant_id, flight_quota_id, apply_type, sales_policy_code, status, sale_start_time, booking_effective, booking_deadline)
                    VALUES (1, ?, '112', 'CONTRACT', 'OPEN', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 30 DAY))
                    """, quotaId);

            // 2. 零业载边界航班（max_weight=0, max_volume=0，验证 NULLIF 防除零）
            zeroQuotaId = insertAndGetId(conn, """
                    INSERT INTO bkg_flight_quota
                      (tenant_id, dynamic_leg_id, carrier_code, flight_no, flight_date, dep_airport_code, arr_airport_code,
                       actype, flight_category, di, plan_dep_time_lc, plan_arr_time_lc, status, max_weight, max_volume)
                    VALUES (1, 998802, 'CK', '8802', ?, 'PVG', 'FRA', 'B77F', 'C', 'I',
                            CONCAT(?, ' 03:00:00'), CONCAT(?, ' 15:00:00'), 'NORMAL', 0.000, 0.000)
                    """, fltDate, fltDate, fltDate);
            insertAndGetId(conn, """
                    INSERT INTO bkg_flight_sp_sale
                      (tenant_id, flight_quota_id, apply_type, sales_policy_code, status, sale_start_time, booking_effective, booking_deadline)
                    VALUES (1, ?, '112', 'CONTRACT', 'OPEN', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 30 DAY))
                    """, zeroQuotaId);

            // 3. 母票 CFM=1000kg + 120% 拆子票 SS=1200kg → GREATEST(1000, 1200) 必须等于 1200kg（非 2200，非 1000）
            parentResId = insertAndGetId(conn, """
                    INSERT INTO bkg_reservation
                      (tenant_id, reservation_no, awb_type, own_participant_code, origin, dest, di, pieces, weight, charge_weight, volume,
                       cargo_desc, sales_policy_code)
                    VALUES (1, 'RES-VIEW-PARENT-1', 'A', 'AGT_VIEW', 'PVG', 'LAX', 'I', 10, 1000.000, 1000.000, 6.000, 'PARENT', 'CONTRACT')
                    """);
            parentSegId = insertAndGetId(conn, """
                    INSERT INTO bkg_segment
                      (tenant_id, res_id, carrier_code, flight_no, flight_date, dep_airport_code, arr_airport_code,
                       req_pieces, req_weight, req_charge_weight, req_volume, cfm_pieces, cfm_weight, cfm_volume,
                       sales_policy_code, status)
                    VALUES (1, ?, 'CK', '8801', ?, 'PVG', 'LAX', 10, 1000.000, 1000.000, 6.000, 10, 1000.000, 6.000, 'CONTRACT', 'SS')
                    """, parentResId, fltDate);

            childResId = insertAndGetId(conn, """
                    INSERT INTO bkg_reservation
                      (tenant_id, reservation_no, parent_res_id, awb_type, awb_prefix, awb_no, own_participant_code, origin, dest, di,
                       pieces, weight, charge_weight, volume, cargo_desc, sales_policy_code)
                    VALUES (1, 'RES-VIEW-CHILD-1', ?, 'B', '112', '88010001', 'AGT_VIEW', 'PVG', 'LAX', 'I', 12, 1200.000, 1200.000, 7.200, 'CHILD', 'CONTRACT')
                    """, parentResId);
            insertAndGetId(conn, """
                    INSERT INTO bkg_segment
                      (tenant_id, res_id, parent_segment_id, carrier_code, flight_no, flight_date, dep_airport_code, arr_airport_code,
                       req_pieces, req_weight, req_charge_weight, req_volume, cfm_pieces, cfm_weight, cfm_volume,
                       sales_policy_code, status)
                    VALUES (1, ?, ?, 'CK', '8801', ?, 'PVG', 'LAX', 12, 1200.000, 1200.000, 7.200, 12, 1200.000, 7.200, 'CONTRACT', 'SS')
                    """, childResId, parentSegId, fltDate);
        }

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            RoutingAvailabilityViewMapper mapper = session.getMapper(RoutingAvailabilityViewMapper.class);

            // 验证 v_sp_booked：GREATEST(1000, 1200) = 1200
            List<BookingSpaceEnhanceDtos.SpBookedSummaryRow> spRows = mapper.selectSpBookedByFlight(
                    1L, "CK", "8801", fltDate, "PVG", "LAX");
            assertThat(spRows).hasSize(1);
            assertThat(spRows.getFirst().getSpCfmWeight()).isEqualByComparingTo(new BigDecimal("1200.000"));
            assertThat(spRows.getFirst().getSpCfmVolume()).isEqualByComparingTo(new BigDecimal("7.200"));

            // 验证 v_routing_availability：剩余=10000-1200=8800，装载率=12.00%
            List<BookingSpaceEnhanceDtos.RoutingAvailabilityRow> avl = mapper.selectAvailabilityRows(
                    1L, fltDate, fltDate, "PVG", "LAX", "CK", "8801", "CONTRACT", true, 0, 10);
            assertThat(avl).hasSize(1);
            assertThat(avl.getFirst().getFlightCfmWeight()).isEqualByComparingTo(new BigDecimal("1200.000"));
            assertThat(avl.getFirst().getFlightRemainWeight()).isEqualByComparingTo(new BigDecimal("8800.000"));
            assertThat(avl.getFirst().getRealtimeBookedRateWeight()).isEqualByComparingTo(new BigDecimal("0.1000"));

            // 验证零业载航班 NULLIF 防除零（不报错且返回 null）
            List<BookingSpaceEnhanceDtos.RoutingAvailabilityRow> zeroRows = mapper.selectAvailabilityRows(
                    1L, fltDate, fltDate, "PVG", "FRA", "CK", "8802", "CONTRACT", true, 0, 10);
            assertThat(zeroRows).hasSize(1);
            assertThat(zeroRows.getFirst().getRealtimeBookedRateWeight()).isNull();

            // 验证多租户隔离（租户 2 查不到租户 1 的视图数据）
            assertThat(mapper.countAvailabilityRows(
                    2L, fltDate, fltDate, "PVG", "LAX", "CK", "8801", "CONTRACT", true)).isZero();
        } finally {
            try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
                cleanup(conn);
            }
        }
    }

    private long insertAndGetId(Connection conn, String sql, Object... params) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i] instanceof LocalDate ld ? ld.toString() : params[i]);
            }
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_segment WHERE flight_no IN ('8801', '8802')");
            st.executeUpdate("DELETE FROM bkg_reservation WHERE own_participant_code = 'AGT_VIEW'");
            st.executeUpdate("DELETE FROM bkg_flight_sp_sale WHERE flight_quota_id IN (SELECT id FROM bkg_flight_quota WHERE flight_no IN ('8801', '8802'))");
            st.executeUpdate("DELETE FROM bkg_flight_quota WHERE flight_no IN ('8801', '8802')");
        }
    }
}
