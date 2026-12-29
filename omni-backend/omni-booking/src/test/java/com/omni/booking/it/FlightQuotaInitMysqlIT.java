package com.omni.booking.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.mapper.BkgFlightInitLogMapper;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.BkgPresetSpSwitchDetailMapper;
import com.omni.booking.mapper.BkgPresetSpSwitchMapper;
import com.omni.booking.security.BookingTenantTablePolicy;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.impl.FlightQuotaInitServiceImpl;
import com.omni.booking.service.impl.PresetSpSwitchServiceImpl;
import com.omni.booking.service.impl.RouteAvailabilityServiceImpl;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * WP-04 真实 MySQL 8.4 集成测试：两次自动初始化幂等、人工整航班/航站重建边界、多航段销售政策交集。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class FlightQuotaInitMysqlIT {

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
        BookingTenantTablePolicy tenantPolicy = new BookingTenantTablePolicy();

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
        config.addMapper(BkgFlightQuotaMapper.class);
        config.addMapper(BkgFlightSpSaleMapper.class);
        config.addMapper(BkgFlightInitLogMapper.class);
        config.addMapper(BkgPresetSpSwitchMapper.class);
        config.addMapper(BkgPresetSpSwitchDetailMapper.class);
        config.setEnvironment(new Environment("booking-wp04-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void autoInitIdempotencyManualRebuildAndPolicyIntersectionShouldWorkOnMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        LocalDateTime depTime = LocalDateTime.now().plusHours(48).withNano(0);
        LocalDate flightDate = depTime.toLocalDate();

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }

        FlightInternalClient flightClient = Mockito.mock(FlightInternalClient.class);
        PricingInternalClient pricingClient = Mockito.mock(PricingInternalClient.class);
        BookingConfigFlagService flagService = Mockito.mock(BookingConfigFlagService.class);

        InternalServiceContracts.DynamicLegDTO leg1 = new InternalServiceContracts.DynamicLegDTO();
        leg1.setId(90001L);
        leg1.setCarrierCode("CK");
        leg1.setFlightNo("777");
        leg1.setFlightDate(flightDate);
        leg1.setDepAirportCode("PVG");
        leg1.setArrAirportCode("LAX");
        leg1.setSerialNo(1);
        leg1.setActype("B77F");
        leg1.setFlightCategory("C");
        leg1.setDi("I");
        leg1.setPlanDepTimeLc(depTime);
        leg1.setPlanArrTimeLc(depTime.plusHours(12));

        InternalServiceContracts.DynamicLegDTO rfs = new InternalServiceContracts.DynamicLegDTO();
        rfs.setId(90002L);
        rfs.setCarrierCode("CK");
        rfs.setFlightNo("9777");
        rfs.setFlightDate(flightDate);
        rfs.setDepAirportCode("PVG");
        rfs.setArrAirportCode("HGH");
        rfs.setSerialNo(1);
        rfs.setActype("RFS");
        rfs.setFlightCategory("C");
        rfs.setDi("D");
        rfs.setPlanDepTimeLc(depTime);
        rfs.setPlanArrTimeLc(depTime.plusHours(3));

        InternalServiceContracts.PayloadResolveDTO payload = new InternalServiceContracts.PayloadResolveDTO();
        payload.setMaxWeight("102000.000");
        payload.setMaxVolume("612.000");
        payload.setSourceType("PAYLOAD_INFO");

        InternalServiceContracts.SalesPolicyDTO std112 = new InternalServiceContracts.SalesPolicyDTO();
        std112.setSalesPolicyCode("STD_112");
        InternalServiceContracts.SalesPolicyDTO contract = new InternalServiceContracts.SalesPolicyDTO();
        contract.setSalesPolicyCode("CONTRACT");

        when(flightClient.listDynamicsByDateRange(eq(1L), eq(1L), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(R.ok(List.of(leg1, rfs)));
        when(flightClient.resolvePayload(eq(1L), eq(1L), any())).thenReturn(R.ok(payload));
        when(pricingClient.listBasePolicies(1L, 1L))
                .thenReturn(R.ok(Map.of("112", List.of(std112, contract), "SPA", List.of())));
        when(flagService.isEnabled(BookingSpaceDtos.FLAG_SALES_POLICY_EXTERNAL)).thenReturn(false);
        when(pricingClient.matchSalesPolicies(eq(1L), any())).thenReturn(R.ok(List.of("CONTRACT")));

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            PresetSpSwitchServiceImpl presetService = new PresetSpSwitchServiceImpl(
                    session.getMapper(BkgPresetSpSwitchMapper.class),
                    session.getMapper(BkgPresetSpSwitchDetailMapper.class), null);
            FlightQuotaInitServiceImpl initService = new FlightQuotaInitServiceImpl(
                    flightClient, pricingClient, presetService,
                    session.getMapper(BkgFlightQuotaMapper.class),
                    session.getMapper(BkgFlightSpSaleMapper.class),
                    session.getMapper(BkgFlightInitLogMapper.class),
                    null);
            RouteAvailabilityServiceImpl routeService = new RouteAvailabilityServiceImpl(
                    session.getMapper(BkgFlightQuotaMapper.class),
                    session.getMapper(BkgFlightSpSaleMapper.class),
                    null,
                    flagService, pricingClient);

            // 1. 第一次自动初始化：创建 2 条配额（1 货机 + 1 RFS）
            BookingSpaceDtos.FlightInitResult run1 = initService.runAutoInit(flightDate, 2);
            assertThat(run1.createdCount()).isEqualTo(2);
            assertThat(run1.failedCount()).isZero();

            // 2. 第二次自动初始化：完全幂等，updated=2, created=0
            BookingSpaceDtos.FlightInitResult run2 = initService.runAutoInit(flightDate, 2);
            assertThat(run2.createdCount()).isZero();
            assertThat(run2.updatedCount()).isEqualTo(2);

            // 3. 人工整航班重建
            BookingSpaceDtos.ManualRebuildFlightRequest rebuildReq = new BookingSpaceDtos.ManualRebuildFlightRequest();
            rebuildReq.setCarrierCode("CK");
            rebuildReq.setFlightNo("777");
            rebuildReq.setFlightDate(flightDate);
            BookingSpaceDtos.FlightInitResult rebuilt = initService.rebuildFlight(rebuildReq);
            assertThat(rebuilt.handledCount()).isEqualTo(1);
            assertThat(rebuilt.failedCount()).isZero();

            // 4. 查询每日航班与多航段（货机+RFS）销售政策本地 ∩ 外部交集
            var page = routeService.pageDailyFlight(1, 10, flightDate, flightDate, "PVG", "LAX", "CK", "777");
            assertThat(page.getRecords()).hasSize(1);
            Long quotaId = page.getRecords().getFirst().flightQuotaId();
            assertThat(page.getRecords().getFirst().openSalesPolicies()).containsExactlyInAnyOrder("CONTRACT", "STD_112");

            var rfsPage = routeService.pageDailyFlight(1, 10, flightDate, flightDate, "PVG", "HGH", "CK", "9777");
            assertThat(rfsPage.getRecords()).hasSize(1);
            assertThat(rfsPage.getRecords().getFirst().openSalesPolicies()).isEmpty();
            Long rfsQuotaId = rfsPage.getRecords().getFirst().flightQuotaId();

            BookingSpaceDtos.RouteSalesPolicyQuery spQuery = new BookingSpaceDtos.RouteSalesPolicyQuery();
            spQuery.setFlightQuotaIds(List.of(quotaId, rfsQuotaId));
            spQuery.setOrigin("PVG");
            spQuery.setDest("LAX");
            spQuery.setDi("I");
            assertThat(routeService.selectSalesPolicyCodes(spQuery)).containsExactly("CONTRACT");
        }

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_flight_sp_sale WHERE flight_quota_id IN (SELECT id FROM bkg_flight_quota WHERE flight_no IN ('777', '9777'))");
            st.executeUpdate("DELETE FROM bkg_flight_quota WHERE flight_no IN ('777', '9777')");
            st.executeUpdate("DELETE FROM bkg_flight_init_log WHERE batch_no LIKE 'INIT-%'");
        }
    }
}
