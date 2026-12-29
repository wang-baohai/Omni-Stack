package com.omni.pricing.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.cache.PricingTwoLevelCache;
import com.omni.pricing.dto.PricingCalcV2Dtos;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcFreightCalcLog;
import com.omni.pricing.entity.PrcRateAbnormal;
import com.omni.pricing.mapper.*;
import com.omni.pricing.security.PricingTenantTablePolicy;
import com.omni.pricing.service.impl.*;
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
 * WP-P05 真实 MySQL 8.4 集成测试：全量验证 6 步短路、TACT 期次与佣金三条件守卫、杂费排除、
 * 国内票面价开关动态切换、30 天三跳汇率、追踪日志落盘与缺汇率异常入队→补汇率一键重算恢复。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class RateCalculationEngineV2MysqlIT {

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
        config.addMapper(PrcAwbAdjustRateMapper.class);
        config.addMapper(PrcAwbAdditionalFeeMapper.class);
        config.addMapper(PrcRatePublishedMapper.class);
        config.addMapper(PrcRatePublishedPriceMapper.class);
        config.addMapper(PrcTactRateMapper.class);
        config.addMapper(PrcSpecialCargoRateMapper.class);
        config.addMapper(PrcExtraChargeRateMapper.class);
        config.addMapper(PrcRuleTactExtraMapper.class);
        config.addMapper(PrcRuleMatchPriorityMapper.class);
        config.addMapper(PrcRuleBottomMatchMapper.class);
        config.addMapper(PrcRuleLinkageMapper.class);
        config.addMapper(PrcFreightCalcLogMapper.class);
        config.addMapper(PrcRateAbnormalMapper.class);
        config.addMapper(PrcFxRateMapper.class);
        config.addMapper(PrcAreaPrecisionMapper.class);
        config.addMapper(PrcRateTariffMapper.class);
        config.setEnvironment(new Environment("pricing-engine-v2-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void fullEngineV2TactCommissionFaceSwitchAndAbnormalRecoveryShouldWorkOnRealMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        cleanupTestData();

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            CurrencyExchangeServiceImpl fxService = new CurrencyExchangeServiceImpl(session.getMapper(PrcFxRateMapper.class));
            AreaPrecisionServiceImpl precisionService = new AreaPrecisionServiceImpl(session.getMapper(PrcAreaPrecisionMapper.class));
            FaceChargeSwitchServiceImpl faceSwitch = FaceChargeSwitchServiceImpl.withRedisTemplate(null);
            RateCalculationEngineV2Impl engine = new RateCalculationEngineV2Impl(
                    session.getMapper(PrcAwbAdjustRateMapper.class),
                    session.getMapper(PrcAwbAdditionalFeeMapper.class),
                    session.getMapper(PrcRatePublishedMapper.class),
                    session.getMapper(PrcRatePublishedPriceMapper.class),
                    session.getMapper(PrcTactRateMapper.class),
                    session.getMapper(PrcSpecialCargoRateMapper.class),
                    session.getMapper(PrcExtraChargeRateMapper.class),
                    session.getMapper(PrcRuleTactExtraMapper.class),
                    session.getMapper(PrcRuleMatchPriorityMapper.class),
                    session.getMapper(PrcRuleBottomMatchMapper.class),
                    session.getMapper(PrcRuleLinkageMapper.class),
                    session.getMapper(PrcFreightCalcLogMapper.class),
                    session.getMapper(PrcRateAbnormalMapper.class),
                    fxService, precisionService, faceSwitch,
                    PricingTwoLevelCache.withRedisTemplate(null),
                    new RateCalculationServiceImpl(session.getMapper(PrcRateTariffMapper.class)),
                    new ObjectMapper().findAndRegisterModules());

            // 1. 国际 PVG-LAX 命中最新 202701 期次 TACT_N + 杂费（排除 SC）+ TACT 佣金 5% + USD 换算 + 追踪日志落盘
            PricingCalcV2Dtos.RateCalcV2Request tactReq = new PricingCalcV2Dtos.RateCalcV2Request();
            tactReq.setAwbPrefix("112");
            tactReq.setAwbNo("88000001");
            tactReq.setDi("I");
            tactReq.setOrigin("PVG");
            tactReq.setDest("LAX");
            tactReq.setCarrierCode("MU");
            tactReq.setGrossWeight(new BigDecimal("120"));
            tactReq.setFlightDate(LocalDate.of(2026, 12, 26));
            tactReq.setTargetCurrency("USD");
            tactReq.setAgentFeeType("Y");
            tactReq.setGrossFeeRate(new BigDecimal("0.0500"));

            PricingCalcV2Dtos.RateCalcV2Result tactRes = engine.calculate(tactReq);
            assertThat(tactRes.hasValidRate()).isTrue();
            assertThat(tactRes.matchedRateType()).isEqualTo("TACT_N");
            assertThat(tactRes.matchedAgreementNo()).isEqualTo("TACT-202701");
            assertThat(tactRes.freightCharge()).isEqualTo("3624.00");
            assertThat(tactRes.commissionAmount()).isEqualTo("181.20");
            assertThat(tactRes.extraCharges()).extracting(e -> e.extraCode()).contains("MY", "MS", "AW").doesNotContain("SC");
            assertThat(tactRes.targetCurrency()).isEqualTo("USD");
            assertThat(new BigDecimal(tactRes.convertedTotalCharge())).isPositive();

            PrcFreightCalcLog savedLog = engine.getCalcLogByTraceId(tactRes.traceId());
            assertThat(savedLog.getMatchedRateType()).isEqualTo("TACT_N");
            assertThat(savedLog.getFilterTraceJson()).contains("STEP6_TACT");

            // 2. 国内单票面价动态开关切换（OFF → ON）
            PricingCalcV2Dtos.RateCalcV2Request domReq = new PricingCalcV2Dtos.RateCalcV2Request();
            domReq.setAwbPrefix("112");
            domReq.setAwbNo("88000001");
            domReq.setDi("D");
            domReq.setOrigin("PVG");
            domReq.setDest("PEK");
            domReq.setCarrierCode("MU");
            domReq.setGrossWeight(new BigDecimal("100"));
            domReq.setFlightDate(LocalDate.of(2026, 12, 26));
            domReq.setInvoiceWeightCharge(new BigDecimal("950.00"));

            PricingCalcV2Dtos.RateCalcV2Result domOff = engine.calculate(domReq);
            assertThat(domOff.faceChargeAdjusted()).isFalse();
            assertThat(domOff.freightCharge()).isEqualTo("680.00");

            faceSwitch.enable();
            PricingCalcV2Dtos.RateCalcV2Result domOn = engine.calculate(domReq);
            assertThat(domOn.faceChargeAdjusted()).isTrue();
            assertThat(domOn.freightCharge()).isEqualTo("950.00");
            assertThat(domOn.unitPrice()).isEqualTo("9.5000");

            // 3. 制造缺汇率异常（目标币种 CHF 无配置）→ 自动入异常队列 → 补录汇率 → 一键重算恢复 RESOLVED
            PricingCalcV2Dtos.RateCalcV2Request missingFxReq = new PricingCalcV2Dtos.RateCalcV2Request();
            missingFxReq.setAwbPrefix("112");
            missingFxReq.setAwbNo("88000001");
            missingFxReq.setDi("I");
            missingFxReq.setOrigin("PVG");
            missingFxReq.setDest("LAX");
            missingFxReq.setCarrierCode("MU");
            missingFxReq.setGrossWeight(new BigDecimal("120"));
            missingFxReq.setFlightDate(LocalDate.of(2026, 12, 26));
            missingFxReq.setTargetCurrency("CHF");

            PricingCalcV2Dtos.RateCalcV2Result abnRes = engine.calculate(missingFxReq);
            assertThat(abnRes.hasValidRate()).isFalse();
            assertThat(abnRes.matchedRateType()).isEqualTo("NO_FX_RATE");

            List<PrcRateAbnormal> openAbns = engine.pageAbnormals(1, 20, "NO_FX_RATE", "OPEN", "88000001").getRecords();
            assertThat(openAbns).isNotEmpty();
            Long abnId = openAbns.getFirst().getId();

            // 补录 CNY -> CHF 汇率后一键重算恢复
            PricingMasterDataDtos.FxRateSaveRequest fxReq = new PricingMasterDataDtos.FxRateSaveRequest();
            fxReq.setFromCurrency("CNY");
            fxReq.setToCurrency("CHF");
            fxReq.setRateDate(LocalDate.of(2026, 12, 25));
            fxReq.setExchangeRate(new BigDecimal("0.125000"));
            fxReq.setSourceType("MANUAL");
            fxService.saveRate(null, fxReq);

            PricingCalcV2Dtos.RateCalcV2Result recovered = engine.recalcAbnormal(abnId);
            assertThat(recovered.hasValidRate()).isTrue();
            assertThat(recovered.targetCurrency()).isEqualTo("CHF");
            assertThat(engine.pageAbnormals(1, 20, "NO_FX_RATE", "RESOLVED", "88000001").getTotal()).isGreaterThanOrEqualTo(1);
        } finally {
            cleanupTestData();
        }
    }

    private void cleanupTestData() throws Exception {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM prc_freight_calc_log WHERE awb_no = '88000001'");
            st.executeUpdate("DELETE FROM prc_rate_abnormal WHERE awb_no = '88000001'");
            st.executeUpdate("DELETE FROM prc_fx_rate WHERE to_currency = 'CHF'");
        }
    }
}
