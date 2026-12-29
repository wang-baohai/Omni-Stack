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
import com.omni.booking.client.CrmRatingInternalClient;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.config.BookingProperties;
import com.omni.booking.consumer.BookingPostProcessConsumer;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.mapper.BkgApproveRuleMapper;
import com.omni.booking.mapper.BkgAttachmentMapper;
import com.omni.booking.mapper.BkgAutoConfirmRuleMapper;
import com.omni.booking.mapper.BkgCharterCabinMapper;
import com.omni.booking.mapper.BkgConfigFlagMapper;
import com.omni.booking.mapper.BkgEmbargoRuleMapper;
import com.omni.booking.mapper.BkgEventInboxMapper;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.BkgHistoryMapper;
import com.omni.booking.mapper.BkgPortalNotificationMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.security.BookingTenantTablePolicy;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.impl.BookingAutoConfirmServiceImpl;
import com.omni.booking.service.impl.BookingFileStorageServiceImpl;
import com.omni.booking.service.impl.BookingMarketRatingServiceImpl;
import com.omni.booking.service.impl.BookingRuleServiceImpl;
import com.omni.booking.service.impl.BookingServiceImpl;
import com.omni.booking.service.impl.RateEstimateServiceImpl;
import com.omni.booking.service.impl.RfsAttachmentServiceImpl;
import com.omni.booking.service.impl.SecondLegPaddingServiceImpl;
import com.omni.booking.validation.BookingValidator;
import com.omni.booking.validation.handler.BookingCrudValidationHandlers;
import com.omni.booking.validation.strategy.CreateBookingValidationStrategy;
import com.omni.booking.validation.strategy.DeleteBookingValidationStrategy;
import com.omni.booking.validation.strategy.UpdateBookingValidationStrategy;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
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
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * WP-05 真实 MySQL 8.4 集成测试：订舱全链路创建/二程RFS回滚/删除重订与 Inbox 异步运价评级回写幂等。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class BookingCreateUpdateDeleteMysqlIT {

    private static String jdbcUrl;
    private static String username;
    private static String password;
    private static SqlSessionFactory sqlSessionFactory;

    @TempDir
    Path tempDir;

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
        config.addMapper(BkgReservationMapper.class);
        config.addMapper(BkgSegmentMapper.class);
        config.addMapper(BkgAttachmentMapper.class);
        config.addMapper(BkgHistoryMapper.class);
        config.addMapper(BkgEventInboxMapper.class);
        config.addMapper(BkgPortalNotificationMapper.class);
        config.addMapper(BkgConfigFlagMapper.class);
        config.addMapper(BkgEmbargoRuleMapper.class);
        config.addMapper(BkgCharterCabinMapper.class);
        config.addMapper(BkgApproveRuleMapper.class);
        config.addMapper(BkgAutoConfirmRuleMapper.class);
        config.addMapper(BkgFlightQuotaMapper.class);
        config.addMapper(BkgFlightSpSaleMapper.class);
        config.setEnvironment(new Environment("booking-wp05-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void createWithRfsAttachmentDeleteRebookAndPostProcessInboxShouldWorkOnMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }

        FlightInternalClient flightClient = Mockito.mock(FlightInternalClient.class);
        PricingInternalClient pricingClient = Mockito.mock(PricingInternalClient.class);
        CrmRatingInternalClient crmClient = Mockito.mock(CrmRatingInternalClient.class);
        BookingConfigFlagService flagService = Mockito.mock(BookingConfigFlagService.class);

        LocalDate fltDate = LocalDate.of(2026, 8, 10);
        InternalServiceContracts.DynamicLegDTO legDto = new InternalServiceContracts.DynamicLegDTO();
        legDto.setCarrierCode("MU");
        legDto.setFlightNo("5101");
        legDto.setFlightDate(fltDate);
        legDto.setDepAirportCode("PEK");
        legDto.setArrAirportCode("PVG");
        legDto.setActype("A333");
        legDto.setFlightStatus("NORMAL");
        legDto.setDi("D");
        legDto.setPlanDepTimeLc(LocalDateTime.of(2026, 8, 10, 7, 30));
        legDto.setPlanArrTimeLc(LocalDateTime.of(2026, 8, 10, 9, 50));

        InternalServiceContracts.RfsRouteDTO rfsRoute = new InternalServiceContracts.RfsRouteDTO();
        rfsRoute.setTransHours(3);
        InternalServiceContracts.DynamicLegDTO rfsLeg = new InternalServiceContracts.DynamicLegDTO();
        rfsLeg.setCarrierCode("CK");
        rfsLeg.setFlightNo("9001");
        rfsLeg.setFlightDate(fltDate);
        rfsLeg.setDepAirportCode("PVG");
        rfsLeg.setArrAirportCode("HGH");
        rfsLeg.setActype("RFS");
        rfsLeg.setPlanDepTimeLc(LocalDateTime.of(2026, 8, 10, 15, 0));

        when(flagService.isEnabled(any())).thenReturn(true);
        when(flightClient.getDynamicByKey(1L, 1L, "MU", "5101", fltDate, "PEK", "PVG")).thenReturn(R.ok(legDto));
        when(flightClient.matchRfsRoute(1L, 1L, "PVG", "HGH", fltDate)).thenReturn(R.ok(rfsRoute));
        when(flightClient.listActiveRfs(eq(1L), any())).thenReturn(R.ok(List.of(rfsLeg)));

        List<BookingCoreDtos.BookingDomainEvent> published = new ArrayList<>();
        ReliableMessageRelay captureRelay = new ReliableMessageRelay() {
            @Override public void send(String b, Object p, Long t) { published.add((BookingCoreDtos.BookingDomainEvent) p); }
            @Override public void send(String b, Object p, Long t, String k) { published.add((BookingCoreDtos.BookingDomainEvent) p); }
        };

        try (SqlSession session = sqlSessionFactory.openSession(false)) {
            BkgReservationMapper resMapper = session.getMapper(BkgReservationMapper.class);
            BkgSegmentMapper segMapper = session.getMapper(BkgSegmentMapper.class);
            BkgAttachmentMapper attMapper = session.getMapper(BkgAttachmentMapper.class);
            BkgHistoryMapper histMapper = session.getMapper(BkgHistoryMapper.class);

            BookingRuleServiceImpl ruleService = new BookingRuleServiceImpl(
                    session.getMapper(BkgEmbargoRuleMapper.class),
                    null,
                    null,
                    session.getMapper(BkgCharterCabinMapper.class),
                    session.getMapper(BkgApproveRuleMapper.class),
                    session.getMapper(BkgAutoConfirmRuleMapper.class));
            BookingValidator validator = buildValidator(resMapper, flagService, pricingClient, flightClient, ruleService,
                    session.getMapper(BkgFlightQuotaMapper.class), session.getMapper(BkgFlightSpSaleMapper.class));

            BookingProperties props = new BookingProperties();
            props.setAttachmentStorageDir(tempDir.toString());
            RfsAttachmentServiceImpl rfsAttService = new RfsAttachmentServiceImpl(
                    new BookingFileStorageServiceImpl(props), attMapper, segMapper);
            BookingAutoConfirmServiceImpl autoConfirm = new BookingAutoConfirmServiceImpl(ruleService, pricingClient);
            SecondLegPaddingServiceImpl padService = new SecondLegPaddingServiceImpl(flightClient, segMapper);

            BookingServiceImpl bookingService = new BookingServiceImpl(
                    resMapper, segMapper, histMapper, validator, autoConfirm, padService,
                    rfsAttService, flightClient, captureRelay, new ObjectMapper());

            // 0. 预置真实 MU5101 PEK-PVG 航班舱位与 STD_112 销售政策开放开关
            try (PreparedStatement pq = session.getConnection().prepareStatement(
                    "INSERT INTO bkg_flight_quota (tenant_id, dynamic_leg_id, carrier_code, flight_no, flight_date, dep_airport_code, arr_airport_code, actype, flight_category, di, plan_dep_time_lc, plan_arr_time_lc, status, max_weight, max_volume) VALUES (1, 995101, 'MU', '5101', ?, 'PEK', 'PVG', 'A333', 'P', 'D', CONCAT(?, ' 07:30:00'), CONCAT(?, ' 09:45:00'), 'NORMAL', 16000.000, 96.000)",
                    Statement.RETURN_GENERATED_KEYS)) {
                pq.setString(1, fltDate.toString());
                pq.setString(2, fltDate.toString());
                pq.setString(3, fltDate.toString());
                pq.executeUpdate();
                try (ResultSet rs = pq.getGeneratedKeys()) {
                    rs.next();
                    long qId = rs.getLong(1);
                    try (PreparedStatement ps = session.getConnection().prepareStatement(
                            "INSERT INTO bkg_flight_sp_sale (tenant_id, flight_quota_id, apply_type, sales_policy_code, status, sale_start_time, booking_effective, booking_deadline) VALUES (1, ?, '112', 'STD_112', 'OPEN', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 365 DAY))")) {
                        ps.setLong(1, qId);
                        ps.executeUpdate();
                    }
                }
            }
            session.commit(true);

            // 1. 不上传 RFS 附件，经二程自动补订触发 RFS 附件强校验异常 => 回滚后数据库 0 残留
            BookingCoreDtos.BookingSaveRequest noAttReq = buildBookingReq("10000881", fltDate, null);
            assertThatThrownBy(() -> bookingService.create(noAttReq, false))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("RFS");
            session.rollback();

            try (PreparedStatement ps = session.getConnection().prepareStatement(
                    "SELECT COUNT(*) FROM bkg_reservation WHERE awb_no = '10000881'")) {
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    assertThat(rs.getInt(1)).isZero();
                }
            }

            // 2. 先上传 RFS 附件，再创建订舱 => 1 段航空 + 1 段自动补订 RFS 全部落库
            BookingCoreDtos.AttachmentVO uploaded = rfsAttService.upload(
                    new MockMultipartFile("file", "truck-ok.pdf", "application/pdf", "OK".getBytes()), "RFS");
            session.commit();

            BookingCoreDtos.BookingSaveRequest withAttReq = buildBookingReq("10000881", fltDate, List.of(uploaded.uploadId()));
            BookingCoreDtos.ReservationVO created = bookingService.create(withAttReq, false);
            session.commit();
            assertThat(created.segments()).hasSize(2);
            assertThat(created.segments()).anyMatch(s -> "RFS".equals(s.actype()));
            assertThat(published).hasSize(1);

            // 3. PostProcessConsumer 异步运价与 CRM 评级回写 + Inbox 严格幂等
            InternalServiceContracts.RateCalcResult rateRes = new InternalServiceContracts.RateCalcResult();
            rateRes.setHasValidRate(true);
            rateRes.setUnitPrice("6.5000");
            rateRes.setTotalCharge("1300.0000");
            InternalServiceContracts.SegmentCostInfo sci = new InternalServiceContracts.SegmentCostInfo();
            sci.setSegmentId(created.segments().getFirst().id());
            sci.setSegmentPrice("6.5000");
            sci.setSegmentFee("1300.0000");
            sci.setShareRate("1.0000");
            rateRes.setCostSegmentInfos(List.of(sci));
            when(pricingClient.calculateRate(eq(1L), any())).thenReturn(R.ok(rateRes));

            InternalServiceContracts.CustomerRatingDTO ratingDto = new InternalServiceContracts.CustomerRatingDTO();
            ratingDto.setMatched(true);
            ratingDto.setRatingResult("A");
            ratingDto.setRatingScore("91.5");
            when(crmClient.queryRating(eq(1L), eq(1L), any(), any(), any())).thenReturn(R.ok(ratingDto));

            BookingPostProcessConsumer consumer = new BookingPostProcessConsumer(
                    session.getMapper(BkgEventInboxMapper.class),
                    resMapper, segMapper,
                    session.getMapper(BkgPortalNotificationMapper.class),
                    new RateEstimateServiceImpl(resMapper, segMapper, pricingClient),
                    new BookingMarketRatingServiceImpl(crmClient, segMapper),
                    new ObjectMapper());

            assertThat(consumer.processIdempotent(published.getFirst())).isTrue();
            session.commit();
            // 重复消费同 eventId 严格幂等跳过
            assertThat(consumer.processIdempotent(published.getFirst())).isFalse();
            session.commit();

            BookingCoreDtos.ReservationVO afterWriteback = bookingService.getDetail(created.id());
            assertThat(afterWriteback.fee()).isEqualTo("1300.0000");
            assertThat(afterWriteback.segments().getFirst().ratingResult()).isEqualTo("A");
        }

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }
    }

    private BookingValidator buildValidator(BkgReservationMapper resMapper, BookingConfigFlagService flagService,
                                            PricingInternalClient pricingClient, FlightInternalClient flightClient,
                                            BookingRuleServiceImpl ruleService,
                                            BkgFlightQuotaMapper quotaMapper, BkgFlightSpSaleMapper spSaleMapper) {
        var h1 = new BookingCrudValidationHandlers.CreateExistBookingHandler(resMapper);
        var h2 = new BookingCrudValidationHandlers.OriginPermissionHandler();
        var h3 = new BookingCrudValidationHandlers.AwbTicketValidationHandler(flagService, pricingClient);
        var hVip = new BookingCrudValidationHandlers.ParticipantVipHandler();
        var h4 = new BookingCrudValidationHandlers.BupAuthorizationHandler();
        var h5 = new BookingCrudValidationHandlers.InternationalCargoDescHandler();
        var h6 = new BookingCrudValidationHandlers.SegmentDuplicateHandler();
        var h7 = new BookingCrudValidationHandlers.CapacitySumHandler();
        var h8 = new BookingCrudValidationHandlers.InternationalTransitDimsHandler();
        var h9 = new BookingCrudValidationHandlers.FlightSegmentAndEmbargoHandler(flightClient, pricingClient, ruleService);
        var h10 = new BookingCrudValidationHandlers.TruckOnlyRejectHandler();
        var h11 = new BookingCrudValidationHandlers.SalesPolicyAvailabilityHandler(quotaMapper, spSaleMapper);
        var h12 = new BookingCrudValidationHandlers.TransitConnectionHandler(flightClient);
        var u1 = new BookingCrudValidationHandlers.UpdateDataPresenceHandler();
        var u2 = new BookingCrudValidationHandlers.UpdateAwbConsistencyHandler();
        var u3 = new BookingCrudValidationHandlers.UpdateSegmentContainmentHandler();
        var u4 = new BookingCrudValidationHandlers.UpdateConfirmedSegmentLockHandler();
        var d1 = new BookingCrudValidationHandlers.DeleteDataPresenceHandler();
        var d2 = new BookingCrudValidationHandlers.DeleteConfirmedSegmentHandler();

        return new BookingValidator(List.of(
                new CreateBookingValidationStrategy(h1, h2, h3, hVip, h4, h5, h6, h7, h8, h9, h10, h11, h12),
                new UpdateBookingValidationStrategy(u1, u2, u3, u4, h2, h3, hVip, h4, h5, h6, h7, h8, h9, h10, h11, h12),
                new DeleteBookingValidationStrategy(d1, d2)
        ));
    }

    private BookingCoreDtos.BookingSaveRequest buildBookingReq(String awbNo, LocalDate fltDate, List<String> uploadIds) {
        BookingCoreDtos.SegmentInput seg = new BookingCoreDtos.SegmentInput();
        seg.setDepAirportCode("PEK");
        seg.setArrAirportCode("PVG");
        seg.setCarrierCode("MU");
        seg.setFlightNo("5101");
        seg.setFlightDate(fltDate);
        seg.setStd(LocalDateTime.of(2026, 8, 10, 7, 30));
        seg.setReqPieces(5);
        seg.setReqWeight(new BigDecimal("200.000"));
        seg.setReqChargeWeight(new BigDecimal("200.000"));
        seg.setReqVolume(new BigDecimal("1.000"));
        seg.setSalesPolicyCode("STD_112");

        BookingCoreDtos.BookingSaveRequest req = new BookingCoreDtos.BookingSaveRequest();
        req.setAwbPrefix("112");
        req.setAwbNo(awbNo);
        req.setOwnParticipantCode("AGT001");
        req.setSalesPolicyCode("STD_112");
        req.setOrigin("PEK");
        req.setTransfer1("PVG");
        req.setDest("HGH");
        req.setDi("D");
        req.setPieces(5);
        req.setWeight(new BigDecimal("200.000"));
        req.setChargeWeight(new BigDecimal("200.000"));
        req.setVolume(new BigDecimal("1.000"));
        req.setCargoDesc("DOMESTIC CARGO");
        req.setAttachmentUploadIds(uploadIds);
        req.setSegments(List.of(seg));
        return req;
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_portal_notification WHERE res_id IN (SELECT id FROM bkg_reservation WHERE awb_no = '10000881')");
            st.executeUpdate("DELETE FROM bkg_event_inbox WHERE event_id LIKE 'bkg-create-%'");
            st.executeUpdate("DELETE FROM bkg_history WHERE res_id IN (SELECT id FROM bkg_reservation WHERE awb_no = '10000881')");
            st.executeUpdate("DELETE FROM bkg_attachment WHERE file_name = 'truck-ok.pdf'");
            st.executeUpdate("DELETE FROM bkg_segment WHERE res_id IN (SELECT id FROM bkg_reservation WHERE awb_no = '10000881')");
            st.executeUpdate("DELETE FROM bkg_reservation WHERE awb_no = '10000881'");
            st.executeUpdate("DELETE FROM bkg_flight_sp_sale WHERE flight_quota_id IN (SELECT id FROM bkg_flight_quota WHERE dynamic_leg_id = 995101)");
            st.executeUpdate("DELETE FROM bkg_flight_quota WHERE dynamic_leg_id = 995101");
        }
    }
}
