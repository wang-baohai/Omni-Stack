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
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.mapper.FltActypeCabinDoorMapper;
import com.omni.flight.mapper.FltActypeCabinMapper;
import com.omni.flight.mapper.FltActypeMapper;
import com.omni.flight.mapper.FltAircraftMaintenanceMapper;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltAirportWorkConfigMapper;
import com.omni.flight.mapper.FltCapacityAircraftMapper;
import com.omni.flight.mapper.FltCapacityIncomeVersionMapper;
import com.omni.flight.mapper.FltCapacityPlanFlightMapper;
import com.omni.flight.mapper.FltCapacityPlanMaintenanceMapper;
import com.omni.flight.mapper.FltCapacityPlanMapper;
import com.omni.flight.mapper.FltCapacityPublishFlightIdMapper;
import com.omni.flight.mapper.FltCapacityPublishFlightMapper;
import com.omni.flight.mapper.FltLoopRouteMapper;
import com.omni.flight.mapper.FltSeasonAirportScrMapper;
import com.omni.flight.mapper.FltSeasonAirportScrVersionMapper;
import com.omni.flight.mapper.FltSeasonApplyMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeDetailMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeMapper;
import com.omni.flight.mapper.FltSeasonPoolMapper;
import com.omni.flight.mapper.FltSeasonPoolPlanMapper;
import com.omni.flight.mapper.FltSeasonPoolStatisMapper;
import com.omni.flight.planning.AircraftSlotConstraintChecker;
import com.omni.flight.planning.CapacityPlanningEngine;
import com.omni.flight.security.FlightTenantTablePolicy;
import com.omni.flight.service.FlightIngestService;
import com.omni.flight.service.impl.FlightActypeServiceImpl;
import com.omni.flight.service.impl.FlightCapacityPlanServiceImpl;
import com.omni.flight.service.impl.FlightPoolPlanServiceImpl;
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
import org.mockito.Mockito;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WP-07 真实 MySQL 8.4 运力全链路集成测试：
 * 机型货舱门物理约束 → 闭环航线与运力池日展开 → 5 模式甘特自动编排 → 发布与 3 文件 ZIP 导出 → 多租户隔离。
 *
 * @author Omni-Stack Team
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class FlightCapacityGlobalFlowMysqlIT {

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
        FlightTenantTablePolicy policy = new FlightTenantTablePolicy();

        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                return new LongValue(ServiceIdentityContext.requireTenantId());
            }

            @Override
            public boolean ignoreTable(String tableName) {
                return !policy.appliesTo(tableName);
            }
        }));
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));

        MybatisConfiguration config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addInterceptor(interceptor);
        for (Class<?> mapper : List.of(
                FltActypeMapper.class, FltActypeCabinMapper.class, FltActypeCabinDoorMapper.class,
                FltAirportWorkConfigMapper.class, FltAirportMapper.class,
                FltLoopRouteMapper.class, FltSeasonPoolPlanMapper.class, FltSeasonPoolMapper.class,
                FltSeasonPoolStatisMapper.class, FltSeasonApplyMapper.class,
                FltSeasonFlightTimeMapper.class, FltSeasonFlightTimeDetailMapper.class,
                FltSeasonAirportScrMapper.class, FltSeasonAirportScrVersionMapper.class,
                FltCapacityAircraftMapper.class, FltAircraftMaintenanceMapper.class,
                FltCapacityIncomeVersionMapper.class, FltCapacityPlanMapper.class,
                FltCapacityPlanFlightMapper.class, FltCapacityPlanMaintenanceMapper.class,
                FltCapacityPublishFlightMapper.class, FltCapacityPublishFlightIdMapper.class)) {
            config.addMapper(mapper);
        }
        config.setEnvironment(new Environment("flight-wp07-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void actypePoolPlanFiveModeGanttPublishAndZipExportShouldWorkOnMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "flight_ops"));
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }

        LocalDate start = LocalDate.of(2027, 4, 1);
        LocalDate end = LocalDate.of(2027, 4, 3);

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            FlightActypeServiceImpl actypeService = new FlightActypeServiceImpl(
                    session.getMapper(FltActypeMapper.class),
                    session.getMapper(FltActypeCabinMapper.class),
                    session.getMapper(FltActypeCabinDoorMapper.class),
                    session.getMapper(FltAirportWorkConfigMapper.class));
            FlightPoolPlanServiceImpl poolService = new FlightPoolPlanServiceImpl(
                    session.getMapper(FltLoopRouteMapper.class),
                    session.getMapper(FltSeasonPoolPlanMapper.class),
                    session.getMapper(FltSeasonPoolMapper.class),
                    session.getMapper(FltSeasonPoolStatisMapper.class),
                    session.getMapper(FltSeasonApplyMapper.class),
                    session.getMapper(FltSeasonFlightTimeMapper.class),
                    session.getMapper(FltSeasonFlightTimeDetailMapper.class),
                    session.getMapper(FltSeasonAirportScrMapper.class),
                    session.getMapper(FltSeasonAirportScrVersionMapper.class),
                    session.getMapper(FltAirportMapper.class),
                    new FlightTimeZoneServiceImpl(session.getMapper(FltAirportMapper.class)));
            AircraftSlotConstraintChecker checker = new AircraftSlotConstraintChecker();
            FlightCapacityPlanServiceImpl capService = new FlightCapacityPlanServiceImpl(
                    session.getMapper(FltCapacityAircraftMapper.class),
                    session.getMapper(FltAircraftMaintenanceMapper.class),
                    session.getMapper(FltAirportWorkConfigMapper.class),
                    session.getMapper(FltCapacityIncomeVersionMapper.class),
                    session.getMapper(FltSeasonPoolMapper.class),
                    session.getMapper(FltCapacityPlanMapper.class),
                    session.getMapper(FltCapacityPlanFlightMapper.class),
                    session.getMapper(FltCapacityPlanMaintenanceMapper.class),
                    session.getMapper(FltCapacityPublishFlightMapper.class),
                    session.getMapper(FltCapacityPublishFlightIdMapper.class),
                    new CapacityPlanningEngine(checker),
                    checker,
                    Mockito.mock(FlightIngestService.class),
                    Mockito.mock(ReliableMessageRelay.class));

            // 1. 机型 + 货舱门物理约束落库并汇总校核
            FlightSeasonScrDtos.ActypeSaveRequest aReq = new FlightSeasonScrDtos.ActypeSaveRequest();
            aReq.setActypeCode("IT77F");
            aReq.setActypeDescription("IT Freighter");
            aReq.setBodyType("W");
            aReq.setMaxVolume(new BigDecimal("600.000"));
            aReq.setMaxPayload(new BigDecimal("100000.000"));
            var actype = actypeService.saveActype(null, aReq);

            FlightSeasonScrDtos.CabinDoorInput door = new FlightSeasonScrDtos.CabinDoorInput();
            door.setDoorCode("MD1");
            door.setDoorName("Main Door");
            door.setDoorWidthCm(305);
            door.setDoorHeightCm(250);
            FlightSeasonScrDtos.ActypeCabinSaveRequest cReq = new FlightSeasonScrDtos.ActypeCabinSaveRequest();
            cReq.setActypeId(actype.getId());
            cReq.setCabinType("MAIN_DECK");
            cReq.setMaxVolume(new BigDecimal("420.000"));
            cReq.setMaxPayload(new BigDecimal("75000.000"));
            cReq.setFloorAffordability(5000);
            cReq.setDoors(List.of(door));
            actypeService.saveCabin(null, cReq);

            FlightSeasonScrDtos.ActypeConstraintVO constraints = actypeService.getConstraintsByCode("IT77F");
            assertThat(constraints.maxDoorWidthCm()).isEqualTo(305);
            assertThat(constraints.maxDoorHeightCm()).isEqualTo(250);

            // 2. 闭环航线 + 航季运力池 + 日运力池展开
            FlightPlanningDtos.LoopLegItem legOut = new FlightPlanningDtos.LoopLegItem();
            legOut.setFlightNo("CK991");
            legOut.setDepAirport("PVG");
            legOut.setArrAirport("LAX");
            legOut.setFltWeek("1234567");
            FlightPlanningDtos.LoopLegItem legBack = new FlightPlanningDtos.LoopLegItem();
            legBack.setFlightNo("CK992");
            legBack.setDepAirport("LAX");
            legBack.setArrAirport("PVG");
            legBack.setFltWeek("1234567");
            FlightPlanningDtos.LoopRouteSaveRequest loopReq = new FlightPlanningDtos.LoopRouteSaveRequest();
            loopReq.setFlightSession("S27");
            loopReq.setLoopCode("IT-LOOP-1");
            loopReq.setStartDate(start);
            loopReq.setEndDate(end);
            loopReq.setLegs(List.of(legOut, legBack));
            assertThat(poolService.saveLoopRoute(null, loopReq).getId()).isPositive();

            FlightPlanningDtos.PoolStopLegInput stop = new FlightPlanningDtos.PoolStopLegInput();
            stop.setDepAirport("PVG");
            stop.setArrAirport("LAX");
            stop.setDepTimeBj(LocalTime.of(1, 30));
            stop.setArrTimeBj(LocalTime.of(13, 30));
            FlightPlanningDtos.PoolPlanSaveRequest poolReq = new FlightPlanningDtos.PoolPlanSaveRequest();
            poolReq.setFlightSession("S27");
            poolReq.setFlightCarrierNo("CK991");
            poolReq.setActype("IT77F");
            poolReq.setFltWeekBj("1234567");
            poolReq.setStartDate(start);
            poolReq.setEndDate(end);
            poolReq.setStops(List.of(stop));
            var savedPool = poolService.savePoolPlan(null, poolReq);
            int dailyCount = poolService.generatePoolForPlan(savedPool.getId());
            assertThat(dailyCount).isEqualTo(3);

            // 3. 机队 + 5 模式甘特图自动编排(WEEKLY_PREDICT) + 草稿保存 + 发布 + 三文件 ZIP 导出
            FlightPlanningDtos.CapacityAircraftSaveRequest acReq = new FlightPlanningDtos.CapacityAircraftSaveRequest();
            acReq.setAcNo("B-IT99");
            acReq.setAcType("IT77F");
            acReq.setDefaultAirport("PVG");
            capService.saveAircraft(null, acReq);

            FlightPlanningDtos.CapacityScheduleRequest schedReq = new FlightPlanningDtos.CapacityScheduleRequest();
            schedReq.setFlightSession("S27");
            schedReq.setPlanType("WEEKLY");
            schedReq.setScheduleMode("WEEKLY_PREDICT");
            schedReq.setStartDate(start);
            schedReq.setEndDate(end);
            schedReq.setPredictVirtualAircraftNum(1);
            FlightPlanningDtos.CapacityScheduleResultVO sched = capService.runAutoSchedule(schedReq);
            List<FlightPlanningDtos.GanttFlightItem> flights = sched.aircraftRows().stream()
                    .flatMap(r -> r.flights().stream()).toList();
            // 单程 PVG->LAX 在 1 架实机(B-IT99) + 1 架虚拟飞机(虚拟飞机01) 下严格执行站序连续：排 2 班 + 未排 1 班
            assertThat(flights).hasSize(2);
            assertThat(flights).anyMatch(f -> "B-IT99".equals(f.getAcNo()) && !f.isPredict());
            assertThat(flights).anyMatch(FlightPlanningDtos.GanttFlightItem::isPredict);
            assertThat(sched.unassignedGroups()).isEqualTo(1);

            // 含虚拟飞机直接保存草稿必须被强规则拦截
            FlightPlanningDtos.CapacityPlanSaveRequest badDraft = new FlightPlanningDtos.CapacityPlanSaveRequest();
            badDraft.setPlanName("IT-WEEKLY-PLAN");
            badDraft.setPlanType("WEEKLY");
            badDraft.setPlanSeason("S27");
            badDraft.setScheduleMode("WEEKLY_PREDICT");
            badDraft.setPlanStartDate(start);
            badDraft.setPlanEndDate(end);
            badDraft.setTotalFlight(flights.size());
            badDraft.setFlights(flights);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> capService.savePlanDraft(badDraft))
                    .hasMessageContaining("预测虚拟飞机");

            // 仅保留实机班次保存正式草稿 → 发布 → 导出 3 文件 ZIP
            List<FlightPlanningDtos.GanttFlightItem> realFlights = flights.stream().filter(f -> !f.isPredict()).toList();
            FlightPlanningDtos.CapacityPlanSaveRequest draftReq = new FlightPlanningDtos.CapacityPlanSaveRequest();
            draftReq.setPlanName("IT-WEEKLY-PLAN");
            draftReq.setPlanType("WEEKLY");
            draftReq.setPlanSeason("S27");
            draftReq.setScheduleMode("WEEKLY_PREDICT");
            draftReq.setPlanStartDate(start);
            draftReq.setPlanEndDate(end);
            draftReq.setTotalFlight(realFlights.size());
            draftReq.setFlights(realFlights);
            var draft = capService.savePlanDraft(draftReq);

            FlightPlanningDtos.CapacityPlanPublishResultVO pub = capService.publishPlan(draft.getId(), false);
            assertThat(pub.totalPublishedFlights()).isEqualTo(1);

            byte[] zipBytes = capService.exportPlanZip(draft.getId());
            List<String> zipNames = new ArrayList<>();
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                ZipEntry e;
                while ((e = zis.getNextEntry()) != null) {
                    zipNames.add(e.getName());
                }
            }
            assertThat(zipNames).hasSize(3);

            // 4. 多租户隔离验证（租户 2 查不到租户 1 的机型与编排计划）
            ServiceIdentityContext.set(new ServiceRequestIdentity(2L, 2L, "tenant2_ops"));
            assertThat(actypeService.pageActypes(1, 10, "IT77F", null).getTotal()).isZero();
            assertThat(capService.pagePlans(1, 10, "S27", "WEEKLY").getTotal()).isZero();
        } finally {
            try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
                cleanup(conn);
            }
        }
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM flt_capacity_publish_flight WHERE flight_no = '991'");
            st.executeUpdate("DELETE FROM flt_capacity_plan_flight WHERE flight_no = '991'");
            st.executeUpdate("DELETE FROM flt_capacity_plan WHERE plan_name = 'IT-WEEKLY-PLAN'");
            st.executeUpdate("DELETE FROM flt_capacity_aircraft WHERE ac_no = 'B-IT99'");
            st.executeUpdate("DELETE FROM flt_season_pool WHERE flight_session = 'S27'");
            st.executeUpdate("DELETE FROM flt_season_pool_plan WHERE flight_session = 'S27'");
            st.executeUpdate("DELETE FROM flt_loop_route WHERE loop_code = 'IT-LOOP-1'");
            st.executeUpdate("DELETE FROM flt_actype_cabin_door WHERE cabin_id IN (SELECT id FROM flt_actype_cabin WHERE actype_id IN (SELECT id FROM flt_actype WHERE actype_code = 'IT77F'))");
            st.executeUpdate("DELETE FROM flt_actype_cabin WHERE actype_id IN (SELECT id FROM flt_actype WHERE actype_code = 'IT77F')");
            st.executeUpdate("DELETE FROM flt_actype WHERE actype_code = 'IT77F'");
        }
    }
}
