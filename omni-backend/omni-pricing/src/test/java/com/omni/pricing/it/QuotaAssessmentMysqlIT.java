package com.omni.pricing.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingQuotaEnhancedDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcPenaltyRecord;
import com.omni.pricing.entity.PrcQuotaPeriodItem;
import com.omni.pricing.entity.PrcQuotaRelief;
import com.omni.pricing.job.QuotaAssessmentJobHandlers;
import com.omni.pricing.mapper.*;
import com.omni.pricing.security.PricingTenantTablePolicy;
import com.omni.pricing.service.impl.QuotaAssessmentServiceImpl;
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
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WP-P06 真实 MySQL 8.4 集成测试：多周期三口径、SS 运单明细、动态调整、三调整池审批、
 * 空舱违约金生成、XXL-JOB 重算与 EQ 合并导出全链路。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class QuotaAssessmentMysqlIT {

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
        config.addMapper(PrcAgreementQuotaMapper.class);
        config.addMapper(PrcQuotaPeriodItemMapper.class);
        config.addMapper(PrcQuotaAwbDetailMapper.class);
        config.addMapper(PrcQuotaAdjustMapper.class);
        config.addMapper(PrcQuotaReliefMapper.class);
        config.addMapper(PrcPenaltyRuleMapper.class);
        config.addMapper(PrcPenaltyRecordMapper.class);
        config.setEnvironment(new Environment("pricing-quota-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void quotaPeriodReliefPenaltyAndEqExportShouldWorkOnRealMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        cleanupTestData();

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            PrcAgreementQuotaMapper qMapper = session.getMapper(PrcAgreementQuotaMapper.class);
            QuotaAssessmentServiceImpl service = new QuotaAssessmentServiceImpl(
                    qMapper,
                    session.getMapper(PrcQuotaPeriodItemMapper.class),
                    session.getMapper(PrcQuotaAwbDetailMapper.class),
                    session.getMapper(PrcQuotaAdjustMapper.class),
                    session.getMapper(PrcQuotaReliefMapper.class),
                    session.getMapper(PrcPenaltyRuleMapper.class),
                    session.getMapper(PrcPenaltyRecordMapper.class));

            PrcAgreementQuota q = new PrcAgreementQuota();
            q.setTenantId(1L);
            q.setAgreementNo("IT-P06-QUOTA");
            q.setAgentSixCode("AGT001");
            q.setSalesPolicyCode("CONTRACT");
            q.setOrigin("PVG");
            q.setDest("LAX");
            q.setPeriodType("MONTHLY");
            q.setCheckType("WEIGHT");
            q.setEffectiveDate(LocalDate.of(2027, 1, 1));
            q.setExpireDate(LocalDate.of(2027, 1, 31));
            q.setAgreedWeight(new BigDecimal("10000.000"));
            q.setCompletedWeight(new BigDecimal("4000.000"));
            q.setStatus("ACTIVE");
            qMapper.insert(q);

            // 1. 考核周期 + 2 票同航班运单（BLBK + BLKK，其中 1 票非 IATA，1 票 IATA）
            PricingQuotaEnhancedDtos.PeriodItemSaveRequest pReq = new PricingQuotaEnhancedDtos.PeriodItemSaveRequest();
            pReq.setQuotaId(q.getId());
            pReq.setPeriodCode("IT-202701");
            pReq.setPeriodStart(LocalDate.of(2027, 1, 1));
            pReq.setPeriodEnd(LocalDate.of(2027, 1, 31));
            pReq.setPlannedWeight(new BigDecimal("10000.000"));
            pReq.setPlannedUldCount(4);
            PrcQuotaPeriodItem period = service.savePeriodItem(null, pReq);

            PricingQuotaEnhancedDtos.QuotaAwbUsageInput u1 = new PricingQuotaEnhancedDtos.QuotaAwbUsageInput();
            u1.setQuotaId(q.getId());
            u1.setPeriodItemId(period.getId());
            u1.setFltId("IT-FLT-P06");
            u1.setFlightNo("MU587");
            u1.setFlightDate(LocalDate.of(2027, 1, 15));
            u1.setPolicyType("BLBK");
            u1.setAwbPrefix("112");
            u1.setAwbNo("99000001");
            u1.setBlnUld(2);
            u1.setBlnPivotWeight(new BigDecimal("5600.000"));
            u1.setBlnWeightDiff(new BigDecimal("200.000"));
            u1.setActualWeight(new BigDecimal("5800.000"));
            u1.setIsIata(0);
            u1.setSegmentStatus("SS");
            service.recordAwbUsage(u1);

            PricingQuotaEnhancedDtos.QuotaAwbUsageInput u2 = new PricingQuotaEnhancedDtos.QuotaAwbUsageInput();
            u2.setQuotaId(q.getId());
            u2.setPeriodItemId(period.getId());
            u2.setFltId("IT-FLT-P06");
            u2.setFlightNo("MU587");
            u2.setFlightDate(LocalDate.of(2027, 1, 15));
            u2.setPolicyType("BLKK");
            u2.setAwbPrefix("112");
            u2.setAwbNo("99000012");
            u2.setBlnUld(1);
            u2.setBlnPivotWeight(new BigDecimal("2800.000"));
            u2.setBlnWeightDiff(BigDecimal.ZERO);
            u2.setActualWeight(new BigDecimal("2800.000"));
            u2.setIsIata(1);
            u2.setSegmentStatus("SS");
            service.recordAwbUsage(u2);

            // 2. 减免池审批生效（减免 1000kg -> 协议目标降至 9000kg）
            PricingQuotaEnhancedDtos.QuotaReliefSaveRequest relReq = new PricingQuotaEnhancedDtos.QuotaReliefSaveRequest();
            relReq.setQuotaId(q.getId());
            relReq.setReliefType("REDUCTION");
            relReq.setReliefWeight(new BigDecimal("1000.000"));
            relReq.setReason("IT台风航班取消减免");
            PrcQuotaRelief rel = service.createRelief(relReq);

            PricingQuotaEnhancedDtos.ReliefBatchActionRequest act = new PricingQuotaEnhancedDtos.ReliefBatchActionRequest();
            act.setIds(List.of(rel.getId()));
            act.setAction("APPROVE");
            service.batchActionReliefs(act);
            assertThat(qMapper.selectById(q.getId()).getAgreedWeight()).isEqualByComparingTo("9000.000");

            // 3. XXL-JOB 触发达成率重算与到期空舱违约金生成
            QuotaAssessmentJobHandlers job = new QuotaAssessmentJobHandlers(service);
            assertThat(job.runFlightAdjustForTenant(1L)).isGreaterThanOrEqualTo(1);
            List<PrcPenaltyRecord> bills = job.runCheckCalcForTenant(1L, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31));
            ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
            assertThat(bills.stream().anyMatch(b -> "IT-P06-QUOTA".equals(b.getAgreementNo()))).isTrue();

            // 4. EQ 合并导出验证（按 fltId 合并，BLBK+BLKK 共显，剔除 IATA 参与 Pivot -> 5600.000）
            byte[] csv = service.exportEqCsv(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), "BLBK");
            String csvText = new String(csv, StandardCharsets.UTF_8);
            assertThat(csvText).contains("IT-FLT-P06").contains("BLBK|BLKK").contains("5600.000");
        } finally {
            cleanupTestData();
        }
    }

    private void cleanupTestData() throws Exception {
        String qids = "(SELECT id FROM (SELECT id FROM prc_agreement_quota WHERE agreement_no = 'IT-P06-QUOTA') t)";
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM prc_penalty_record WHERE agreement_no = 'IT-P06-QUOTA'");
            st.executeUpdate("DELETE FROM prc_quota_relief WHERE quota_id IN " + qids);
            st.executeUpdate("DELETE FROM prc_quota_adjust WHERE quota_id IN " + qids);
            st.executeUpdate("DELETE FROM prc_quota_awb_detail WHERE flt_id = 'IT-FLT-P06'");
            st.executeUpdate("DELETE FROM prc_quota_period_item WHERE period_code = 'IT-202701'");
            st.executeUpdate("DELETE FROM prc_agreement_quota WHERE agreement_no = 'IT-P06-QUOTA'");
        }
    }
}
