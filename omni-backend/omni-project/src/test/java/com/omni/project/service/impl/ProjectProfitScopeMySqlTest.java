package com.omni.project.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.config.JacksonConfig;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.ProjectProfitDelegation;
import com.omni.project.controller.ProjectInternalController;
import com.omni.project.mapper.ProjectBudgetBaselineMapper;
import com.omni.project.mapper.ProjectMapper;
import com.omni.project.mapper.ProjectMemberMapper;
import com.omni.project.mapper.ProjectRateSnapshotMapper;
import com.omni.project.mapper.ProjectTaskMapper;
import com.omni.project.mapper.ProjectTimesheetMapper;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 在隔离 MySQL 中验证 C-18 成员边界，供后续 Finance 验证保留原始 C-17 回执。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "project")
class ProjectProfitScopeMySqlTest {

    private static final String SECRET = "erp-fix-r06-test-delegation-secret-only";
    private static final String PERIOD = "2026-11";
    private static final Path PROOF = Path.of("/evidence/v1.0/WP-R06/S02/confirmed-timesheets.json");

    private long tenant;
    private long projectId;
    private long memberId;
    private JdbcTemplate jdbc;
    private ProjectInternalController internal;
    private ObjectMapper json;

    @BeforeEach
    void prepareProject() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_project?"));
        assertTrue(user != null && user.matches("ef_r_project_[0-9a-f]{8}"));
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user, System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        assertEquals("erp_fix_project", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);
        projectId = 1_000_000_000_000_000_000L + tenant * 100;
        memberId = projectId + 1;
        jdbc.update("""
                INSERT INTO prj_project (id, tenant_id, legal_entity_code, project_code, project_name,
                                         owner_user_id, start_date, request_id)
                VALUES (?, ?, 'LE-FIX-R06', 'ERP-FIX-R06-PROJECT', '项目盈利夹具', ?, '2026-11-01', 'ERP-FIX-R06-PRJ')
                """, projectId, tenant, projectId + 2);
        jdbc.update("""
                INSERT INTO prj_project_member (tenant_id, project_id, user_id)
                VALUES (?, ?, ?)
                """, tenant, projectId, memberId);
        jdbc.update("""
                INSERT INTO prj_task (id, tenant_id, project_id, task_code, task_name, planned_hours)
                VALUES (?, ?, ?, 'ERP-FIX-R06-TASK', '工时夹具', 16)
                """, projectId + 10, tenant, projectId);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("project-fixture", new SpringManagedTransactionFactory(), source));
        configuration.addMappers("com.omni.project.mapper");
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        internal = new ProjectInternalController(new ProjectServiceImpl(
                session.getMapper(ProjectMapper.class), session.getMapper(ProjectMemberMapper.class),
                session.getMapper(ProjectTaskMapper.class), session.getMapper(ProjectBudgetBaselineMapper.class),
                session.getMapper(ProjectTimesheetMapper.class), session.getMapper(ProjectRateSnapshotMapper.class)));
        ReflectionTestUtils.setField(internal, "assertionSecret", SECRET);
        var beans = new DefaultListableBeanFactory();
        json = new JacksonConfig(beans.getBeanProvider(com.fasterxml.jackson.databind.Module.class),
                beans.getBeanProvider(tools.jackson.databind.JacksonModule.class)).objectMapper();
    }

    @Test
    void projectScopeUsesTrustedUserAndActualMembership() {
        var member = new ServiceRequestIdentity(memberId, tenant, "erp-r06-member");
        var outsider = new ServiceRequestIdentity(projectId + 8, tenant, "erp-r06-outsider");
        String delegated = issue(ProjectProfitDelegation.Audience.PROJECT, member);
        assertEquals(200, internal.profitAccess(tenant, tenant, projectId, PERIOD, delegated).getCode());
        assertEquals(403, assertThrows(BusinessException.class, () -> internal.profitAccess(
                tenant, tenant, projectId, PERIOD, issue(ProjectProfitDelegation.Audience.PROJECT, outsider))).getCode());
        assertEquals(403, assertThrows(BusinessException.class, () -> internal.profitAccess(
                tenant, tenant, projectId + 1, PERIOD, delegated)).getCode());
        assertEquals(403, assertThrows(BusinessException.class, () -> internal.profitAccess(
                tenant + 1, tenant + 1, projectId, PERIOD, delegated)).getCode());
        assertEquals(403, assertThrows(BusinessException.class, () -> internal.profitAccess(
                tenant, tenant, projectId, PERIOD, issue(ProjectProfitDelegation.Audience.FINANCE, member))).getCode());
        assertThrows(BusinessException.class, ServiceIdentityContext::require);
    }

    @Test
    void confirmedTimesheetsKeepExactLongIdsAndCursor() throws Exception {
        long firstId = projectId + 11;
        long nextId = projectId + 12;
        putTimesheet(firstId, "8", "CONFIRMED");
        putTimesheet(nextId, "4", "CONFIRMED");
        putTimesheet(projectId + 13, "2", "RETURNED");
        var full = json.valueToTree(internal.confirmedTimesheets(tenant, tenant, PERIOD, null));
        var after = json.valueToTree(internal.confirmedTimesheets(tenant, tenant, PERIOD, firstId));
        var items = full.path("data").path("items");
        assertEquals(2, items.size());
        assertTrue(items.get(0).path("id").isTextual());
        assertTrue(items.get(1).path("id").isTextual());
        assertEquals(Long.toString(firstId), items.get(0).path("id").asText());
        assertEquals(Long.toString(nextId), items.get(1).path("id").asText());
        assertEquals("800.00", items.get(0).path("amount").asText());
        assertEquals("400.00", items.get(1).path("amount").asText());
        assertEquals(1, after.path("data").path("items").size());
        assertEquals(Long.toString(nextId), after.path("data").path("items").get(0).path("id").asText());

        Files.createDirectories(PROOF.getParent());
        var proof = json.createObjectNode();
        proof.put("tenantId", Long.toString(tenant));
        proof.put("projectId", Long.toString(projectId));
        proof.put("memberId", Long.toString(memberId));
        proof.put("firstId", Long.toString(firstId));
        proof.put("nextId", Long.toString(nextId));
        proof.set("full", full);
        proof.set("after", after);
        json.writeValue(PROOF.toFile(), proof);
    }

    private String issue(ProjectProfitDelegation.Audience audience, ServiceRequestIdentity actor) {
        return ProjectProfitDelegation.issue(SECRET, audience, actor, projectId, PERIOD);
    }

    private void putTimesheet(long id, String hours, String status) {
        String action = "ERP-FIX-R06-TS-" + id;
        jdbc.update("""
                INSERT INTO prj_rate_snapshot (id, tenant_id, project_id, user_id, rate_per_hour,
                                               effective_from, confirmed_action_id)
                VALUES (?, ?, ?, ?, 100.000000, '2026-11-01', ?)
                """, id, tenant, projectId, memberId, action);
        jdbc.update("""
                INSERT INTO prj_timesheet (id, tenant_id, project_id, task_id, user_id, work_date, hours,
                                           status, submit_action_id, confirm_action_id, rate_snapshot_id)
                VALUES (?, ?, ?, ?, ?, '2026-11-19', ?, ?, ?, ?, ?)
                """, id, tenant, projectId, projectId + 10, memberId, new BigDecimal(hours), status, action, action, id);
    }
}
