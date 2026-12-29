package com.omni.pricing.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcAwbStockRange;
import com.omni.pricing.mapper.PrcAgreementQuotaMapper;
import com.omni.pricing.mapper.PrcAwbStockRangeMapper;
import com.omni.pricing.mapper.PrcEventInboxMapper;
import com.omni.pricing.mapper.PrcFlightCostMapper;
import com.omni.pricing.mapper.PrcProductMapper;
import com.omni.pricing.mapper.PrcRateTariffMapper;
import com.omni.pricing.mapper.PrcSalesPolicyMapper;
import com.omni.pricing.security.PricingTenantTablePolicy;
import com.omni.pricing.service.impl.AgreementQuotaServiceImpl;
import com.omni.pricing.service.impl.AwbStockServiceImpl;
import com.omni.pricing.service.impl.PrcFlightCostServiceImpl;
import com.omni.pricing.service.impl.RateCalculationServiceImpl;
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
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WP-03 真实 MySQL 8.4 集成测试：阶梯运价匹配、112 票证边界与协议考核量 Inbox 幂等核销回退。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class PricingEngineAndQuotaMysqlIT {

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
        PricingTenantTablePolicy tenantPolicy = new PricingTenantTablePolicy();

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
        config.addMapper(PrcProductMapper.class);
        config.addMapper(PrcSalesPolicyMapper.class);
        config.addMapper(PrcRateTariffMapper.class);
        config.addMapper(PrcAgreementQuotaMapper.class);
        config.addMapper(PrcAwbStockRangeMapper.class);
        config.addMapper(PrcFlightCostMapper.class);
        config.addMapper(PrcEventInboxMapper.class);
        config.setEnvironment(new Environment("pricing-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void rateEngineAwbStockAndQuotaInboxShouldWorkOnRealMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanupInboxAndResetQuota(conn);
        }

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            RateCalculationServiceImpl rateService = new RateCalculationServiceImpl(session.getMapper(PrcRateTariffMapper.class));
            AwbStockServiceImpl awbService = new AwbStockServiceImpl(session.getMapper(PrcAwbStockRangeMapper.class));
            AgreementQuotaServiceImpl quotaService = new AgreementQuotaServiceImpl(
                    session.getMapper(PrcAgreementQuotaMapper.class),
                    session.getMapper(PrcEventInboxMapper.class));
            PrcFlightCostServiceImpl flightCostService = new PrcFlightCostServiceImpl(
                    session.getMapper(PrcFlightCostMapper.class),
                    session.getMapper(PrcProductMapper.class),
                    session.getMapper(PrcSalesPolicyMapper.class),
                    session.getMapper(PrcRateTariffMapper.class),
                    session.getMapper(PrcAgreementQuotaMapper.class),
                    session.getMapper(PrcAwbStockRangeMapper.class));

            // 0. WP-P01 分页与概览契约实库验证
            PageResult<PrcAgreementQuota> quotaPage = quotaService.pageQuotas(1, 20, "AGT001", "CONTRACT", "ACTIVE");
            assertThat(quotaPage.getTotal()).isGreaterThanOrEqualTo(1L);
            assertThat(quotaPage.getRecords()).isNotEmpty();

            PageResult<PrcAwbStockRange> awbPage = awbService.pageRanges(1, 20, "AGT001", "I", "ACTIVE");
            assertThat(awbPage.getTotal()).isGreaterThanOrEqualTo(1L);
            assertThat(awbPage.getRecords()).isNotEmpty();

            PageResult<PricingDtos.FlightCostItemVO> costPage = flightCostService.pageCosts(1, 20, null, null, null, null);
            assertThat(costPage.getTotal()).isGreaterThanOrEqualTo(0L);
            if (!costPage.getRecords().isEmpty()) {
                assertThat(costPage.getRecords().getFirst().chargeSubtotalDisplay()).matches("^\\d+\\.\\d$");
            }

            PricingDtos.PricingOverviewVO overview = flightCostService.getOverview();
            assertThat(overview.onlineProductCount()).isGreaterThanOrEqualTo(1L);
            assertThat(overview.activePolicyCount()).isGreaterThanOrEqualTo(1L);
            assertThat(overview.activeTariffCount()).isGreaterThanOrEqualTo(1L);

            // 1. 种子运价匹配与试算（PVG->LAX AGT001 CONTRACT 500kg => 22.5000 * 500 = 11250.0000）
            PricingDtos.RateCalcQuery calcQuery = new PricingDtos.RateCalcQuery();
            calcQuery.setOrigin("PVG");
            calcQuery.setDest("LAX");
            calcQuery.setDi("I");
            calcQuery.setSalesPolicyCode("CONTRACT");
            calcQuery.setAgentSixCode("AGT001");
            calcQuery.setProductCode("GEN");
            calcQuery.setGrossWeight(new BigDecimal("500.000"));
            calcQuery.setFlightDate(LocalDate.of(2026, 6, 1));
            PricingDtos.RateCalcResult calcResult = rateService.calculateRate(calcQuery);
            assertThat(calcResult.hasValidRate()).isTrue();
            assertThat(calcResult.tariffCode()).isEqualTo("TF-PVG-LAX-BSA");
            assertThat(calcResult.totalCharge()).isEqualTo("11250.0000");

            // 2. 种子 112 票证校验（112-10000012 属于 AGT001 国际）
            PricingDtos.AwbValidateRequest awbReq = new PricingDtos.AwbValidateRequest();
            awbReq.setAwbPrefix("112");
            awbReq.setAwbNo("10000012");
            awbReq.setAgentSixCode("AGT001");
            awbReq.setDi("I");
            assertThat(awbService.validateAwb(awbReq).valid()).isTrue();

            // 3. 协议考核量 MQ 事件幂等扣减 + 重复事件跳过 + 回退
            PricingDtos.BookingQuotaEventPayload confirmEvt = new PricingDtos.BookingQuotaEventPayload();
            confirmEvt.setEventId("IT-QUOTA-EVT-1");
            confirmEvt.setTenantId(1L);
            confirmEvt.setAgentSixCode("AGT001");
            confirmEvt.setSalesPolicyCode("CONTRACT");
            confirmEvt.setOrigin("PVG");
            confirmEvt.setDest("LAX");
            confirmEvt.setFlightDate(LocalDate.of(2026, 6, 1));
            confirmEvt.setDeltaWeight(new BigDecimal("800.000"));

            assertThat(quotaService.applyQuotaUsageIdempotent(confirmEvt)).isTrue();
            // 重复消费同 eventId 严格幂等跳过
            assertThat(quotaService.applyQuotaUsageIdempotent(confirmEvt)).isFalse();

            PricingDtos.AgreementQuotaCheckQuery checkQuery = new PricingDtos.AgreementQuotaCheckQuery();
            checkQuery.setAgentSixCode("AGT001");
            checkQuery.setSalesPolicyCode("CONTRACT");
            checkQuery.setOrigin("PVG");
            checkQuery.setDest("LAX");
            checkQuery.setFlightDate(LocalDate.of(2026, 6, 1));
            List<PricingDtos.AgreementQuotaVO> afterConfirm = quotaService.checkAgreementQuotas(checkQuery);
            assertThat(afterConfirm).hasSize(1);
            assertThat(afterConfirm.getFirst().completedWeight()).isEqualTo("800.000");
            assertThat(afterConfirm.getFirst().dailyActualWeight()).isEqualTo("800.000");

            // 取消回退
            PricingDtos.BookingQuotaEventPayload rollbackEvt = new PricingDtos.BookingQuotaEventPayload();
            rollbackEvt.setEventId("IT-QUOTA-EVT-2");
            rollbackEvt.setTenantId(1L);
            rollbackEvt.setAgentSixCode("AGT001");
            rollbackEvt.setSalesPolicyCode("CONTRACT");
            rollbackEvt.setOrigin("PVG");
            rollbackEvt.setDest("LAX");
            rollbackEvt.setFlightDate(LocalDate.of(2026, 6, 1));
            rollbackEvt.setDeltaWeight(new BigDecimal("-800.000"));
            assertThat(quotaService.applyQuotaUsageIdempotent(rollbackEvt)).isTrue();

            List<PricingDtos.AgreementQuotaVO> afterRollback = quotaService.checkAgreementQuotas(checkQuery);
            assertThat(afterRollback.getFirst().completedWeight()).isEqualTo("0.000");
            assertThat(afterRollback.getFirst().dailyActualWeight()).isEqualTo("0.000");
        }

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanupInboxAndResetQuota(conn);
        }
    }

    private void cleanupInboxAndResetQuota(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM prc_event_inbox WHERE event_id LIKE 'IT-QUOTA-EVT-%'");
            st.executeUpdate("UPDATE prc_agreement_quota SET completed_weight = 0.000, daily_actual_weight = 0.000 WHERE agreement_no = 'AGM-PVG-LAX-2026'");
        }
    }
}
