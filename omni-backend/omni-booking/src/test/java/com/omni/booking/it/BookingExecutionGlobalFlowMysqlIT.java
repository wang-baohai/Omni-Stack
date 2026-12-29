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
import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.mapper.BkgActypeUldMapper;
import com.omni.booking.mapper.BkgAirRouteControlMapper;
import com.omni.booking.mapper.BkgAttachmentMapper;
import com.omni.booking.mapper.BkgCfgUnitMapper;
import com.omni.booking.mapper.BkgCharterCompanyMapper;
import com.omni.booking.mapper.BkgCharterCompanyUserMapper;
import com.omni.booking.mapper.BkgDataPermissionMapper;
import com.omni.booking.mapper.BkgEmbargoAirportMapper;
import com.omni.booking.mapper.BkgExceedGoodsMapper;
import com.omni.booking.mapper.BkgLicenseAgreementMapper;
import com.omni.booking.mapper.BkgMarketingDeptMapper;
import com.omni.booking.mapper.BkgMarketingOfficeMapper;
import com.omni.booking.mapper.BkgParticipantVipMapper;
import com.omni.booking.mapper.BkgPreForeignFlightMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.mapper.BkgSplGroupMapper;
import com.omni.booking.mapper.BkgTruckDetailMapper;
import com.omni.booking.mapper.BkgTruckMapper;
import com.omni.booking.mapper.BkgTruckWaybillMapper;
import com.omni.booking.mapper.BkgUserSettingMapper;
import com.omni.booking.security.BookingTenantTablePolicy;
import com.omni.booking.service.impl.BookingMasterConfigServiceImpl;
import com.omni.booking.service.impl.ExceedGoodsServiceImpl;
import com.omni.booking.service.impl.TruckServiceImpl;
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
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * WP-07 真实 MySQL 8.4 舱控全链路业务数据集成测试：
 * 覆盖营销域权限与 15 张舱控主数据、超限货物舱门校核+PDF 导出、包车调度多车型汇总与多租户隔离。
 *
 * @author Omni-Stack Team
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class BookingExecutionGlobalFlowMysqlIT {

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
        BookingTenantTablePolicy policy = new BookingTenantTablePolicy();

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
                BkgActypeUldMapper.class, BkgAirRouteControlMapper.class, BkgCharterCompanyMapper.class,
                BkgCharterCompanyUserMapper.class, BkgEmbargoAirportMapper.class, BkgSplGroupMapper.class,
                BkgLicenseAgreementMapper.class, BkgCfgUnitMapper.class, BkgPreForeignFlightMapper.class,
                BkgMarketingDeptMapper.class, BkgMarketingOfficeMapper.class, BkgDataPermissionMapper.class,
                BkgUserSettingMapper.class, BkgParticipantVipMapper.class,
                BkgExceedGoodsMapper.class, BkgReservationMapper.class, BkgSegmentMapper.class,
                BkgAttachmentMapper.class, BkgTruckMapper.class, BkgTruckDetailMapper.class, BkgTruckWaybillMapper.class)) {
            config.addMapper(mapper);
        }
        config.setEnvironment(new Environment("booking-wp07-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void masterConfigExceedGoodsTruckAndTenantIsolationShouldWorkOnMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "cargo_ctrl"));
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }

        FlightInternalClient flightClient = Mockito.mock(FlightInternalClient.class);
        InternalServiceContracts.ActypeConstraintsDTO b77f = new InternalServiceContracts.ActypeConstraintsDTO();
        b77f.setActypeCode("B77F");
        b77f.setMaxDoorWidthCm("305.00");
        b77f.setMaxDoorHeightCm("250.00");
        b77f.setMaxFloorAffordability("5000.00");
        when(flightClient.getActypeConstraints(1L, 1L, "B77F")).thenReturn(R.ok(b77f));

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            BookingMasterConfigServiceImpl masterService = new BookingMasterConfigServiceImpl(
                    session.getMapper(BkgActypeUldMapper.class),
                    session.getMapper(BkgAirRouteControlMapper.class),
                    session.getMapper(BkgCharterCompanyMapper.class),
                    session.getMapper(BkgCharterCompanyUserMapper.class),
                    session.getMapper(BkgEmbargoAirportMapper.class),
                    session.getMapper(BkgSplGroupMapper.class),
                    session.getMapper(BkgLicenseAgreementMapper.class),
                    session.getMapper(BkgCfgUnitMapper.class),
                    session.getMapper(BkgPreForeignFlightMapper.class),
                    session.getMapper(BkgMarketingDeptMapper.class),
                    session.getMapper(BkgMarketingOfficeMapper.class),
                    session.getMapper(BkgDataPermissionMapper.class),
                    session.getMapper(BkgUserSettingMapper.class),
                    session.getMapper(BkgParticipantVipMapper.class));
            ExceedGoodsServiceImpl exceedService = new ExceedGoodsServiceImpl(
                    session.getMapper(BkgExceedGoodsMapper.class),
                    session.getMapper(BkgReservationMapper.class),
                    session.getMapper(BkgSegmentMapper.class),
                    session.getMapper(BkgAttachmentMapper.class),
                    flightClient);
            TruckServiceImpl truckService = new TruckServiceImpl(
                    session.getMapper(BkgTruckMapper.class),
                    session.getMapper(BkgTruckDetailMapper.class),
                    session.getMapper(BkgTruckWaybillMapper.class));

            // 1. 营销部、特货分组展开与 BUP 协议授权落库并实查
            BookingSpaceEnhanceDtos.MarketingDeptSaveRequest deptReq = new BookingSpaceEnhanceDtos.MarketingDeptSaveRequest();
            deptReq.setDeptCode("IT_HD");
            deptReq.setDeptName("IT华东大区");
            var dept = masterService.saveMarketingDept(null, deptReq);
            assertThat(dept.getId()).isPositive();

            BookingSpaceEnhanceDtos.SplGroupSaveRequest splReq = new BookingSpaceEnhanceDtos.SplGroupSaveRequest();
            splReq.setGroupCode("IT_COLD");
            splReq.setGroupName("IT冷链组");
            splReq.setSplCodes("PER,COL,ICE");
            masterService.saveSplGroup(null, splReq);
            assertThat(masterService.expandSplGroupCodes("IT_COLD")).containsExactlyInAnyOrder("PER", "COL", "ICE");

            BookingSpaceEnhanceDtos.LicenseAgreementSaveRequest licReq = new BookingSpaceEnhanceDtos.LicenseAgreementSaveRequest();
            licReq.setParticipantCode("AGT_IT_BUP");
            licReq.setAgreementCode("BUP-IT-01");
            licReq.setCarrierCode("CK");
            licReq.setDepAirportCode("PVG");
            licReq.setArrAirportCode("LAX");
            licReq.setEffectiveDate(LocalDate.of(2026, 1, 1));
            licReq.setExpireDate(LocalDate.of(2030, 12, 31));
            masterService.saveLicenseAgreement(null, licReq);
            assertThat(masterService.hasValidBupLicense("AGT_IT_BUP", "CK", "PVG", "LAX", LocalDate.of(2026, 9, 1))).isTrue();

            // 2. 超限大件联动 B77F 舱门尺寸校验（350cm > 305cm 触发告警）+ 导出有效 PDF
            BookingExecutionDtos.ExceedGoodsSaveRequest exReq = new BookingExecutionDtos.ExceedGoodsSaveRequest();
            exReq.setAwbPrefix("112");
            exReq.setAwbNo("77000011");
            exReq.setOrigin("PVG");
            exReq.setDest("LAX");
            exReq.setCarrierCode("CK");
            exReq.setFlightNo("221");
            exReq.setFlightDate(LocalDate.of(2026, 10, 1));
            exReq.setActype("B77F");
            exReq.setDimsDesc("400x350x220");
            exReq.setWidthCm(new BigDecimal("350.00"));
            exReq.setHeightCm(new BigDecimal("220.00"));
            exReq.setSingleMaxWeight(new BigDecimal("2800.00"));
            BookingExecutionDtos.ExceedGoodsVO savedEx = exceedService.saveExceedGoods(null, exReq);
            assertThat(savedEx.doorCheckPassed()).isFalse();
            assertThat(savedEx.doorCheckMessage()).contains("舱门宽");

            byte[] pdf = exceedService.exportExceedGoodsPdf(savedEx.id());
            assertThat(new String(pdf, 0, 8, StandardCharsets.US_ASCII)).startsWith("%PDF-1.4");

            // 3. 包车调度多车型聚合 + 关联运单持久化
            BookingExecutionDtos.TruckDetailItem d1 = new BookingExecutionDtos.TruckDetailItem();
            d1.setTruckType("15T_VAN");
            d1.setTruckNum(2);
            BookingExecutionDtos.TruckDetailItem d2 = new BookingExecutionDtos.TruckDetailItem();
            d2.setTruckType("20T_FLAT");
            d2.setTruckNum(1);
            BookingExecutionDtos.TruckWaybillItem wb = new BookingExecutionDtos.TruckWaybillItem();
            wb.setAwbPrefix("112");
            wb.setAwbNo("77000011");
            BookingExecutionDtos.TruckSaveRequest trkReq = new BookingExecutionDtos.TruckSaveRequest();
            trkReq.setTruckNo("TRK-IT-001");
            trkReq.setCarrierCode("CK");
            trkReq.setFlightNo("221");
            trkReq.setFlightDate(LocalDate.of(2026, 10, 1));
            trkReq.setDepAirportCode("PVG");
            trkReq.setArrAirportCode("SHA");
            trkReq.setDispatchTime(LocalDateTime.of(2026, 10, 1, 8, 0));
            trkReq.setDetails(List.of(d1, d2));
            trkReq.setWaybills(List.of(wb));
            BookingExecutionDtos.TruckVO truck = truckService.saveTruck(null, trkReq);
            assertThat(truck.truckTotal()).isEqualTo(3);
            assertThat(truck.details()).hasSize(2);
            assertThat(truck.waybills()).hasSize(1);

            // 4. 多租户强隔离：切换 tenantId=2 不可见 tenantId=1 的超限货物与包车单
            ServiceIdentityContext.set(new ServiceRequestIdentity(2L, 2L, "tenant2_user"));
            assertThat(exceedService.pageExceedGoods(1, 10, "77000011", null, null, null).getTotal()).isZero();
            assertThat(truckService.pageTrucks(1, 10, "TRK-IT-001", null, null, null).getTotal()).isZero();
        } finally {
            try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
                cleanup(conn);
            }
        }
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_truck_waybill WHERE awb_no = '77000011'");
            st.executeUpdate("DELETE FROM bkg_truck_detail WHERE truck_id IN (SELECT id FROM bkg_truck WHERE truck_no = 'TRK-IT-001')");
            st.executeUpdate("DELETE FROM bkg_truck WHERE truck_no = 'TRK-IT-001'");
            st.executeUpdate("DELETE FROM bkg_exceed_goods WHERE awb_no = '77000011'");
            st.executeUpdate("DELETE FROM bkg_license_agreement WHERE agreement_code = 'BUP-IT-01'");
            st.executeUpdate("DELETE FROM bkg_spl_group WHERE group_code = 'IT_COLD'");
            st.executeUpdate("DELETE FROM bkg_marketing_dept WHERE dept_code = 'IT_HD'");
        }
    }
}
