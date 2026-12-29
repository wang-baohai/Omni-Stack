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
import com.omni.booking.config.BookingProperties;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgApproveRuleMapper;
import com.omni.booking.mapper.BkgAttachmentMapper;
import com.omni.booking.mapper.BkgAutoConfirmRuleMapper;
import com.omni.booking.mapper.BkgCbaFlightRemarkMapper;
import com.omni.booking.mapper.BkgCharterCabinMapper;
import com.omni.booking.mapper.BkgEmbargoRuleMapper;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.BkgHistoryMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.security.BookingTenantTablePolicy;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.impl.BookingAllocateTxService;
import com.omni.booking.service.impl.BookingApproveServiceImpl;
import com.omni.booking.service.impl.BookingFileStorageServiceImpl;
import com.omni.booking.service.impl.BookingRuleServiceImpl;
import com.omni.booking.service.impl.RfsAttachmentServiceImpl;
import com.omni.booking.service.impl.SecondLegPaddingServiceImpl;
import com.omni.booking.service.impl.SingleApproveTxService;
import com.omni.booking.validation.BookingValidator;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.booking.validation.handler.BookingWorkbenchValidationHandlers;
import com.omni.booking.validation.strategy.AllocateBookingValidationStrategy;
import com.omni.booking.validation.strategy.ApproveBookingValidationStrategy;
import com.omni.booking.validation.strategy.FlightChangeValidationStrategy;
import com.omni.booking.validation.strategy.SaveRemarksValidationStrategy;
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
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * WP-06 真实 MySQL 8.4 集成测试：无运单父票 SS → 批量无转有 2 子票(120% 临界 1 SS / 1 NN)
 * → 父转订级联子票 → 子票单独转订脱离回算父 ARR_* → 父票转 UU 级联子票转 UU，
 * 以及容忍批量批复与原子批量批复回滚对比。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class ParentChildBookingLifecycleMysqlIT {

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
        config.addMapper(BkgAttachmentMapper.class);
        config.addMapper(BkgHistoryMapper.class);
        config.addMapper(BkgFlightQuotaMapper.class);
        config.addMapper(BkgFlightSpSaleMapper.class);
        config.addMapper(BkgCbaFlightRemarkMapper.class);
        config.addMapper(BkgPullGoodsItemMapper.class);
        config.addMapper(BkgEmbargoRuleMapper.class);
        config.addMapper(BkgCharterCabinMapper.class);
        config.addMapper(BkgApproveRuleMapper.class);
        config.addMapper(BkgAutoConfirmRuleMapper.class);
        config.setEnvironment(new Environment("booking-wp06-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void fullParentChildLifecycleAndTolerantVsAtomicBatchApproveShouldWorkOnMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }

        FlightInternalClient flightClient = Mockito.mock(FlightInternalClient.class);
        PricingInternalClient pricingClient = Mockito.mock(PricingInternalClient.class);
        BookingConfigFlagService flagService = Mockito.mock(BookingConfigFlagService.class);
        when(flagService.isEnabled(any())).thenReturn(true);

        LocalDate d1 = LocalDate.of(2026, 9, 1);
        LocalDate d2 = LocalDate.of(2026, 9, 2);
        InternalServiceContracts.DynamicLegDTO targetLeg = new InternalServiceContracts.DynamicLegDTO();
        targetLeg.setCarrierCode("CK");
        targetLeg.setFlightNo("221");
        targetLeg.setFlightDate(d2);
        targetLeg.setDepAirportCode("PVG");
        targetLeg.setArrAirportCode("LAX");
        targetLeg.setActype("B77F");
        targetLeg.setFlightStatus("NORMAL");
        targetLeg.setDi("I");
        targetLeg.setPlanDepTimeLc(LocalDateTime.of(2026, 9, 2, 1, 30));
        targetLeg.setPlanArrTimeLc(LocalDateTime.of(2026, 9, 2, 14, 30));
        when(flightClient.getDynamicByKey(1L, 1L, "CK", "221", d2, "PVG", "LAX")).thenReturn(R.ok(targetLeg));

        ReliableMessageRelay noopRelay = new ReliableMessageRelay() {
            @Override public void send(String b, Object p, Long t) {}
            @Override public void send(String b, Object p, Long t, String k) {}
        };

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            BkgReservationMapper resMapper = session.getMapper(BkgReservationMapper.class);
            BkgSegmentMapper segMapper = session.getMapper(BkgSegmentMapper.class);
            BkgHistoryMapper histMapper = session.getMapper(BkgHistoryMapper.class);
            BkgFlightQuotaMapper quotaMapper = session.getMapper(BkgFlightQuotaMapper.class);
            BkgFlightSpSaleMapper spSaleMapper = session.getMapper(BkgFlightSpSaleMapper.class);
            BkgAttachmentMapper attMapper = session.getMapper(BkgAttachmentMapper.class);

            BookingRuleServiceImpl ruleService = new BookingRuleServiceImpl(
                    session.getMapper(BkgEmbargoRuleMapper.class),
                    null,
                    null,
                    session.getMapper(BkgCharterCabinMapper.class),
                    session.getMapper(BkgApproveRuleMapper.class),
                    session.getMapper(BkgAutoConfirmRuleMapper.class));
            FlightDepartureGuard depGuard = new FlightDepartureGuard(flagService, flightClient);
            RfsAttachmentServiceImpl rfsAttService = new RfsAttachmentServiceImpl(
                    new BookingFileStorageServiceImpl(new BookingProperties()), attMapper, segMapper);

            BookingValidator validator = buildWorkbenchValidator(
                    resMapper, segMapper, quotaMapper, spSaleMapper, ruleService, depGuard, rfsAttService, flagService, pricingClient, flightClient);
            SingleApproveTxService singleTx = new SingleApproveTxService(
                    resMapper, segMapper, histMapper, validator, noopRelay, new ObjectMapper());
            Executor directExec = Runnable::run;
            BookingApproveServiceImpl approveService = new BookingApproveServiceImpl(
                    quotaMapper, resMapper, segMapper,
                    session.getMapper(BkgCbaFlightRemarkMapper.class),
                    session.getMapper(BkgPullGoodsItemMapper.class),
                    flightClient, pricingClient, ruleService, depGuard, validator, singleTx, noopRelay, new ObjectMapper(), directExec);
            BookingAllocateTxService allocateTx = new BookingAllocateTxService(
                    resMapper, segMapper, validator,
                    new SecondLegPaddingServiceImpl(flightClient, segMapper),
                    rfsAttService, singleTx, noopRelay);

            // 1. 创建无运单父票（PVG->LAX 1000kg / 5.0m3）并批复为 SS（携带 blnUld = 0(AKE)）
            BkgReservation parent = new BkgReservation();
            parent.setTenantId(1L);
            parent.setReservationNo("RES-WP06-PARENT");
            parent.setAwbPrefix("112");
            parent.setAwbType("A");
            parent.setOwnParticipantCode("AGT001");
            parent.setOrigin("PVG");
            parent.setDest("LAX");
            parent.setDi("I");
            parent.setPieces(10);
            parent.setWeight(new BigDecimal("1000.000"));
            parent.setChargeWeight(new BigDecimal("1000.000"));
            parent.setVolume(new BigDecimal("5.000"));
            parent.setCargoDesc("PARENT BLOCK");
            parent.setSalesPolicyCode("PM");
            resMapper.insert(parent);

            BkgSegment parentSeg = new BkgSegment();
            parentSeg.setTenantId(1L);
            parentSeg.setResId(parent.getId());
            parentSeg.setDepAirportCode("PVG");
            parentSeg.setArrAirportCode("LAX");
            parentSeg.setCarrierCode("CK");
            parentSeg.setFlightNo("221");
            parentSeg.setFlightDate(d1);
            parentSeg.setActype("B77F");
            parentSeg.setStatus("NN");
            parentSeg.setReqPieces(10);
            parentSeg.setReqWeight(new BigDecimal("1000.000"));
            parentSeg.setReqChargeWeight(new BigDecimal("1000.000"));
            parentSeg.setReqVolume(new BigDecimal("5.000"));
            parentSeg.setSalesPolicyCode("PM");
            parentSeg.setBookedTime(LocalDateTime.now());
            segMapper.insert(parentSeg);

            BookingWorkbenchDtos.ApproveSegmentItem ssParent = new BookingWorkbenchDtos.ApproveSegmentItem();
            ssParent.setSegmentId(parentSeg.getId());
            ssParent.setTargetStatus("SS");
            ssParent.setBlnUld(List.of("0(AKE)"));
            singleTx.approveOneInCurrentTx(ssParent, null);

            // 2. 批量无转有 2 子票：子票1 1200kg (== 120% 临界 => SS)，子票2 100kg (累计 1300 > 1200 => NN)
            BookingWorkbenchDtos.AllocateItemRequest c1 = allocReq("112", "10000770", 6, "1200.000", "6.000");
            BookingWorkbenchDtos.AllocateItemRequest c2 = allocReq("112", "10000781", 2, "100.000", "0.500");
            BookingWorkbenchDtos.AllocateRowResult r1 = allocateTx.allocateOneInCurrentTx(parent.getId(), c1, false);
            BookingWorkbenchDtos.AllocateRowResult r2 = allocateTx.allocateOneInCurrentTx(parent.getId(), c2, false);
            assertThat(r1.status()).isEqualTo("SS");
            assertThat(r2.status()).isEqualTo("NN");

            // 核对父票 ARR_* == 子票1（1200kg）
            BkgSegment parentAfterAlloc = segMapper.selectById(parentSeg.getId());
            assertThat(parentAfterAlloc.getArrWeight()).isEqualByComparingTo("1200.000");

            // 3. 父票转订至次日 d2 => 级联搬移全部 2 个子航段（保留父子关系）
            BookingWorkbenchDtos.FlightTransferRequest xferParent = new BookingWorkbenchDtos.FlightTransferRequest();
            xferParent.setSegmentIds(List.of(parentSeg.getId()));
            xferParent.setTargetCarrierCode("CK");
            xferParent.setTargetFlightNo("221");
            xferParent.setTargetFlightDate(d2);
            xferParent.setTargetDepAirportCode("PVG");
            xferParent.setTargetArrAirportCode("LAX");
            BookingWorkbenchDtos.FlightTransferResult xferRes = approveService.transferFlights(xferParent, null);
            assertThat(xferRes.transferredCount()).isEqualTo(3);

            // 4. 子票1 单独转订回 d1 => 脱离父票且原父票 ARR_* 归零
            InternalServiceContracts.DynamicLegDTO d1Leg = new InternalServiceContracts.DynamicLegDTO();
            d1Leg.setCarrierCode("CK"); d1Leg.setFlightNo("221"); d1Leg.setFlightDate(d1);
            d1Leg.setDepAirportCode("PVG"); d1Leg.setArrAirportCode("LAX"); d1Leg.setActype("B77F"); d1Leg.setFlightStatus("NORMAL");
            when(flightClient.getDynamicByKey(1L, 1L, "CK", "221", d1, "PVG", "LAX")).thenReturn(R.ok(d1Leg));

            BkgSegment child1Seg = segMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<BkgSegment>()
                            .eq(BkgSegment::getResId, r1.childResId())).getFirst();
            BookingWorkbenchDtos.FlightTransferRequest xferChild1 = new BookingWorkbenchDtos.FlightTransferRequest();
            xferChild1.setSegmentIds(List.of(child1Seg.getId()));
            xferChild1.setTargetCarrierCode("CK");
            xferChild1.setTargetFlightNo("221");
            xferChild1.setTargetFlightDate(d1);
            xferChild1.setTargetDepAirportCode("PVG");
            xferChild1.setTargetArrAirportCode("LAX");
            BookingWorkbenchDtos.FlightTransferResult detachRes = approveService.transferFlights(xferChild1, null);
            assertThat(detachRes.detachedChildIds()).containsExactly(child1Seg.getId());
            assertThat(segMapper.selectById(parentSeg.getId()).getArrWeight()).isEqualByComparingTo("0.000");

            // 5. 父票由 SS 转 UU => 级联剩余子票2 转 UU
            BookingWorkbenchDtos.ApproveSegmentItem uuParent = new BookingWorkbenchDtos.ApproveSegmentItem();
            uuParent.setSegmentId(parentSeg.getId());
            uuParent.setTargetStatus("UU");
            singleTx.approveOneInCurrentTx(uuParent, null);

            BkgSegment child2Seg = segMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<BkgSegment>()
                            .eq(BkgSegment::getResId, r2.childResId())).getFirst();
            assertThat(child2Seg.getStatus()).isEqualTo("UU");

            // 6. 容忍批量批复：第 2 条 PVG 国际 STD_112 缺 blnUld，第 1 条成功 + 第 2 条返回 skipReason
            BkgReservation nonExempt = new BkgReservation();
            nonExempt.setTenantId(1L);
            nonExempt.setReservationNo("RES-WP06-NOULD");
            nonExempt.setAwbPrefix("112");
            nonExempt.setAwbNo("10000792");
            nonExempt.setAwbType("B");
            nonExempt.setOwnParticipantCode("AGT001");
            nonExempt.setOrigin("PVG");
            nonExempt.setDest("LAX");
            nonExempt.setDi("I");
            nonExempt.setPieces(5);
            nonExempt.setWeight(new BigDecimal("200.000"));
            nonExempt.setChargeWeight(new BigDecimal("200.000"));
            nonExempt.setVolume(new BigDecimal("1.000"));
            nonExempt.setCargoDesc("TEST");
            nonExempt.setSalesPolicyCode("STD_112");
            resMapper.insert(nonExempt);

            BkgSegment noUldSeg = new BkgSegment();
            noUldSeg.setTenantId(1L);
            noUldSeg.setResId(nonExempt.getId());
            noUldSeg.setDepAirportCode("PVG");
            noUldSeg.setArrAirportCode("LAX");
            noUldSeg.setCarrierCode("CK");
            noUldSeg.setFlightNo("221");
            noUldSeg.setFlightDate(d1);
            noUldSeg.setActype("B77F");
            noUldSeg.setStatus("NN");
            noUldSeg.setReqPieces(5);
            noUldSeg.setReqWeight(new BigDecimal("200.000"));
            noUldSeg.setReqChargeWeight(new BigDecimal("200.000"));
            noUldSeg.setReqVolume(new BigDecimal("1.000"));
            noUldSeg.setSalesPolicyCode("STD_112");
            noUldSeg.setBookedTime(LocalDateTime.now());
            segMapper.insert(noUldSeg);

            BookingWorkbenchDtos.ApproveSegmentItem okItem = new BookingWorkbenchDtos.ApproveSegmentItem();
            okItem.setSegmentId(parentSeg.getId());
            okItem.setTargetStatus("NN");
            BookingWorkbenchDtos.ApproveSegmentItem failItem = new BookingWorkbenchDtos.ApproveSegmentItem();
            failItem.setSegmentId(noUldSeg.getId());
            failItem.setTargetStatus("SS");

            List<BookingWorkbenchDtos.ApproveItemResult> tolerantRes =
                    approveService.approveBatchTolerant(List.of(okItem, failItem));
            assertThat(tolerantRes.get(0).success()).isTrue();
            assertThat(tolerantRes.get(1).success()).isFalse();
            assertThat(tolerantRes.get(1).skipReason()).contains("blnUld");

            // 原子批量入口遇到第 2 条失败直接抛出异常
            assertThatThrownBy(() -> approveService.approveBatchAtomic(List.of(okItem, failItem), null))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("blnUld");
        }

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }
    }

    private BookingWorkbenchDtos.AllocateItemRequest allocReq(String prefix, String awbNo, int pcs, String w, String v) {
        BookingWorkbenchDtos.AllocateItemRequest i = new BookingWorkbenchDtos.AllocateItemRequest();
        i.setAwbPrefix(prefix);
        i.setAwbNo(awbNo);
        i.setPieces(pcs);
        i.setWeight(new BigDecimal(w));
        i.setChargeWeight(new BigDecimal(w));
        i.setVolume(new BigDecimal(v));
        return i;
    }

    private BookingValidator buildWorkbenchValidator(
            BkgReservationMapper resMapper, BkgSegmentMapper segMapper,
            BkgFlightQuotaMapper quotaMapper, BkgFlightSpSaleMapper spSaleMapper,
            BookingRuleServiceImpl ruleService, FlightDepartureGuard depGuard,
            RfsAttachmentServiceImpl rfsAttService, BookingConfigFlagService flagService,
            PricingInternalClient pricingClient, FlightInternalClient flightClient) {
        var a1 = new BookingWorkbenchValidationHandlers.ApproveExistenceHandler();
        var a2 = new BookingWorkbenchValidationHandlers.ApproveFlightNotDepartedHandler(depGuard);
        var a3 = new BookingWorkbenchValidationHandlers.ApproveRoutePermissionHandler(ruleService);
        var a4 = new BookingWorkbenchValidationHandlers.ApproveParentConfirmedHandler(segMapper);
        var a5 = new BookingWorkbenchValidationHandlers.ApproveBupPgaHandler();
        var a6 = new BookingWorkbenchValidationHandlers.ApproveShanghaiBlnUldHandler();
        var a7 = new BookingWorkbenchValidationHandlers.ApproveSalesPolicyOpenHandler(quotaMapper, spSaleMapper);
        var a8 = new BookingWorkbenchValidationHandlers.ApproveRfsAttachmentHandler(rfsAttService);
        var r1 = new BookingWorkbenchValidationHandlers.RemarksPermissionHandler();
        var r2 = new BookingWorkbenchValidationHandlers.RemarksWithinTwoDaysHandler(depGuard);
        var r3 = new BookingWorkbenchValidationHandlers.RemarksPostDepartureDetailHandler(depGuard);
        var rSph = new BookingWorkbenchValidationHandlers.RemarksSphcdHandler(ruleService, null, segMapper);
        var r5 = new BookingWorkbenchValidationHandlers.RemarksLimitFlagHandler();
        var f1 = new BookingWorkbenchValidationHandlers.FlightChangeTargetExistsHandler(flightClient);
        var f2 = new BookingWorkbenchValidationHandlers.FlightChangeNotDepartedHandler(depGuard);
        var f3 = new BookingWorkbenchValidationHandlers.FlightChangeRouteAndDiffHandler();
        var f4 = new BookingWorkbenchValidationHandlers.FlightChangeTransitHandler(flightClient);
        var alloc = new BookingWorkbenchValidationHandlers.AllocateCoreValidationHandler(
                resMapper, depGuard, flagService, pricingClient);

        return new BookingValidator(List.of(
                new ApproveBookingValidationStrategy(a1, a2, a3, a4, a5, a6, a7, a8),
                new SaveRemarksValidationStrategy(r1, r2, r3, rSph, a5, r5, a6),
                new FlightChangeValidationStrategy(a1, f1, f2, a3, f3, f4),
                new AllocateBookingValidationStrategy(alloc)
        ));
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_history WHERE res_id IN (SELECT id FROM bkg_reservation WHERE reservation_no LIKE 'RES-WP06-%' OR awb_no IN ('10000770','10000781','10000792'))");
            st.executeUpdate("DELETE FROM bkg_segment WHERE res_id IN (SELECT id FROM bkg_reservation WHERE reservation_no LIKE 'RES-WP06-%' OR awb_no IN ('10000770','10000781','10000792'))");
            st.executeUpdate("DELETE FROM bkg_reservation WHERE reservation_no LIKE 'RES-WP06-%' OR awb_no IN ('10000770','10000781','10000792')");
        }
    }
}
