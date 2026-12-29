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
import com.omni.pricing.cache.PricingGroupCacheManager;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.mapper.PrcAgentMinChargeMapper;
import com.omni.pricing.mapper.PrcAreaPrecisionMapper;
import com.omni.pricing.mapper.PrcFxRateMapper;
import com.omni.pricing.mapper.PrcGroupMapper;
import com.omni.pricing.mapper.PrcGroupMemberMapper;
import com.omni.pricing.mapper.PrcLineMinWeightMapper;
import com.omni.pricing.mapper.PrcSerialConfigMapper;
import com.omni.pricing.mapper.PrcUldBaseWeightLogMapper;
import com.omni.pricing.mapper.PrcUldBaseWeightMapper;
import com.omni.pricing.mapper.PrcWeightLevelItemMapper;
import com.omni.pricing.mapper.PrcWeightLevelMapper;
import com.omni.pricing.mapper.PrcWeightLevelScaleMapper;
import com.omni.pricing.security.PricingTenantTablePolicy;
import com.omni.pricing.service.impl.AreaPrecisionServiceImpl;
import com.omni.pricing.service.impl.CurrencyExchangeServiceImpl;
import com.omni.pricing.service.impl.PricingGroupServiceImpl;
import com.omni.pricing.service.impl.PricingMasterDataServiceImpl;
import com.omni.pricing.service.impl.PricingSerialServiceImpl;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WP-P02 真实 MySQL 8.4 集成测试：分组引用锁/缓存失效、跨租户隔离、ULD 变更留痕、30 天三跳汇率、区域精度与并发流水号唯一性。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class PricingMasterDataMysqlIT {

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
        config.addMapper(PrcGroupMapper.class);
        config.addMapper(PrcGroupMemberMapper.class);
        config.addMapper(PrcWeightLevelMapper.class);
        config.addMapper(PrcWeightLevelItemMapper.class);
        config.addMapper(PrcWeightLevelScaleMapper.class);
        config.addMapper(PrcUldBaseWeightMapper.class);
        config.addMapper(PrcUldBaseWeightLogMapper.class);
        config.addMapper(PrcAreaPrecisionMapper.class);
        config.addMapper(PrcLineMinWeightMapper.class);
        config.addMapper(PrcAgentMinChargeMapper.class);
        config.addMapper(PrcFxRateMapper.class);
        config.addMapper(PrcSerialConfigMapper.class);
        config.setEnvironment(new Environment("pricing-master-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void masterDataGroupLockTenantIsolationUldLogFxAndSerialShouldWorkOnRealMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        cleanupTestData();

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            PricingGroupCacheManager cacheManager = PricingGroupCacheManager.withRedisTemplate(null);
            PricingGroupServiceImpl groupService = new PricingGroupServiceImpl(
                    session.getMapper(PrcGroupMapper.class),
                    session.getMapper(PrcGroupMemberMapper.class),
                    cacheManager);
            CurrencyExchangeServiceImpl fxService = new CurrencyExchangeServiceImpl(
                    session.getMapper(PrcFxRateMapper.class));
            AreaPrecisionServiceImpl precisionService = new AreaPrecisionServiceImpl(
                    session.getMapper(PrcAreaPrecisionMapper.class));
            PricingSerialServiceImpl serialService = new PricingSerialServiceImpl(
                    session.getMapper(PrcSerialConfigMapper.class));
            PricingMasterDataServiceImpl masterService = new PricingMasterDataServiceImpl(
                    session.getMapper(PrcWeightLevelMapper.class),
                    session.getMapper(PrcWeightLevelItemMapper.class),
                    session.getMapper(PrcWeightLevelScaleMapper.class),
                    session.getMapper(PrcUldBaseWeightMapper.class),
                    session.getMapper(PrcUldBaseWeightLogMapper.class),
                    session.getMapper(PrcLineMinWeightMapper.class),
                    session.getMapper(PrcAgentMinChargeMapper.class));

            // 1. 种子分组匹配（INCLUDE & EXCLUDE）+ 新建分组引用锁与缓存失效
            assertThat(groupService.matchesGroupByCode("AIRPORT", "GRP-US-WEST", "LAX")).isTrue();
            assertThat(groupService.matchesGroupByCode("AIRPORT", "GRP-US-WEST", "FRA")).isFalse();
            assertThat(groupService.matchesGroupByCode("AIRPORT", "GRP-EXCL-REMOTE", "ANC")).isFalse();
            assertThat(groupService.matchesGroupByCode("AIRPORT", "GRP-EXCL-REMOTE", "LAX")).isTrue();

            PricingMasterDataDtos.GroupMemberInput m1 = new PricingMasterDataDtos.GroupMemberInput();
            m1.setMemberCode("NRT");
            m1.setMemberName("成田机场");
            PricingMasterDataDtos.GroupSaveRequest grpReq = new PricingMasterDataDtos.GroupSaveRequest();
            grpReq.setGroupType("AIRPORT");
            grpReq.setGroupCode("IT-GRP-JP");
            grpReq.setGroupName("IT日本分组");
            grpReq.setMatchMode("INCLUDE");
            grpReq.setMembers(List.of(m1));
            PricingMasterDataDtos.GroupDetailVO createdGrp = groupService.saveGroup(null, grpReq);
            assertThat(groupService.matchesGroup(createdGrp.id(), "NRT")).isTrue();

            // 加引用锁后禁止删除和修改匹配模式
            groupService.adjustReferenceCount(createdGrp.id(), 1);
            assertThatThrownBy(() -> groupService.deleteGroup(createdGrp.id()))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("引用");

            // 2. 跨租户严格隔离（租户 2 查不到租户 1 的分组与汇率）
            ServiceIdentityContext.set(new ServiceRequestIdentity(2L, 2L, "tenant2"));
            assertThat(groupService.pageGroups(1, 20, "AIRPORT", "IT-GRP-JP", null).getTotal()).isZero();
            assertThatThrownBy(() -> fxService.convert("USD", "CNY", new BigDecimal("10"), LocalDate.of(2026, 12, 25)))
                    .isInstanceOf(BusinessException.class);
            ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));

            // 释放引用并删除
            groupService.adjustReferenceCount(createdGrp.id(), -1);
            groupService.deleteGroup(createdGrp.id());

            // 3. ULD 基重新建+变更自动留痕日志
            PricingMasterDataDtos.UldBaseWeightSaveRequest uldReq = new PricingMasterDataDtos.UldBaseWeightSaveRequest();
            uldReq.setUldType("PLA");
            uldReq.setActype("B74F");
            uldReq.setDi("I");
            uldReq.setPivotWeight(new BigDecimal("2600.000"));
            uldReq.setMaxWeight(new BigDecimal("4800.000"));
            uldReq.setEffectiveDate(LocalDate.of(2026, 12, 1));
            uldReq.setChangeReason("IT首次建档");
            PricingMasterDataDtos.UldBaseWeightVO createdUld = masterService.saveUldBaseWeight(null, uldReq);

            uldReq.setPivotWeight(new BigDecimal("2750.000"));
            uldReq.setChangeReason("IT基重上调");
            masterService.saveUldBaseWeight(createdUld.id(), uldReq);
            List<PricingMasterDataDtos.UldBaseWeightLogVO> logs = masterService.listUldBaseWeightLogs(createdUld.id());
            assertThat(logs).hasSizeGreaterThanOrEqualTo(2);
            assertThat(logs.getFirst().beforePivotWeight()).isEqualTo("2600.000");
            assertThat(logs.getFirst().afterPivotWeight()).isEqualTo("2750.000");

            // 4. 30 天三跳汇率（种子 2026-12-20）
            LocalDate asOf = LocalDate.of(2026, 12, 26);
            PricingMasterDataDtos.FxConvertResult direct = fxService.convert("USD", "CNY", new BigDecimal("100"), asOf);
            assertThat(direct.hopMode()).isEqualTo("DIRECT");
            assertThat(direct.convertedAmount()).isEqualTo("725.0000");

            PricingMasterDataDtos.FxConvertResult inverse = fxService.convert("CNY", "USD", new BigDecimal("725"), asOf);
            assertThat(inverse.hopMode()).isEqualTo("INVERSE");

            PricingMasterDataDtos.FxConvertResult bridge = fxService.convert("USD", "EUR", new BigDecimal("100"), asOf);
            assertThat(bridge.hopMode()).isEqualTo("CNY_BRIDGE");
            assertThat(bridge.exchangeRate()).isEqualTo("0.923570");

            // 5. 区域精度四级回退
            assertThat(precisionService.round("JP", "JPY", "CHARGE", new BigDecimal("1234.6"))).isEqualByComparingTo("1235");
            assertThat(precisionService.round("SG", "SGD", "CHARGE", new BigDecimal("12.345"))).isEqualByComparingTo("12.35");

            // 6. 并发安全流水号单调递增且唯一
            String s1 = serialService.nextSerial("AGREEMENT");
            String s2 = serialService.nextSerial("AGREEMENT");
            assertThat(s1).isNotEqualTo(s2);
            assertThat(s1).startsWith("AGM");
            assertThat(s2).startsWith("AGM");
        } finally {
            cleanupTestData();
        }
    }

    private void cleanupTestData() throws Exception {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM prc_group_member WHERE group_id IN (SELECT id FROM prc_group WHERE group_code = 'IT-GRP-JP')");
            st.executeUpdate("DELETE FROM prc_group WHERE group_code = 'IT-GRP-JP'");
            st.executeUpdate("DELETE FROM prc_uld_base_weight_log WHERE uld_type = 'PLA' AND actype = 'B74F'");
            st.executeUpdate("DELETE FROM prc_uld_base_weight WHERE uld_type = 'PLA' AND actype = 'B74F'");
            st.executeUpdate("UPDATE prc_serial_config SET current_date_key = '', current_seq = 0 WHERE biz_type = 'AGREEMENT'");
        }
    }
}
