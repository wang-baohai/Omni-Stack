package com.omni.pricing.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.domain.ExtraChargeCalculator;
import com.omni.pricing.domain.TactRateSortUtil;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAwbAdditionalFee;
import com.omni.pricing.entity.PrcAwbAdjustRate;
import com.omni.pricing.entity.PrcExtraChargeRate;
import com.omni.pricing.entity.PrcGuideRate;
import com.omni.pricing.entity.PrcRuleTactExtra;
import com.omni.pricing.entity.PrcSpecialCargoRate;
import com.omni.pricing.entity.PrcTactRate;
import com.omni.pricing.job.GuideGenerateJobHandler;
import com.omni.pricing.mapper.PrcAdjustThresholdMapper;
import com.omni.pricing.mapper.PrcAwbAdditionalFeeMapper;
import com.omni.pricing.mapper.PrcAwbAdjustExtraMapper;
import com.omni.pricing.mapper.PrcAwbAdjustRateMapper;
import com.omni.pricing.mapper.PrcExtraChargeRateMapper;
import com.omni.pricing.mapper.PrcGuideGenConfigMapper;
import com.omni.pricing.mapper.PrcGuideRateMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.mapper.PrcRuleBottomMatchMapper;
import com.omni.pricing.mapper.PrcRuleLinkageMapper;
import com.omni.pricing.mapper.PrcRuleMatchPriorityMapper;
import com.omni.pricing.mapper.PrcRuleTactExtraMapper;
import com.omni.pricing.mapper.PrcSerialConfigMapper;
import com.omni.pricing.mapper.PrcSpecialCargoRateMapper;
import com.omni.pricing.mapper.PrcTactRateMapper;
import com.omni.pricing.security.PricingTenantTablePolicy;
import com.omni.pricing.service.impl.PricingSerialServiceImpl;
import com.omni.pricing.service.impl.PricingSpecialTariffServiceImpl;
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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WP-P04 真实 MySQL 8.4 集成测试：验证预置多期次 PVG-LAX TACT 过滤、特货倍率、TACT 杂费排除、
 * 账前运单调整防重与阈值风控、guideGenerateJobHandler 滚动生成指导价与 4 类算价规则读取。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class TactExtraAdjustGuideMysqlIT {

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
        config.addMapper(PrcTactRateMapper.class);
        config.addMapper(PrcSpecialCargoRateMapper.class);
        config.addMapper(PrcExtraChargeRateMapper.class);
        config.addMapper(PrcRuleTactExtraMapper.class);
        config.addMapper(PrcAwbAdjustRateMapper.class);
        config.addMapper(PrcAwbAdjustExtraMapper.class);
        config.addMapper(PrcAwbAdditionalFeeMapper.class);
        config.addMapper(PrcAdjustThresholdMapper.class);
        config.addMapper(PrcGuideRateMapper.class);
        config.addMapper(PrcGuideGenConfigMapper.class);
        config.addMapper(PrcRuleMatchPriorityMapper.class);
        config.addMapper(PrcRuleBottomMatchMapper.class);
        config.addMapper(PrcRuleLinkageMapper.class);
        config.addMapper(PrcRatePublishedMapper.class);
        config.addMapper(PrcRatePublishedPriceMapper.class);
        config.addMapper(PrcSerialConfigMapper.class);
        config.setEnvironment(new Environment("pricing-special-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void tactPeriodExtraExclusionAwbAdjustAndGuideGenerateShouldWorkOnRealMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        cleanupTestData();

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            PricingSpecialTariffServiceImpl service = new PricingSpecialTariffServiceImpl(
                    session.getMapper(PrcTactRateMapper.class),
                    session.getMapper(PrcSpecialCargoRateMapper.class),
                    session.getMapper(PrcExtraChargeRateMapper.class),
                    session.getMapper(PrcRuleTactExtraMapper.class),
                    session.getMapper(PrcAwbAdjustRateMapper.class),
                    session.getMapper(PrcAwbAdjustExtraMapper.class),
                    session.getMapper(PrcAwbAdditionalFeeMapper.class),
                    session.getMapper(PrcAdjustThresholdMapper.class),
                    session.getMapper(PrcGuideRateMapper.class),
                    session.getMapper(PrcGuideGenConfigMapper.class),
                    session.getMapper(PrcRuleMatchPriorityMapper.class),
                    session.getMapper(PrcRuleBottomMatchMapper.class),
                    session.getMapper(PrcRuleLinkageMapper.class),
                    session.getMapper(PrcRatePublishedMapper.class),
                    session.getMapper(PrcRatePublishedPriceMapper.class),
                    new PricingSerialServiceImpl(session.getMapper(PrcSerialConfigMapper.class)));

            // 1. 种子 PVG-LAX TACT 同时含 202612 和 202701 两期：国际锁定 202701 期次
            List<PrcTactRate> pvgLaxTacts = service.pageTactRates(1, 50, "I", "PVG", "LAX", null).getRecords();
            assertThat(pvgLaxTacts).hasSizeGreaterThanOrEqualTo(10);
            PricingSpecialDtos.TactCalcResult ownCalc = TactRateSortUtil.evaluateTact(
                    pvgLaxTacts, "I", "MU", null, null, new BigDecimal("120"), null);
            assertThat(ownCalc.matched()).isTrue();
            assertThat(ownCalc.period()).isEqualTo("202701");
            assertThat(ownCalc.unitPrice()).isEqualByComparingTo("30.2000");

            // 外航兜底（传不存在本航司代码的 UA，命中 TACT_O，CX 35.40 > SQ 31.80）
            PricingSpecialDtos.TactCalcResult foreignCalc = TactRateSortUtil.evaluateTact(
                    pvgLaxTacts, "I", "UA", null, null, new BigDecimal("120"), null);
            assertThat(foreignCalc.sourceBucket()).isEqualTo("TACT_O");
            assertThat(foreignCalc.carrierCode()).isEqualTo("CX");
            assertThat(foreignCalc.unitPrice()).isEqualByComparingTo("35.4000");

            // 2. 特货 PER 倍率 + 杂费 TACT 排除 SC
            PrcSpecialCargoRate perRate = service.pageSpecialCargoRates(1, 10, "I", "PER").getRecords().getFirst();
            PricingSpecialDtos.TactCalcResult perCalc = TactRateSortUtil.evaluateTact(
                    pvgLaxTacts, "I", "MU", null, null, new BigDecimal("50"), perRate);
            assertThat(perCalc.actualRateClass()).isEqualTo("S");
            assertThat(perCalc.totalCharge()).isEqualByComparingTo("3000.0000");

            List<PrcExtraChargeRate> extras = service.pageExtraChargeRates(1, 50, "I", null, null).getRecords();
            List<PrcRuleTactExtra> tactExcls = service.listTactExtraRules("I");
            List<PricingSpecialDtos.ExtraChargeItemVO> extraItems = ExtraChargeCalculator.calculate(
                    extras, tactExcls, List.of(),
                    new ExtraChargeCalculator.CalcContext("I", "PVG", "LAX", "MU", "PER",
                            new BigDecimal("120"), new BigDecimal("120"), new BigDecimal("100"), 3,
                            false, true, Set.of(), false),
                    null);
            assertThat(extraItems).extracting(PricingSpecialDtos.ExtraChargeItemVO::extraCode)
                    .contains("MY", "MS", "AW", "CG")
                    .doesNotContain("SC");

            // 3. 账前调整 ZQ：阈值拦截 + 正常落盘 + 重号拦截 + 额外费用
            PricingSpecialDtos.AwbAdjustSaveRequest adjReq = new PricingSpecialDtos.AwbAdjustSaveRequest();
            adjReq.setAdjustNo("IT-ADJ-P04-1");
            adjReq.setAdjustType("ZQ");
            adjReq.setAwbPrefix("112");
            adjReq.setAwbNo("77000010"); // 7700001 % 7 = 1? 7700000 % 7 = 0 -> 77000000 valid!
            adjReq.setAwbNo("77000000");
            adjReq.setDi("I");
            adjReq.setOrigin("PVG");
            adjReq.setDest("LAX");
            adjReq.setAdjustedUnitPrice(new BigDecimal("9.00"));
            adjReq.setReason("低于红线单价测试");
            assertThatThrownBy(() -> service.saveAwbAdjust(null, adjReq))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("红线最低单价");

            adjReq.setAdjustedUnitPrice(new BigDecimal("18.50"));
            PrcAwbAdjustRate savedAdj = service.saveAwbAdjust(null, adjReq);
            assertThat(savedAdj.getId()).isNotNull();
            assertThatThrownBy(() -> service.saveAwbAdjust(null, adjReq))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("重复录入");

            PricingSpecialDtos.AwbAdditionalFeeSaveRequest feeReq = new PricingSpecialDtos.AwbAdditionalFeeSaveRequest();
            feeReq.setFeeNo("IT-ADD-P04-1");
            feeReq.setAwbPrefix("112");
            feeReq.setAwbNo("77000000");
            feeReq.setExtraCode("XH");
            feeReq.setAmount(new BigDecimal("120.00"));
            feeReq.setReason("IT额外操作费");
            PrcAwbAdditionalFee savedFee = service.saveAdditionalFee(null, feeReq);
            assertThat(savedFee.getId()).isNotNull();

            // 4. XXL-JOB guideGenerateJobHandler 真实库滚动生成指导价
            GuideGenerateJobHandler jobHandler = new GuideGenerateJobHandler(service);
            PricingSpecialDtos.GuideGenerateSummary genSummary = jobHandler.runForTenant(1L, LocalDate.of(2027, 6, 1));
            ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
            assertThat(genSummary.generatedCount()).isGreaterThanOrEqualTo(3);
            List<PrcGuideRate> generatedGuides = service.pageGuideRates(1, 50, "I", "PVG", "LAX", "ACTIVE").getRecords();
            assertThat(generatedGuides.stream().anyMatch(g -> "202706".equals(g.getPeriodCode()))).isTrue();

            // 5. 4 类算价规则完整可读
            assertThat(service.listMatchPriorities("I")).hasSizeGreaterThanOrEqualTo(6);
            assertThat(service.listBottomMatches("I")).isNotEmpty();
            assertThat(service.listTactExtraRules("I")).isNotEmpty();
            assertThat(service.listLinkageRules("I")).isNotEmpty();
        } finally {
            cleanupTestData();
        }
    }

    private void cleanupTestData() throws Exception {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM prc_awb_adjust_extra WHERE adjust_id IN (SELECT id FROM prc_awb_adjust_rate WHERE adjust_no LIKE 'IT-ADJ-P04%')");
            st.executeUpdate("DELETE FROM prc_awb_adjust_rate WHERE adjust_no LIKE 'IT-ADJ-P04%'");
            st.executeUpdate("DELETE FROM prc_awb_additional_fee WHERE fee_no LIKE 'IT-ADD-P04%'");
            st.executeUpdate("DELETE FROM prc_guide_rate WHERE period_code = '202706'");
        }
    }
}
