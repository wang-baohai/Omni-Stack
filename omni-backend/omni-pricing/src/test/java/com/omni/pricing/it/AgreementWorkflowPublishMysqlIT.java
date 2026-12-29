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
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.cache.PricingGroupCacheManager;
import com.omni.pricing.client.PricingWorkflowClient;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.mapper.PrcAgreementBasePriceMapper;
import com.omni.pricing.mapper.PrcAgreementDateRangeMapper;
import com.omni.pricing.mapper.PrcAgreementDeleteMapper;
import com.omni.pricing.mapper.PrcAgreementItemMapper;
import com.omni.pricing.mapper.PrcAgreementItemPriceMapper;
import com.omni.pricing.mapper.PrcAgreementMapper;
import com.omni.pricing.mapper.PrcAreaPrecisionMapper;
import com.omni.pricing.mapper.PrcGroupMapper;
import com.omni.pricing.mapper.PrcGroupMemberMapper;
import com.omni.pricing.mapper.PrcRatePublishedGroupMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.mapper.PrcSerialConfigMapper;
import com.omni.pricing.security.PricingTenantTablePolicy;
import com.omni.pricing.service.impl.AreaPrecisionServiceImpl;
import com.omni.pricing.service.impl.PricingAgreementServiceImpl;
import com.omni.pricing.service.impl.PricingGroupServiceImpl;
import com.omni.pricing.service.impl.PricingSerialServiceImpl;
import com.omni.pricing.service.impl.PricingWorkflowCoordinator;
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
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WP-P03 真实 MySQL 8.4 集成测试：WEIGHTLEVEL + MDBL + DBSY 协议草稿 → 提审 → 审批回调发布 3 表读模型
 * （分组展开、价格排序、分组引用锁、重放幂等）→ 复制新版本精确 Diff → 重叠检测与自动截断 →
 * 草稿直删 vs 已发布审批删除 → 跨租户隔离。工作流 Feign 客户端以桩实现替代，其余均落真实库。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class AgreementWorkflowPublishMysqlIT {

    private static final String IT_AGENT = "IT0P03";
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
        config.addMapper(PrcAgreementMapper.class);
        config.addMapper(PrcAgreementItemMapper.class);
        config.addMapper(PrcAgreementItemPriceMapper.class);
        config.addMapper(PrcAgreementDateRangeMapper.class);
        config.addMapper(PrcAgreementBasePriceMapper.class);
        config.addMapper(PrcAgreementDeleteMapper.class);
        config.addMapper(PrcRatePublishedGroupMapper.class);
        config.addMapper(PrcRatePublishedMapper.class);
        config.addMapper(PrcRatePublishedPriceMapper.class);
        config.addMapper(PrcGroupMapper.class);
        config.addMapper(PrcGroupMemberMapper.class);
        config.addMapper(PrcAreaPrecisionMapper.class);
        config.addMapper(PrcSerialConfigMapper.class);
        config.setEnvironment(new Environment("pricing-agreement-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void agreementDraftApprovePublishDiffOverlapAndDeleteGovernanceShouldWorkOnRealMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        cleanupTestData();
        long groupId = queryLong("SELECT id FROM prc_group WHERE tenant_id = 1 AND group_code = 'GRP-US-WEST' AND deleted = 0");
        long memberCount = queryLong("SELECT COUNT(*) FROM prc_group_member WHERE group_id = " + groupId);
        long baselineRef = queryLong("SELECT ref_count FROM prc_group WHERE id = " + groupId);
        assertThat(memberCount).isGreaterThanOrEqualTo(2);

        AtomicInteger startedProcesses = new AtomicInteger();
        PricingWorkflowClient stubClient = new PricingWorkflowClient() {
            @Override
            public R<PricingAgreementDtos.WorkflowModelVersionDTO> getCurrentPublishedModelVersion(Long tenantId, String category) {
                PricingAgreementDtos.WorkflowModelVersionDTO dto = new PricingAgreementDtos.WorkflowModelVersionDTO();
                dto.setId(9001L);
                dto.setModelKey(category);
                dto.setStatus("PUBLISHED");
                return R.ok(dto);
            }

            @Override
            public R<PricingAgreementDtos.WorkflowStartResponse> start(Long tenantId, PricingAgreementDtos.WorkflowStartRequest request) {
                PricingAgreementDtos.WorkflowStartResponse resp = new PricingAgreementDtos.WorkflowStartResponse();
                resp.setProcessInstanceId("it-proc-" + startedProcesses.incrementAndGet());
                resp.setStatus("RUNNING");
                return R.ok(resp);
            }
        };

        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            PricingGroupServiceImpl groupService = new PricingGroupServiceImpl(
                    session.getMapper(PrcGroupMapper.class),
                    session.getMapper(PrcGroupMemberMapper.class),
                    PricingGroupCacheManager.withRedisTemplate(null));
            PricingWorkflowCoordinator coordinator = new PricingWorkflowCoordinator(
                    stubClient, session.getMapper(PrcAgreementMapper.class), session.getMapper(PrcAgreementDeleteMapper.class));
            PricingAgreementServiceImpl service = new PricingAgreementServiceImpl(
                    session.getMapper(PrcAgreementMapper.class),
                    session.getMapper(PrcAgreementItemMapper.class),
                    session.getMapper(PrcAgreementItemPriceMapper.class),
                    session.getMapper(PrcAgreementDateRangeMapper.class),
                    session.getMapper(PrcAgreementBasePriceMapper.class),
                    session.getMapper(PrcAgreementDeleteMapper.class),
                    session.getMapper(PrcRatePublishedGroupMapper.class),
                    session.getMapper(PrcRatePublishedMapper.class),
                    session.getMapper(PrcRatePublishedPriceMapper.class),
                    groupService,
                    new AreaPrecisionServiceImpl(session.getMapper(PrcAreaPrecisionMapper.class)),
                    new PricingSerialServiceImpl(session.getMapper(PrcSerialConfigMapper.class)),
                    coordinator);

            // 1. WEIGHTLEVEL 草稿（目的机场组展开 + 价格乱序录入）→ 提审 → 审批回调发布
            PricingAgreementDtos.AgreementSaveRequest wtReq = baseRequest("IT-P03-WT-V1", "WEIGHTLEVEL",
                    LocalDate.of(2027, 1, 1), LocalDate.of(2027, 6, 30));
            PricingAgreementDtos.AgreementItemInput wtItem = item(null, groupId, null);
            wtItem.setIsAllIn(1);
            wtItem.setAllowedExtraCodes("AW");
            wtItem.setPrices(List.of(
                    price("Q300", "300", null, null, "UNIT", "19.60"),
                    price("M", null, null, null, "FLAT", "320.00"),
                    price("Q45", "45", null, null, "UNIT", "24.80"),
                    price("N", "0", null, null, "UNIT", "28.50")));
            wtReq.setItems(List.of(wtItem));
            PricingAgreementDtos.AgreementDetailVO wtV1 = service.saveDraft(null, wtReq);
            assertThat(wtV1.status()).isEqualTo("DRAFT");

            PricingAgreementDtos.AgreementDetailVO approving = service.submitForApproval(wtV1.id());
            assertThat(approving.status()).isEqualTo("APPROVING");
            assertThat(approving.processInstanceId()).startsWith("it-proc-");
            assertThatThrownBy(() -> service.deleteDraftDirectly(wtV1.id()))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("审批中");

            PricingAgreementDtos.PublishedSummaryVO pub1 = service.handlePublishWorkflowCompleted(wtV1.id(), "APPROVED", true);
            assertThat(pub1.publishedRowCount()).isEqualTo((int) memberCount);
            assertThat(pub1.publishedPriceCount()).isEqualTo((int) memberCount * 4);
            List<PrcRatePublished> rows = service.listPublishedRows(wtV1.id());
            assertThat(rows).hasSize((int) memberCount);
            assertThat(rows).allMatch(r -> r.getIsAllIn() == 1 && "AW".equals(r.getAllowedExtraCodes()));
            assertThat(rows.stream().map(PrcRatePublished::getDest)).contains("LAX");
            List<String> priceOrder = queryStrings("SELECT break_code FROM prc_rate_published_price WHERE published_id = "
                    + rows.getFirst().getId() + " ORDER BY sort_order");
            assertThat(priceOrder).containsExactly("M", "N", "Q45", "Q300");
            assertThat(queryLong("SELECT ref_count FROM prc_group WHERE id = " + groupId)).isEqualTo(baselineRef + 1);

            // 重放回调：publishTime 幂等，不重复发布
            assertThat(service.handlePublishWorkflowCompleted(wtV1.id(), "APPROVED", true).publishedRowCount()).isZero();
            assertThat(queryLong("SELECT COUNT(*) FROM prc_rate_published WHERE agreement_id = " + wtV1.id())).isEqualTo(memberCount);
            // 已发布协议禁止直删
            assertThatThrownBy(() -> service.deleteDraftDirectly(wtV1.id()))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("删除审批");

            // 2. 复制新版本 → 调价 Q45 并后移生效期 → 精确 Diff
            PricingAgreementDtos.AgreementDetailVO wtV2Copy = service.copyAgreement(wtV1.id());
            assertThat(wtV2Copy.parentAgreementId()).isEqualTo(wtV1.id());
            PricingAgreementDtos.AgreementSaveRequest v2Req = baseRequest(wtV2Copy.agreementNo(), "WEIGHTLEVEL",
                    LocalDate.of(2027, 3, 1), LocalDate.of(2027, 8, 31));
            v2Req.setAgreementName("IT-P03-WT-V2");
            v2Req.setParentAgreementId(wtV1.id());
            PricingAgreementDtos.AgreementItemInput v2Item = item(null, groupId, null);
            v2Item.setPrices(List.of(
                    price("M", null, null, null, "FLAT", "320.00"),
                    price("N", "0", null, null, "UNIT", "28.50"),
                    price("Q45", "45", null, null, "UNIT", "25.50"),
                    price("Q300", "300", null, null, "UNIT", "19.60"),
                    price("Q500", "500", null, null, "UNIT", "18.20")));
            v2Req.setItems(List.of(v2Item));
            PricingAgreementDtos.AgreementDetailVO wtV2 = service.saveDraft(wtV2Copy.id(), v2Req);

            PricingAgreementDtos.AgreementDiffResult diff = service.diffAgreements(wtV1.id(), wtV2.id());
            assertThat(diff.changedCount()).isEqualTo(1);
            assertThat(diff.addedCount()).isEqualTo(1);
            assertThat(diff.removedCount()).isZero();
            PricingAgreementDtos.PriceCellDiffVO q45 = diff.diffs().stream()
                    .filter(d -> "Q45".equals(d.breakCode())).findFirst().orElseThrow();
            String expectedDelta = "+" + new BigDecimal("0.70").setScale(diff.decimalScale(), RoundingMode.HALF_UP).toPlainString();
            assertThat(q45.delta()).isEqualTo(expectedDelta);
            assertThat(q45.diffType()).isEqualTo("INCREASED");

            // 3. 重叠检测与自动截断建议 → 发布 V2 并自动截断 V1
            PricingAgreementDtos.OverlapCheckResult overlap = service.checkOverlaps(wtV2.id());
            assertThat(overlap.hasConflict()).isTrue();
            assertThat(overlap.conflicts().getFirst().conflictAgreementId()).isEqualTo(wtV1.id());
            assertThat(overlap.conflicts().getFirst().suggestedTruncatedExpireDate()).isEqualTo(LocalDate.of(2027, 2, 28));
            service.submitForApproval(wtV2.id());
            service.handlePublishWorkflowCompleted(wtV2.id(), "APPROVED", true);
            assertThat(service.getAgreementDetail(wtV1.id()).expireDate()).isEqualTo(LocalDate.of(2027, 2, 28));
            assertThat(queryLong("SELECT COUNT(*) FROM prc_rate_published WHERE agreement_id = " + wtV1.id()
                    + " AND expire_date = '2027-02-28'")).isEqualTo(memberCount);

            // 4. MDBL 密度矩阵与 DBSY 基重超重协议发布
            PricingAgreementDtos.AgreementSaveRequest mdblReq = baseRequest("IT-P03-MDBL", "MDBL",
                    LocalDate.of(2027, 1, 1), LocalDate.of(2027, 6, 30));
            PricingAgreementDtos.AgreementItemInput mdblItem = item("LAX", null, null);
            mdblItem.setPrices(List.of(
                    price("Q100", "100", "1:167", null, "UNIT", "21.50"),
                    price("Q100", "100", "1:300", null, "UNIT", "19.80"),
                    price("Q300", "300", "1:167", null, "UNIT", "19.20")));
            mdblReq.setItems(List.of(mdblItem));
            PricingAgreementDtos.AgreementDetailVO mdbl = service.saveDraft(null, mdblReq);
            service.submitForApproval(mdbl.id());
            PricingAgreementDtos.PublishedSummaryVO mdblPub = service.handlePublishWorkflowCompleted(mdbl.id(), "APPROVED", true);
            assertThat(mdblPub.publishedRowCount()).isEqualTo(1);
            assertThat(mdblPub.publishedPriceCount()).isEqualTo(3);

            PricingAgreementDtos.AgreementSaveRequest dbsyReq = baseRequest("IT-P03-DBSY", "DBSY",
                    LocalDate.of(2027, 1, 1), LocalDate.of(2027, 6, 30));
            PricingAgreementDtos.AgreementItemInput dbsyItem = item("LAX", null, "PMC");
            dbsyItem.setPrices(List.of(
                    price("PIVOT", "2800", null, "PMC", "PIVOT", "48500.00"),
                    price("OVER", "2800", null, "PMC", "OVER_PIVOT", "16.20")));
            dbsyReq.setItems(List.of(dbsyItem));
            PricingAgreementDtos.AgreementDetailVO dbsy = service.saveDraft(null, dbsyReq);
            service.submitForApproval(dbsy.id());
            assertThat(service.handlePublishWorkflowCompleted(dbsy.id(), "APPROVED", true).publishedPriceCount()).isEqualTo(2);
            assertThat(queryLong("SELECT COUNT(*) FROM prc_rate_published_price WHERE agreement_id = " + dbsy.id()
                    + " AND price_type = 'OVER_PIVOT' AND unit_price = 16.20")).isEqualTo(1);

            // 5. 驳回流程：草稿提审被驳回后回到 REJECTED 且不产生读模型
            PricingAgreementDtos.AgreementSaveRequest rejReq = baseRequest("IT-P03-REJ", "WEIGHTLEVEL",
                    LocalDate.of(2027, 7, 1), LocalDate.of(2027, 9, 30));
            PricingAgreementDtos.AgreementItemInput rejItem = item("SFO", null, null);
            rejItem.setPrices(List.of(price("N", "0", null, null, "UNIT", "30.00")));
            rejReq.setItems(List.of(rejItem));
            PricingAgreementDtos.AgreementDetailVO rej = service.saveDraft(null, rejReq);
            service.submitForApproval(rej.id());
            service.handlePublishWorkflowCompleted(rej.id(), "REJECTED", true);
            assertThat(service.getAgreementDetail(rej.id()).status()).isEqualTo("REJECTED");
            assertThat(queryLong("SELECT COUNT(*) FROM prc_rate_published WHERE agreement_id = " + rej.id())).isZero();

            // 6. 草稿直删（不走流程）
            service.deleteDraftDirectly(rej.id());
            assertThat(queryLong("SELECT COUNT(*) FROM prc_agreement WHERE id = " + rej.id() + " AND deleted = 0")).isZero();
            assertThatThrownBy(() -> service.submitDeleteApproval(mdbl.id() + 100000, "x"))
                    .isInstanceOf(BusinessException.class);

            // 7. 已发布协议审批删除：提交 → 防重复 → 审批通过后读模型清空、分组引用释放
            long refBeforeDelete = queryLong("SELECT ref_count FROM prc_group WHERE id = " + groupId);
            PricingAgreementDtos.AgreementDeleteVO delReq = service.submitDeleteApproval(wtV2.id(), "IT 协议到期作废");
            assertThat(delReq.status()).isEqualTo("APPROVING");
            assertThatThrownBy(() -> service.submitDeleteApproval(wtV2.id(), "重复"))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("进行中");
            service.handleDeleteWorkflowCompleted(delReq.id(), "APPROVED");
            service.handleDeleteWorkflowCompleted(delReq.id(), "APPROVED");
            assertThat(service.getAgreementDetail(wtV2.id()).status()).isEqualTo("DELETED");
            assertThat(service.listPublishedRows(wtV2.id())).isEmpty();
            assertThat(queryLong("SELECT COUNT(*) FROM prc_rate_published WHERE agreement_id = " + wtV2.id() + " AND deleted = 0")).isZero();
            assertThat(queryLong("SELECT ref_count FROM prc_group WHERE id = " + groupId)).isEqualTo(refBeforeDelete - 1);
            assertThat(startedProcesses.get()).isEqualTo(6);

            // 8. 跨租户隔离
            ServiceIdentityContext.set(new ServiceRequestIdentity(2L, 2L, "tenant2"));
            assertThat(service.pageAgreements(1, 20, null, null, null, "IT-P03").getTotal()).isZero();
            assertThat(service.listPublishedRows(mdbl.id())).isEmpty();
            ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        } finally {
            cleanupTestData();
            try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
                 Statement st = conn.createStatement()) {
                st.executeUpdate("UPDATE prc_group SET ref_count = " + baselineRef + " WHERE id = " + groupId);
            }
        }
    }

    private PricingAgreementDtos.AgreementSaveRequest baseRequest(String nameOrNo, String meth, LocalDate eff, LocalDate exp) {
        PricingAgreementDtos.AgreementSaveRequest req = new PricingAgreementDtos.AgreementSaveRequest();
        req.setAgreementNo(nameOrNo);
        req.setAgreementName(nameOrNo);
        req.setPricingMeth(meth);
        req.setSalesPolicyCode("CONTRACT");
        req.setDi("I");
        req.setAgentSixCode(IT_AGENT);
        req.setProductCode("GEN");
        req.setCurrencyCode("CNY");
        req.setAreaCode("CN");
        req.setEffectiveDate(eff);
        req.setExpireDate(exp);
        req.setDateRanges(List.of());
        req.setBasePrices(List.of());
        return req;
    }

    private PricingAgreementDtos.AgreementItemInput item(String dest, Long destGroupId, String uldType) {
        PricingAgreementDtos.AgreementItemInput it = new PricingAgreementDtos.AgreementItemInput();
        it.setOrigin("PVG");
        it.setDest(dest);
        it.setDestGroupId(destGroupId);
        it.setUldType(uldType);
        it.setIsAllIn(0);
        it.setExtraFlag(1);
        it.setAllowedExtraCodes("MY,MS,AW");
        it.setMinCharge(new BigDecimal("320.00"));
        return it;
    }

    private PricingAgreementDtos.AgreementPriceInput price(String code, String wb, String density, String uld,
                                                           String type, String unitPrice) {
        PricingAgreementDtos.AgreementPriceInput p = new PricingAgreementDtos.AgreementPriceInput();
        p.setBreakCode(code);
        p.setWeightBreak(wb != null ? new BigDecimal(wb) : null);
        p.setDensityCode(density);
        p.setUldType(uld);
        p.setPriceType(type);
        p.setUnitPrice(new BigDecimal(unitPrice));
        return p;
    }

    private long queryLong(String sql) throws Exception {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    private List<String> queryStrings(String sql) throws Exception {
        List<String> list = new ArrayList<>();
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                list.add(rs.getString(1));
            }
        }
        return list;
    }

    private void cleanupTestData() throws Exception {
        String ids = "(SELECT id FROM (SELECT id FROM prc_agreement WHERE agent_six_code = '" + IT_AGENT + "') t)";
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM prc_rate_published_price WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_rate_published WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_rate_published_group WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_agreement_item_price WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_agreement_item WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_agreement_date_range WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_agreement_base_price WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_agreement_delete WHERE agreement_id IN " + ids);
            st.executeUpdate("DELETE FROM prc_agreement WHERE agent_six_code = '" + IT_AGENT + "'");
        }
    }
}
