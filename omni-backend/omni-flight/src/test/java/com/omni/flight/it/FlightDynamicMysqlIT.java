package com.omni.flight.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.mapper.FltAircraftPayloadTemplateMapper;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltAirportShareConfigMapper;
import com.omni.flight.mapper.FltDynamicChangeLogMapper;
import com.omni.flight.mapper.FltDynamicFlightMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltPayloadMapper;
import com.omni.flight.mapper.FltRfsRouteMapper;
import com.omni.flight.mapper.FltScheduleLegMapper;
import com.omni.flight.mapper.FltScheduleLogMapper;
import com.omni.flight.mapper.FltScheduleMapper;
import com.omni.flight.mapper.FltTransitConnectRuleMapper;
import com.omni.flight.security.FlightTenantTablePolicy;
import com.omni.flight.service.impl.FlightAirportServiceImpl;
import com.omni.flight.service.impl.FlightDynamicServiceImpl;
import com.omni.flight.service.impl.FlightPayloadServiceImpl;
import com.omni.flight.service.impl.FlightScheduleGeneratorServiceImpl;
import com.omni.flight.service.impl.FlightScheduleServiceImpl;
import com.omni.flight.service.impl.FlightTimeZoneServiceImpl;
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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WP-02 真实 MySQL 8.4 集成测试：14天排班幂等生成、三级业载解析、状态变更 Outbox 写入与乐观锁 409。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class FlightDynamicMysqlIT {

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
        FlightTenantTablePolicy tenantPolicy = new FlightTenantTablePolicy();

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
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));

        MybatisConfiguration config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addInterceptor(interceptor);
        config.addMapper(FltAirportMapper.class);
        config.addMapper(FltAirportShareConfigMapper.class);
        config.addMapper(FltRfsRouteMapper.class);
        config.addMapper(FltTransitConnectRuleMapper.class);
        config.addMapper(FltAircraftPayloadTemplateMapper.class);
        config.addMapper(FltDynamicFlightMapper.class);
        config.addMapper(FltDynamicLegMapper.class);
        config.addMapper(FltDynamicChangeLogMapper.class);
        config.addMapper(FltScheduleMapper.class);
        config.addMapper(FltScheduleLegMapper.class);
        config.addMapper(FltScheduleLogMapper.class);
        config.addMapper(FltPayloadMapper.class);
        config.setEnvironment(new Environment("flight-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void scheduleGenerationOutboxAndOptimisticLockShouldWorkOnMysql() throws Exception {
        LocalDate testDate = LocalDate.of(2027, 1, 15);
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn, testDate);
        }

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            FltDynamicFlightMapper flightMapper = session.getMapper(FltDynamicFlightMapper.class);
            FltDynamicLegMapper legMapper = session.getMapper(FltDynamicLegMapper.class);
            FltDynamicChangeLogMapper changeLogMapper = session.getMapper(FltDynamicChangeLogMapper.class);
            FltScheduleMapper scheduleMapper = session.getMapper(FltScheduleMapper.class);
            FltScheduleLegMapper scheduleLegMapper = session.getMapper(FltScheduleLegMapper.class);
            FltScheduleLogMapper scheduleLogMapper = session.getMapper(FltScheduleLogMapper.class);
            FltPayloadMapper payloadMapper = session.getMapper(FltPayloadMapper.class);
            FltAircraftPayloadTemplateMapper tplMapper = session.getMapper(FltAircraftPayloadTemplateMapper.class);
            FltAirportMapper airportMapper = session.getMapper(FltAirportMapper.class);
            FltAirportShareConfigMapper shareMapper = session.getMapper(FltAirportShareConfigMapper.class);
            FltRfsRouteMapper rfsMapper = session.getMapper(FltRfsRouteMapper.class);
            FltTransitConnectRuleMapper transitMapper = session.getMapper(FltTransitConnectRuleMapper.class);

            FlightAirportServiceImpl airportService = new FlightAirportServiceImpl(airportMapper, shareMapper);
            FlightTimeZoneServiceImpl timeZoneService = new FlightTimeZoneServiceImpl(airportMapper);

            Connection rawConn = session.getConnection();
            ReliableMessageRelay jdbcOutboxRelay = new ReliableMessageRelay() {
                @Override
                public void send(String bindingName, Object payload, Long tenantId) {
                    send(bindingName, payload, tenantId, UUID.randomUUID().toString());
                }

                @Override
                public void send(String bindingName, Object payload, Long tenantId, String msgKey) {
                    try (PreparedStatement ps = rawConn.prepareStatement(
                            "INSERT INTO sys_mq_message (msg_id, topic, binding_name, msg_key, payload, broker_type, status, retry_count, max_retry, service_name, tenant_id) "
                                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?)")) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, "flight-domain-event");
                        ps.setString(3, bindingName);
                        ps.setString(4, msgKey);
                        ps.setString(5, payload.toString());
                        ps.setString(6, "rocketmq");
                        ps.setInt(7, 0);
                        ps.setInt(8, 0);
                        ps.setInt(9, 3);
                        ps.setString(10, "omni-flight");
                        ps.setLong(11, tenantId);
                        ps.executeUpdate();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }
            };

            FlightScheduleServiceImpl scheduleService = new FlightScheduleServiceImpl(
                    scheduleMapper, scheduleLegMapper, scheduleLogMapper, flightMapper, legMapper,
                    payloadMapper, tplMapper, airportService, timeZoneService, jdbcOutboxRelay);
            FlightScheduleGeneratorServiceImpl generator = new FlightScheduleGeneratorServiceImpl(scheduleService);

            // 1. 首次生成 2 天排班：9 条班期 * 2 天 = 18 条航段 + 18 条业载
            FlightDtos.GenerateScheduleResult run1 = generator.generateSchedule(testDate, 2);
            assertThat(run1.createdLegs()).isEqualTo(18);
            assertThat(run1.createdPayloads()).isEqualTo(18);
            assertThat(run1.skippedLegs()).isZero();

            // 2. 二次幂等重跑：全部跳过，0 重复
            FlightDtos.GenerateScheduleResult run2 = generator.generateSchedule(testDate, 2);
            assertThat(run2.createdLegs()).isZero();
            assertThat(run2.skippedLegs()).isEqualTo(18);

            // 3. 业载解析验证
            FlightPayloadServiceImpl payloadService = new FlightPayloadServiceImpl(
                    payloadMapper, legMapper, tplMapper, airportService);

            FlightDynamicServiceImpl dynamicService = new FlightDynamicServiceImpl(
                    legMapper, flightMapper, changeLogMapper, airportMapper, rfsMapper,
                    transitMapper, tplMapper, airportService, timeZoneService, jdbcOutboxRelay);

            FlightDtos.DynamicLegVO ck221 = dynamicService.getByKey("CK", "221", testDate, "PVG", "LAX");
            assertThat(ck221).isNotNull();

            FlightDtos.PayloadResolveVO resolved = payloadService.resolvePayload(ck221.id());
            assertThat(resolved.maxWeight()).isEqualTo("102000.000");
            assertThat(resolved.maxVolume()).isEqualTo("612.000");

            FlightDtos.DynamicLegStatusRequest delayReq = new FlightDtos.DynamicLegStatusRequest();
            delayReq.setFlightStatus("DELAYED");
            delayReq.setVersion(ck221.version());
            FlightDtos.DynamicLegVO delayed = dynamicService.transitionStatus(ck221.id(), delayReq);
            assertThat(delayed.flightStatus()).isEqualTo("DELAYED");
            assertThat(delayed.version()).isEqualTo(ck221.version() + 1);

            // 使用陈旧 version 再次更新必须触发乐观锁 409
            FlightDtos.DynamicLegStatusRequest staleReq = new FlightDtos.DynamicLegStatusRequest();
            staleReq.setFlightStatus("CANCEL");
            staleReq.setVersion(ck221.version());
            assertThatThrownBy(() -> dynamicService.transitionStatus(ck221.id(), staleReq))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("并发冲突");

            // 验证 Outbox 表确实落库了该航班动态变更事件
            try (PreparedStatement ps = rawConn.prepareStatement(
                    "SELECT COUNT(*) FROM sys_mq_message WHERE binding_name = 'flight-domain-out-0' AND msg_key LIKE ?")) {
                ps.setString(1, "flt-chg-" + ck221.id() + "-%");
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isGreaterThanOrEqualTo(1);
                }
            }
        }

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn, testDate);
        }
    }

    private void cleanup(Connection conn, LocalDate testDate) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM flt_dynamic_change_log WHERE flight_date >= '" + testDate + "'");
            st.executeUpdate("DELETE FROM flt_payload WHERE dynamic_leg_id IN (SELECT id FROM flt_dynamic_leg WHERE flight_date >= '" + testDate + "')");
            st.executeUpdate("DELETE FROM flt_dynamic_leg WHERE flight_date >= '" + testDate + "'");
            st.executeUpdate("DELETE FROM flt_dynamic_flight WHERE flight_date >= '" + testDate + "'");
            st.executeUpdate("DELETE FROM sys_mq_message WHERE binding_name = 'flight-domain-out-0' AND (msg_key LIKE 'flt-chg-%' OR msg_key LIKE 'flt-sch-%')");
        }
    }
}
