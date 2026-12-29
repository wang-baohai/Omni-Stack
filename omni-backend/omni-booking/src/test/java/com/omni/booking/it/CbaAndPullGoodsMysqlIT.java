package com.omni.booking.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgCargoStockAwbMapper;
import com.omni.booking.mapper.BkgCargoStockUldMapper;
import com.omni.booking.mapper.BkgCbaFlightRemarkMapper;
import com.omni.booking.mapper.BkgCbaMsgLogMapper;
import com.omni.booking.mapper.BkgCbaPublishContentMapper;
import com.omni.booking.mapper.BkgCbaPublishLegMapper;
import com.omni.booking.mapper.BkgCbaPublishMapper;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgPullGoodsUldMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.security.BookingTenantTablePolicy;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.BookingRuleService;
import com.omni.booking.service.impl.BookingApproveServiceImpl;
import com.omni.booking.service.impl.CargoStockSimulatorServiceImpl;
import com.omni.booking.service.impl.CbaPublishServiceImpl;
import com.omni.booking.service.impl.FblMessageSimulator;
import com.omni.booking.service.impl.PreloadingSimulatorServiceImpl;
import com.omni.booking.service.impl.PullGoodsServiceImpl;
import com.omni.booking.service.impl.SingleApproveTxService;
import com.omni.booking.validation.BookingValidator;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.common.core.mq.ReliableMessageRelay;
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

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * WP-08 真实 MySQL 8.4 集成测试：
 * 1) CBA 版本递增发布（v1 -> v2）与 FBL 报文日志持久化及 Outbox 投递；
 * 2) SS 订舱一键模拟拉货入库 → 补运至次日航班 → 次日航班批舱收益看板精确计入补运费用。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class CbaAndPullGoodsMysqlIT {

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
            @Override public Expression getTenantId() { return new LongValue(ServiceIdentityContext.requireTenantId()); }
            @Override public boolean ignoreTable(String tableName) { return !tenantPolicy.appliesTo(tableName); }
        }));
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));

        MybatisConfiguration config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addInterceptor(interceptor);
        config.addMapper(BkgReservationMapper.class);
        config.addMapper(BkgSegmentMapper.class);
        config.addMapper(BkgFlightQuotaMapper.class);
        config.addMapper(BkgFlightSpSaleMapper.class);
        config.addMapper(BkgCbaFlightRemarkMapper.class);
        config.addMapper(BkgCbaPublishMapper.class);
        config.addMapper(BkgCbaPublishLegMapper.class);
        config.addMapper(BkgCbaPublishContentMapper.class);
        config.addMapper(BkgCbaMsgLogMapper.class);
        config.addMapper(BkgCargoStockUldMapper.class);
        config.addMapper(BkgCargoStockAwbMapper.class);
        config.addMapper(BkgPullGoodsUldMapper.class);
        config.addMapper(BkgPullGoodsItemMapper.class);
        config.setEnvironment(new Environment("booking-wp08-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void cbaPublishVersionIncrementAndPullGoodsRevenueRollupShouldWorkOnMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }

        LocalDate d1 = LocalDate.of(2026, 9, 20);
        LocalDate d2 = LocalDate.of(2026, 9, 21);

        FlightInternalClient flightClient = Mockito.mock(FlightInternalClient.class);
        when(flightClient.listDynamicsByDateRange(any(), any(), any(), any(), any(), any(), eq(true)))
                .thenReturn(R.ok(List.of()));
        when(flightClient.getDynamicByKey(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(R.ok(null));

        PricingInternalClient pricingClient = Mockito.mock(PricingInternalClient.class);
        InternalServiceContracts.FlightCostDTO costDto = new InternalServiceContracts.FlightCostDTO();
        costDto.setVarCostSubtotal("700.0000");
        costDto.setChargeSubtotalDisplay("0.07");
        when(pricingClient.queryFlightCost(any(), any(), any(), any(), any(), any())).thenReturn(R.ok(costDto));

        BookingConfigFlagService flagService = Mockito.mock(BookingConfigFlagService.class);
        when(flagService.isEnabled(any())).thenReturn(false);

        List<String> outboxEvents = new ArrayList<>();
        ReliableMessageRelay relay = Mockito.mock(ReliableMessageRelay.class);
        Mockito.doAnswer(inv -> {
            outboxEvents.add(inv.getArgument(0) + ":" + inv.getArgument(3));
            return null;
        }).when(relay).send(any(), any(), any(), any());

        try (SqlSession s = sqlSessionFactory.openSession(true)) {
            BkgReservationMapper resMapper = s.getMapper(BkgReservationMapper.class);
            BkgSegmentMapper segMapper = s.getMapper(BkgSegmentMapper.class);

            // 准备已确认 SS 订舱
            BkgReservation res = new BkgReservation();
            res.setTenantId(1L);
            res.setReservationNo("RES-WP08-001");
            res.setAwbPrefix("112");
            res.setAwbNo("10000012");
            res.setAwbType("N");
            res.setDi("I");
            res.setOrigin("PVG");
            res.setDest("LAX");
            res.setOwnParticipantCode("AGT001");
            res.setSalesPolicyCode("SP-GEN");
            res.setPieces(10);
            res.setWeight(new BigDecimal("200.000"));
            res.setChargeWeight(new BigDecimal("200.000"));
            res.setVolume(new BigDecimal("1.200"));
            res.setCargoDesc("CONSOL CARGO");
            res.setRatePrice(new BigDecimal("25.0000"));
            res.setOwnerUserId(1L);
            resMapper.insert(res);

            BkgSegment seg = new BkgSegment();
            seg.setTenantId(1L);
            seg.setResId(res.getId());
            seg.setCarrierCode("MU");
            seg.setFlightNo("587");
            seg.setFlightDate(d1);
            seg.setDepAirportCode("PVG");
            seg.setArrAirportCode("LAX");
            seg.setSalesPolicyCode("SP-GEN");
            seg.setStatus("SS");
            seg.setReqPieces(10);
            seg.setReqWeight(new BigDecimal("200.000"));
            seg.setReqChargeWeight(new BigDecimal("200.000"));
            seg.setReqVolume(new BigDecimal("1.200"));
            seg.setCfmPieces(10);
            seg.setCfmWeight(new BigDecimal("200.000"));
            seg.setCfmChargeWeight(new BigDecimal("200.000"));
            seg.setCfmVolume(new BigDecimal("1.200"));
            seg.setPrice(new BigDecimal("25.0000"));
            seg.setFee(new BigDecimal("5000.0000"));
            segMapper.insert(seg);

            // 1. CBA 连续发布两次验证版本递增与 FBL 日志
            CbaPublishServiceImpl cbaService = new CbaPublishServiceImpl(
                    segMapper, resMapper, s.getMapper(BkgPullGoodsItemMapper.class),
                    s.getMapper(BkgCbaFlightRemarkMapper.class), s.getMapper(BkgCbaPublishMapper.class),
                    s.getMapper(BkgCbaPublishLegMapper.class), s.getMapper(BkgCbaPublishContentMapper.class),
                    s.getMapper(BkgCbaMsgLogMapper.class),
                    new PreloadingSimulatorServiceImpl(flightClient), new FblMessageSimulator(),
                    relay, new ObjectMapper().findAndRegisterModules());

            BookingDownstreamDtos.CbaPublishRequest pubReq = new BookingDownstreamDtos.CbaPublishRequest();
            pubReq.setCarrierCode("MU");
            pubReq.setFlightNo("587");
            pubReq.setFlightDate(d1);
            pubReq.setAirportCode("PVG");

            BookingDownstreamDtos.CbaPublishVO v1 = cbaService.publishCba(pubReq);
            BookingDownstreamDtos.CbaPublishVO v2 = cbaService.publishCba(pubReq);
            assertThat(v1.publishCount()).isEqualTo(1);
            assertThat(v2.publishCount()).isEqualTo(2);
            assertThat(v2.fblText()).contains("112-10000012");
            assertThat(cbaService.listMsgLogs(v2.id())).hasSize(2);
            assertThat(outboxEvents).hasSize(4);

            // 2. SS 订舱一键模拟拉货入库 → 补运至次日航班 d2
            CargoStockSimulatorServiceImpl stockService = new CargoStockSimulatorServiceImpl(
                    s.getMapper(BkgCargoStockUldMapper.class), s.getMapper(BkgCargoStockAwbMapper.class),
                    resMapper, segMapper);
            BookingDownstreamDtos.SimulatePullFromBookingRequest pullIn = new BookingDownstreamDtos.SimulatePullFromBookingRequest();
            pullIn.setResId(res.getId());
            pullIn.setSegmentId(seg.getId());
            pullIn.setBoardNo("PMC-WP08-01");
            pullIn.setUldType("PMC");
            BookingDownstreamDtos.CargoStockUldVO stock = stockService.simulatePullFromBooking(pullIn);
            assertThat(stock.awbs()).hasSize(1);

            FlightDepartureGuard depGuard = new FlightDepartureGuard(flagService, flightClient);
            PullGoodsServiceImpl pullService = new PullGoodsServiceImpl(
                    s.getMapper(BkgCargoStockUldMapper.class), s.getMapper(BkgCargoStockAwbMapper.class),
                    s.getMapper(BkgPullGoodsUldMapper.class), s.getMapper(BkgPullGoodsItemMapper.class),
                    depGuard);
            BookingDownstreamDtos.PullGoodsItemInput pgIn = new BookingDownstreamDtos.PullGoodsItemInput();
            pgIn.setStockAwbId(stock.awbs().getFirst().id());
            pgIn.setRepCarrierCode("MU");
            pgIn.setRepFlightNo("587");
            pgIn.setRepFlightDate(d2);
            pgIn.setRepPieces(10);
            pgIn.setRepWeight(new BigDecimal("200.000"));
            BookingDownstreamDtos.SavePullGoodsRequest savePg = new BookingDownstreamDtos.SavePullGoodsRequest();
            savePg.setStockUldId(stock.id());
            savePg.setItems(List.of(pgIn));
            List<BookingDownstreamDtos.PullGoodsItemVO> savedPg = pullService.savePullGoods(savePg);
            assertThat(savedPg).hasSize(1);
            assertThat(savedPg.getFirst().fee()).isEqualTo("5000.0000");

            // 3. 验证次日航班 d2 的批舱聚合看板精确计入补运费用 5000.0000 与边贡 4300.0000
            Executor directExec = Runnable::run;
            BookingApproveServiceImpl approveService = new BookingApproveServiceImpl(
                    s.getMapper(BkgFlightQuotaMapper.class), resMapper, segMapper,
                    s.getMapper(BkgCbaFlightRemarkMapper.class), s.getMapper(BkgPullGoodsItemMapper.class),
                    flightClient, pricingClient, Mockito.mock(BookingRuleService.class),
                    depGuard, Mockito.mock(BookingValidator.class),
                    Mockito.mock(SingleApproveTxService.class), relay,
                    new ObjectMapper().findAndRegisterModules(), directExec);

            BookingWorkbenchDtos.ApproveFlightQuotaSummaryVO summary =
                    approveService.getApproveFlightQuota("MU", "587", d2, "PVG", "LAX");
            assertThat(summary.pullGoodsFee()).isEqualTo("5000.0000");
            assertThat(summary.marginContribution()).isEqualTo("4300.0000");
        }
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_pull_goods_item");
            st.executeUpdate("DELETE FROM bkg_pull_goods_uld");
            st.executeUpdate("DELETE FROM bkg_cargo_stock_awb");
            st.executeUpdate("DELETE FROM bkg_cargo_stock_uld");
            st.executeUpdate("DELETE FROM bkg_cba_msg_log");
            st.executeUpdate("DELETE FROM bkg_cba_publish_content");
            st.executeUpdate("DELETE FROM bkg_cba_publish_leg");
            st.executeUpdate("DELETE FROM bkg_cba_publish");
            st.executeUpdate("DELETE FROM bkg_cba_flight_remark");
            st.executeUpdate("DELETE FROM bkg_segment");
            st.executeUpdate("DELETE FROM bkg_reservation");
        }
    }
}
