package com.omni.hr.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.R;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.hr.client.AuthInternalClient;
import com.omni.hr.client.FinancePayrollClient;
import com.omni.hr.client.HrWorkflowClient;
import com.omni.hr.controller.HrController;
import com.omni.hr.mapper.HrAccountMappingMapper;
import com.omni.hr.mapper.HrAttendanceMapper;
import com.omni.hr.mapper.HrEmployeeMapper;
import com.omni.hr.mapper.HrEmploymentMapper;
import com.omni.hr.mapper.HrLeaveBalanceMapper;
import com.omni.hr.mapper.HrLeaveRequestMapper;
import com.omni.hr.mapper.HrPayrollBatchMapper;
import com.omni.hr.mapper.HrPayrollHandoffMapper;
import com.omni.hr.service.PayrollInputService;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 通过 HR 工资交接入口验证隔离 MySQL 上的失败留痕和原动作恢复。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "hr")
class PayrollRecoveryMySqlTest {

    private static final String BATCH = "ERP-FIX-R07-HR-BATCH";
    private static final String ACTION = "ERP-FIX-R07-HR-ACTION";
    private static final long VOUCHER_ID = 2_122_910_779_684_995_073L;
    private static final BigDecimal PAY = new BigDecimal("3000.00");

    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private FinancePayrollClient finance;
    private MockMvc mvc;
    private long tenant;
    private long batchId;

    @BeforeEach
    void setUpIsolatedHr() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_hr?"));
        assertTrue(user != null && user.matches("ef_r_hr_[0-9a-f]{8}"));
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        assertEquals("erp_fix_hr", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);
        batchId = tenant + 1;
        seedBatch(batchId, BATCH);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("payroll-hr", new SpringManagedTransactionFactory(), source));
        var interceptors = new MybatisPlusInterceptor();
        interceptors.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptors);
        configuration.addMappers("com.omni.hr.mapper");
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        finance = mock(FinancePayrollClient.class);
        var handoffs = new HrPayrollHandoffServiceImpl(session.getMapper(HrPayrollBatchMapper.class),
                session.getMapper(HrPayrollHandoffMapper.class), finance, new DataSourceTransactionManager(source), json);
        var hr = new HrServiceImpl(session.getMapper(HrEmployeeMapper.class), session.getMapper(HrEmploymentMapper.class),
                session.getMapper(HrAccountMappingMapper.class), session.getMapper(HrAttendanceMapper.class),
                session.getMapper(HrLeaveRequestMapper.class), session.getMapper(HrLeaveBalanceMapper.class),
                session.getMapper(HrPayrollBatchMapper.class), mock(AuthInternalClient.class), mock(HrWorkflowClient.class),
                handoffs, mock(PayrollInputService.class), json, new DataSourceTransactionManager(source));
        mvc = MockMvcBuilders.standaloneSetup(new HrController(hr)).setControllerAdvice(new GlobalExceptionHandler()).build();
        asManager(tenant);
    }

    @AfterEach
    void clearRequestContext() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void retainsPendingAfterFailureAndRecoversWithSameAction() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        when(finance.handoff(eq(tenant), eq(tenant), any())).thenAnswer(invocation -> {
            FinancePayrollClient.PayrollHandoffBody body = invocation.getArgument(2);
            assertEquals(tenant, body.getTenantId());
            assertEquals(BATCH, body.getBatchKey());
            assertEquals(ACTION, body.getHandoffActionId());
            assertEquals("ERP-FIX-R07-LE", body.getLegalEntityCode());
            assertEquals("2026-11", body.getPeriod());
            assertEquals("CNY", body.getCurrencyCode());
            assertEquals(PAY, body.getTotalAmount());
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            assertEquals("PENDING", jdbc.queryForObject("""
                    SELECT status FROM hr_payroll_handoff WHERE tenant_id=? AND batch_id=?
                      AND handoff_action_id=? AND CHAR_LENGTH(request_sha256)=64 AND voucher_id IS NULL
                    """, String.class, tenant, batchId, ACTION));
            if (calls.incrementAndGet() == 1) {
                return R.fail(503, "夹具模拟财务不可用");
            }
            var voucher = new FinancePayrollClient.VoucherResult();
            voucher.setId(VOUCHER_ID);
            voucher.setStatus("POSTED");
            return R.ok(voucher);
        });

        JsonNode failed = request(batchId, ACTION);
        assertEquals(503, failed.path("code").asInt());
        assertFalse(failed.toString().contains("夹具模拟财务不可用"));
        assertEquals("财务结果待确认，可使用原动作安全重试", jdbc.queryForObject("""
                SELECT h.failure_message FROM hr_payroll_handoff h
                  JOIN hr_payroll_batch b ON b.tenant_id=h.tenant_id AND b.id=h.batch_id
                 WHERE h.tenant_id=? AND h.batch_id=? AND h.handoff_action_id=? AND h.status='PENDING'
                   AND b.handoff_action_id=h.handoff_action_id AND b.status='APPROVED'
                   AND b.failure_message=h.failure_message AND h.update_time IS NOT NULL
                """, String.class, tenant, batchId, ACTION));
        assertEquals(409, request(batchId, ACTION + "-OTHER").path("code").asInt());
        seedBatch(batchId + 1, BATCH + "-OTHER");
        assertEquals(409, request(batchId + 1, ACTION).path("code").asInt());
        asManager(tenant + 1);
        assertEquals(404, request(batchId, ACTION).path("code").asInt());
        asManager(tenant);
        assertEquals(1, calls.get());

        JsonNode recovered = request(batchId, ACTION);
        assertEquals(200, recovered.path("code").asInt());
        assertEquals(VOUCHER_ID, recovered.path("data").path("voucherId").asLong());
        assertEquals(VOUCHER_ID, request(batchId, ACTION).path("data").path("voucherId").asLong());
        assertEquals(2, calls.get());
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM hr_payroll_handoff h JOIN hr_payroll_batch b
                   ON h.tenant_id=b.tenant_id AND h.batch_id=b.id
                 WHERE h.tenant_id=? AND h.handoff_action_id=? AND b.handoff_action_id=h.handoff_action_id
                   AND h.status='POSTED' AND b.status='HANDED_OFF' AND h.voucher_id=? AND b.voucher_id=h.voucher_id
                   AND h.failure_message IS NULL AND b.failure_message IS NULL
                """, Integer.class, tenant, ACTION, VOUCHER_ID));
    }

    @Test
    void preservesLegacyPostedHandoffAndRejectsActionChanges() throws Exception {
        jdbc.update("""
                UPDATE hr_payroll_batch SET status='HANDED_OFF', handoff_action_id=?, voucher_id=?
                WHERE tenant_id=? AND id=?
                """, ACTION, VOUCHER_ID, tenant, batchId);
        jdbc.update("""
                INSERT INTO hr_payroll_handoff (tenant_id,batch_id,handoff_action_id,total_amount,status,voucher_id)
                VALUES (?, ?, ?, ?, 'POSTED', ?)
                """, tenant, batchId, ACTION, PAY, VOUCHER_ID);
        JsonNode original = request(batchId, ACTION);
        assertEquals(200, original.path("code").asInt());
        assertEquals(VOUCHER_ID, original.path("data").path("voucherId").asLong());
        assertEquals(409, request(batchId, ACTION + "-OTHER").path("code").asInt());
        verifyNoInteractions(finance);
    }

    private void asManager(long tenantId) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, tenantId, "erp-r07-hr"));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "erp-r07-hr", null, List.of(new SimpleGrantedAuthority("hr:payroll:manage"))));
    }

    private void seedBatch(long id, String batch) {
        jdbc.update("""
                INSERT INTO hr_payroll_batch
                    (id,tenant_id,legal_entity_code,batch_key,period,currency_code,total_amount,line_count,
                     content_sha256,lines_json,status,approval_ref)
                 VALUES (?, ?, 'ERP-FIX-R07-LE', ?, '2026-11', 'CNY', ?, 2,
                     SHA2('ERP-FIX-R07-SYNTHETIC',256), '[]', 'APPROVED', 'ERP-FIX-R07-APPROVED')
                """, id, tenant, batch, PAY);
    }

    private JsonNode request(long id, String actionId) throws Exception {
        String body = json.writeValueAsString(Map.of("actionId", actionId));
        return json.readTree(mvc.perform(post("/api/hr/payroll-batches/{id}/handoff", id)
                .contentType("application/json").content(body)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
    }
}
