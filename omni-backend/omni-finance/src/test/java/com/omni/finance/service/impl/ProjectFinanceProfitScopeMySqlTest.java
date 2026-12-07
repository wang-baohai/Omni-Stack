package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.config.JacksonConfig;
import com.omni.common.config.JacksonFeignDecoder;
import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.client.AuthSecuritySettingsClient;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServicePathPolicy;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.InternalApiAuthenticationFilter;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import com.omni.common.service.internal.ProjectProfitDelegation;
import com.omni.finance.client.ProjectInternalClient;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.controller.ProjectFinanceController;
import com.omni.finance.controller.internal.ProjectProfitInternalController;
import com.omni.finance.mapper.FinAdvanceMapper;
import com.omni.finance.mapper.FinAdvanceWriteOffMapper;
import com.omni.finance.mapper.FinExpenseRequestMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinProjectCostMapper;
import com.omni.finance.mapper.FinReimbursementMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.ProjectPaymentService;
import com.omni.finance.service.ProjectProfitAccess;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import feign.Feign;
import feign.Retryer;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** 真实 Finance MySQL 和 Feign 解码验证 C-18 权限、来源与原始 C-17 字符串 ID。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "finance")
class ProjectFinanceProfitScopeMySqlTest {

    private static final String SECRET = "erp-fix-r06-test-delegation-secret-only";
    private static final String TOKEN = "erp-fix-r06-internal-fixture-token-only";
    private static final String PERIOD = "2026-11";
    private static final String DETAIL = "finance:project-profit:detail";
    private static final Path PROOF = Path.of("/evidence/v1.0/WP-R06/S02/confirmed-timesheets.json");

    private long tenant;
    private long projectId;
    private long memberId;
    private long firstId;
    private long nextId;
    private JsonNode proof;
    private ObjectMapper json;
    private MockMvc mvc;
    private ProjectInternalClient projectClient;
    private HttpServer projectPeer;
    private Set<String> grants;
    private final AtomicInteger timesheetCalls = new AtomicInteger();
    private final AtomicBoolean projectUnavailable = new AtomicBoolean();

    @BeforeEach
    void prepareFinanceAndReplayProjectResponses() throws Exception {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_finance?"));
        assertTrue(user != null && user.matches("ef_r_finance_[0-9a-f]{8}"));
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user, System.getenv("OMNI_ERP_TEST_PASSWORD"));
        var jdbc = new JdbcTemplate(source);
        assertEquals("erp_fix_finance", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));

        var beans = new DefaultListableBeanFactory();
        json = new JacksonConfig(beans.getBeanProvider(com.fasterxml.jackson.databind.Module.class),
                beans.getBeanProvider(tools.jackson.databind.JacksonModule.class)).objectMapper();
        proof = json.readTree(PROOF.toFile());
        tenant = proof.path("tenantId").asLong();
        projectId = proof.path("projectId").asLong();
        memberId = proof.path("memberId").asLong();
        firstId = proof.path("firstId").asLong();
        nextId = proof.path("nextId").asLong();

        seedCost(jdbc, "REVENUE", "1000.00", projectId + 31);
        seedCost(jdbc, "EXPENSE", "100.00", projectId + 32);
        seedCost(jdbc, "REIMBURSEMENT", "300.00", projectId + 33);
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("finance-fixture", new SpringManagedTransactionFactory(), source));
        configuration.addMapper(FinProjectCostMapper.class);
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));

        projectPeer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        projectPeer.createContext("/api/internal/project/profit-access", this::projectScope);
        projectPeer.createContext("/api/internal/project/confirmed-timesheets", this::confirmedTimesheets);
        projectPeer.start();
        projectClient = Feign.builder().contract(new SpringMvcContract())
                .decoder(new JacksonFeignDecoder(json)).retryer(Retryer.NEVER_RETRY)
                .requestInterceptor(new InternalFeignHeadersFactory().create(TOKEN))
                .target(ProjectInternalClient.class, "http://127.0.0.1:" + projectPeer.getAddress().getPort());

        var auth = mock(AuthSecuritySettingsClient.class);
        when(auth.resolveDataScope(anyLong(), eq(tenant), anyString())).thenAnswer(invocation -> {
            String permission = invocation.getArgument(2);
            if (!grants.contains(permission)) {
                return R.fail(403, "夹具未授予权限");
            }
            var scope = new InternalDataScopeDTO();
            scope.setUserId(invocation.getArgument(0));
            scope.setTenantId(tenant);
            scope.setPermissionCode(permission);
            return R.ok(scope);
        });
        beans.registerSingleton("authSecurity", auth);
        var access = new ProjectProfitAccess(beans.getBeanProvider(AuthSecuritySettingsClient.class), projectClient);
        ReflectionTestUtils.setField(access, "assertionSecret", SECRET);
        var service = new ProjectFinanceServiceImpl(mock(FinExpenseRequestMapper.class), mock(FinAdvanceMapper.class),
                mock(FinReimbursementMapper.class), mock(FinAdvanceWriteOffMapper.class), session.getMapper(FinProjectCostMapper.class),
                mock(FinLedgerMapper.class), mock(LedgerPostingService.class), mock(WorkflowStartClient.class), projectClient, access,
                mock(ProjectPaymentAccess.class), mock(ProjectPaymentService.class), mock(ProjectProfitAccounting.class));
        var properties = new ServiceIdentityProperties();
        properties.getInternalApi().setToken(TOKEN);
        mvc = MockMvcBuilders.standaloneSetup(new ProjectFinanceController(service, mock(ProjectPaymentService.class)),
                        new ProjectProfitInternalController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalApiAuthenticationFilter(properties, new ServicePathPolicy(properties), json))
                .build();
    }

    @AfterEach
    void releasePeerAndContext() {
        if (projectPeer != null) {
            projectPeer.stop(0);
        }
        resetIdentity();
    }

    @Test
    void accessDenialsAndProjectFailureReturnNoFinanceData() throws Exception {
        grants = Set.of(ProjectProfitAccess.READ, DETAIL, "project:read");
        var outsider = new ServiceRequestIdentity(memberId + 20, tenant, "erp-r06-outsider");
        assertNoData(publicProfit(outsider), 403);
        assertNoData(internalProfit(tenant, null, TOKEN), 403);
        assertNoData(internalProfit(tenant, financeDelegation(), "incorrect-test-token"), 401);
        assertNoData(internalProfit(tenant + 1, financeDelegation(), TOKEN), 403);
        projectUnavailable.set(true);
        assertNoData(publicProfit(member()), 503);
        projectUnavailable.set(false);
        grants = Set.of(DETAIL, "project:read");
        assertNoData(publicProfit(member()), 403);
        assertEquals(0, timesheetCalls.get());
    }

    @Test
    void summaryPartialDetailsAndApprovedSourcesHonorOriginalPermissions() throws Exception {
        grants = Set.of(ProjectProfitAccess.READ, "project:read", "finance:read");
        JsonNode summary = publicProfit(member()).path("data");
        assertEquals("1000.00", summary.path("revenue").asText());
        for (String name : List.of("timesheetCost", "expenseCost", "procurementCost", "totalCost", "profit", "lines")) {
            assertFalse(summary.hasNonNull(name), name);
        }
        assertEquals(0, timesheetCalls.get());

        grants = Set.of(ProjectProfitAccess.READ, DETAIL, "project:read");
        JsonNode limited = publicProfit(member()).path("data");
        assertEquals("1200.00", limited.path("timesheetCost").asText());
        assertEquals(2, limited.path("lines").size());
        assertFalse(limited.hasNonNull("expenseCost"));
        assertFalse(limited.hasNonNull("totalCost"));
        assertFalse(limited.hasNonNull("profit"));
        assertEquals("TS:" + firstId, limited.path("lines").get(0).path("sourceActionId").asText());
        assertEquals("TS:" + nextId, limited.path("lines").get(1).path("sourceActionId").asText());

        grants = Set.of(ProjectProfitAccess.READ, DETAIL, "project:read", "finance:read", "finance:voucher:list");
        JsonNode full = internalProfit(tenant, financeDelegation(), TOKEN).path("data");
        assertEquals("1200.00", full.path("timesheetCost").asText());
        assertEquals("400.00", full.path("expenseCost").asText());
        assertEquals("1600.00", full.path("totalCost").asText());
        assertEquals("-600.00", full.path("profit").asText());
        assertEquals(5, full.path("lines").size());
        assertTrue(full.path("lines").toString().contains("TS:" + firstId));
        assertTrue(full.path("lines").toString().contains("TS:" + nextId));
        assertThrows(BusinessException.class, ServiceIdentityContext::require);

        var cursor = projectClient.confirmedTimesheets(tenant, tenant, PERIOD, firstId);
        assertEquals(1, cursor.getData().getItems().size());
        assertEquals(nextId, cursor.getData().getItems().getFirst().getId());
    }

    private JsonNode publicProfit(ServiceRequestIdentity actor) throws Exception {
        ServiceIdentityContext.set(actor);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                actor.username(), null, List.of(new SimpleGrantedAuthority(ProjectProfitAccess.READ))));
        try {
            return json.readTree(mvc.perform(get("/api/finance/project-profit")
                    .param("projectId", Long.toString(projectId)).param("period", PERIOD))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        } finally {
            resetIdentity();
        }
    }

    private JsonNode internalProfit(long headerTenant, String delegation, String token) throws Exception {
        var request = get("/api/internal/finance/project-profit").header("X-Internal-Token", token)
                .header("X-Tenant-Id", Long.toString(headerTenant))
                .param("tenantId", Long.toString(tenant)).param("projectId", Long.toString(projectId)).param("period", PERIOD);
        if (delegation != null) {
            request.header(ProjectProfitDelegation.HEADER, delegation);
        }
        return json.readTree(mvc.perform(request).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void projectScope(HttpExchange exchange) throws IOException {
        if (!trustedPeer(exchange)) {
            return;
        }
        if (projectUnavailable.get()) {
            respond(exchange, 503, R.fail(503, "夹具项目服务暂停"));
            return;
        }
        String assertion = exchange.getRequestHeaders().getFirst(ProjectProfitDelegation.HEADER);
        try {
            var actor = ProjectProfitDelegation.verify(SECRET, ProjectProfitDelegation.Audience.PROJECT,
                    assertion, tenant, projectId, PERIOD);
            respond(exchange, 200, actor.userId().equals(memberId) ? R.ok() : R.fail(403, "夹具项目范围拒绝"));
        } catch (BusinessException exception) {
            respond(exchange, 200, R.fail(exception.getCode(), exception.getMessage()));
        }
    }

    private void confirmedTimesheets(HttpExchange exchange) throws IOException {
        if (!trustedPeer(exchange)) {
            return;
        }
        timesheetCalls.incrementAndGet();
        String query = exchange.getRequestURI().getQuery();
        respond(exchange, 200, proof.path(query.contains("afterId=" + firstId) ? "after" : "full"));
    }

    private boolean trustedPeer(HttpExchange exchange) throws IOException {
        if (!TOKEN.equals(exchange.getRequestHeaders().getFirst("X-Internal-Token"))
                || !Long.toString(tenant).equals(exchange.getRequestHeaders().getFirst("X-Tenant-Id"))) {
            respond(exchange, 401, R.fail(401, "夹具连接缺少内部认证"));
            return false;
        }
        return true;
    }

    private void respond(HttpExchange exchange, int status, Object body) throws IOException {
        try (exchange) {
            byte[] bytes = json.writeValueAsBytes(body);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    private void seedCost(JdbcTemplate jdbc, String type, String value, long voucher) {
        jdbc.update("""
                INSERT INTO fin_project_cost (tenant_id, project_id, source_type, source_action_id, amount, period, voucher_id)
                VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE id = id
                """, tenant, projectId, type, "ERP-FIX-R06-" + type, new BigDecimal(value), PERIOD, voucher);
    }

    private void assertNoData(JsonNode result, int code) {
        assertEquals(code, result.path("code").asInt());
        assertFalse(result.hasNonNull("data"));
    }

    private ServiceRequestIdentity member() {
        return new ServiceRequestIdentity(memberId, tenant, "erp-r06-member");
    }

    private String financeDelegation() {
        return ProjectProfitDelegation.issue(SECRET, ProjectProfitDelegation.Audience.FINANCE, member(), projectId, PERIOD);
    }

    private void resetIdentity() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }
}
