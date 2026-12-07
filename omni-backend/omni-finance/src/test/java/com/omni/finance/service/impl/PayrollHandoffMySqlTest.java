package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.ServicePathPolicy;
import com.omni.common.service.internal.InternalApiAuthenticationFilter;
import com.omni.finance.controller.internal.PayrollInternalController;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinClosingBatchMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPayrollHandoffMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinPostingExceptionMapper;
import com.omni.finance.mapper.FinRuleVersionMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.FinancePostingResultPublisher;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 在隔离 MySQL 上核对 C-19 的批次约束、锁期及原动作恢复。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "finance")
class PayrollHandoffMySqlTest {

    private static final YearMonth MONTH = YearMonth.of(2026, 11);
    private static final String PERIOD = MONTH.toString();
    private static final String ENTITY = "ERP-FIX-R07-LE";
    private static final String LEDGER = "ERP-FIX-R07-BOOK";
    private static final String BATCH = "ERP-FIX-R07-PB";
    private static final String ACTION = "ERP-FIX-R07-HANDOFF";
    private static final String TOKEN = "erp-r07-fixture-token";
    private static final BigDecimal PAY = new BigDecimal("3000.00");

    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private TransactionTemplate transaction;
    private PayrollHandoffServiceImpl handoffs;
    private LedgerPostingServiceImpl posting;
    private FinancePostingResultPublisher outbox;
    private MockMvc mvc;
    private long tenant;

    @BeforeEach
    void initializeIsolatedLedger() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_finance?"));
        assertTrue(user != null && user.matches("ef_r_finance_[0-9a-f]{8}"));
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        assertEquals("erp_fix_finance", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);
        seedLedger(tenant + 1);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("payroll-finance", new SpringManagedTransactionFactory(), source));
        var interceptors = new MybatisPlusInterceptor();
        interceptors.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptors);
        configuration.addMappers("com.omni.finance.mapper");
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        var manager = new DataSourceTransactionManager(source);
        transaction = new TransactionTemplate(manager);
        outbox = mock(FinancePostingResultPublisher.class);
        posting = new LedgerPostingServiceImpl(session.getMapper(FinLedgerMapper.class),
                session.getMapper(FinAccountMapper.class), session.getMapper(FinPeriodMapper.class),
                session.getMapper(FinClosingBatchMapper.class), session.getMapper(FinRuleVersionMapper.class),
                session.getMapper(FinVoucherMapper.class), session.getMapper(FinVoucherLineMapper.class),
                session.getMapper(FinPostingExceptionMapper.class), json, outbox,
                mock(com.omni.finance.client.InventoryInternalClient.class));
        handoffs = new PayrollHandoffServiceImpl(session.getMapper(FinLedgerMapper.class),
                session.getMapper(FinPayrollHandoffMapper.class), session.getMapper(FinVoucherMapper.class),
                session.getMapper(FinPostingExceptionMapper.class), posting, manager, json);
        var properties = new ServiceIdentityProperties();
        properties.getInternalApi().setToken(TOKEN);
        mvc = MockMvcBuilders.standaloneSetup(new PayrollInternalController(handoffs))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalApiAuthenticationFilter(properties, new ServicePathPolicy(properties), json))
                .build();
    }

    @Test
    void concurrentFirstPostsAndClosedReplayShareOneVoucher() throws Exception {
        mvc.perform(post("/api/internal/finance/payroll-batches")).andExpect(status().isUnauthorized());
        assertEquals(403, request(BATCH, ACTION, PAY, tenant + 1).path("code").asInt());
        assertEquals(0, countVouchers());
        long voucherId;
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return handoffs.post(tenant, ENTITY, BATCH, ACTION, PERIOD, "CNY", PAY);
            });
            var second = workers.submit(() -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return handoffs.post(tenant, ENTITY, BATCH, ACTION, PERIOD, "CNY", PAY);
            });
            start.countDown();
            voucherId = first.get(25, TimeUnit.SECONDS);
            assertEquals(voucherId, second.get(25, TimeUnit.SECONDS));
        }
        verify(outbox).posted(tenant, "PAYROLL", "PAYROLL:" + BATCH, "PAYROLL", voucherId, PERIOD);
        var voucher = posting.get(tenant, voucherId);
        assertEquals("3000.00", voucher.getTotalDebit());
        assertEquals("3000.00", voucher.getTotalCredit());
        assertEquals(List.of("6601", "2211"), voucher.getLines().stream()
                .map(LedgerDtos.VoucherLineView::getAccountCode).toList());
        assertTrue(voucher.getLines().stream().allMatch(line -> BATCH.equals(line.getSourceDocumentId())));

        closeFixturePeriod();
        JsonNode replay = request(BATCH, ACTION, new BigDecimal("3000"), tenant);
        assertEquals(200, replay.path("code").asInt());
        assertEquals(voucherId, replay.path("data").path("id").asLong());
        assertEquals(409, request(BATCH, ACTION, new BigDecimal("3000.01"), tenant).path("code").asInt());
        assertEquals(409, request(BATCH, ACTION + "-OTHER", PAY, tenant).path("code").asInt());
        assertEquals(409, request(BATCH + "-OTHER", ACTION, PAY, tenant).path("code").asInt());

        JsonNode locked = request(BATCH + "-LOCKED", ACTION + "-LOCKED", PAY, tenant);
        assertEquals(423, locked.path("code").asInt());
        assertFalse(locked.hasNonNull("data"));
        assertEquals(1, countVouchers());
        assertEquals("CLOSED", jdbc.queryForObject("SELECT status FROM fin_period WHERE tenant_id=?", String.class, tenant));
        assertEquals("PERIOD_LOCKED", jdbc.queryForObject("""
                SELECT e.failure_code FROM fin_posting_exception e
                  JOIN fin_payroll_handoff h ON h.tenant_id=e.tenant_id AND h.handoff_action_id=e.source_action_id
                  WHERE e.tenant_id=? AND e.status='FAILED' AND h.batch_key=? AND h.period_code=?
                    AND h.payload_sha256=e.payload_sha256 AND h.voucher_id IS NULL
                """, String.class, tenant, BATCH + "-LOCKED", PERIOD));
    }

    @Test
    void recoversOriginalOpenPeriodSnapshotThroughExistingExceptionRoute() throws Exception {
        jdbc.update("UPDATE fin_account SET status=0 WHERE tenant_id=? AND account_code='2211'", tenant);
        assertEquals(400, request(BATCH, ACTION, PAY, tenant).path("code").asInt());
        assertEquals(0, countVouchers());
        Long exceptionId = jdbc.queryForObject("""
                SELECT id FROM fin_posting_exception WHERE tenant_id=? AND source_action_id=?
                    AND failure_code='ACCOUNT_UNAVAILABLE' AND status='FAILED'
                """, Long.class, tenant, ACTION);
        assertNotNull(exceptionId);
        assertTrue(handoffs.retryIfPayroll(tenant + 1, exceptionId).isEmpty());
        assertEquals(409, request(BATCH, ACTION, new BigDecimal("2999"), tenant).path("code").asInt());
        jdbc.update("UPDATE fin_account SET status=1 WHERE tenant_id=? AND account_code='2211'", tenant);
        var recovered = handoffs.retryIfPayroll(tenant, exceptionId).orElseThrow();
        assertEquals("3000.00", recovered.getTotalDebit());
        assertEquals("3000.00", recovered.getTotalCredit());
        assertEquals(recovered.getId(), handoffs.retryIfPayroll(tenant, exceptionId).orElseThrow().getId());
        assertEquals(1, countVouchers());
        assertEquals(recovered.getId(), jdbc.queryForObject("""
                SELECT resolved_voucher_id FROM fin_posting_exception WHERE tenant_id=? AND id=?
                  AND status='RESOLVED' AND retry_count=1
                """, Long.class, tenant, exceptionId));
    }

    @Test
    void legacyVoucherIsPreservedWithoutAssigningAnUnprovedAction() {
        var command = new LedgerDtos.PostingRequest();
        command.setLedgerCode(LEDGER);
        command.setLegalEntityCode(ENTITY);
        command.setBusinessDate(MONTH.atDay(1));
        command.setCurrencyCode("CNY");
        command.setSourceDomain("PAYROLL");
        command.setSourceActionId("PAYROLL:" + BATCH);
        command.setPostingType("PAYROLL");
        var debit = new LedgerDtos.PostingLine();
        debit.setAccountCode("6601");
        debit.setDebit(PAY);
        debit.setSourceDocumentId(BATCH);
        var credit = new LedgerDtos.PostingLine();
        credit.setAccountCode("2211");
        credit.setCredit(PAY);
        credit.setSourceDocumentId(BATCH);
        command.setLines(List.of(debit, credit));
        var original = transaction.execute(status -> posting.post(tenant, command));
        assertNotNull(original);

        closeFixturePeriod();
        BusinessException rejected = assertThrows(BusinessException.class,
                () -> handoffs.post(tenant, ENTITY, BATCH, ACTION, PERIOD, "CNY", PAY));
        assertEquals(409, rejected.getCode());
        assertEquals(original.getId(), jdbc.queryForObject(
                "SELECT id FROM fin_voucher WHERE tenant_id=? AND posting_type='PAYROLL'", Long.class, tenant));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM fin_payroll_handoff WHERE tenant_id=?", Integer.class, tenant));
    }

    private JsonNode request(String batch, String action, BigDecimal amount, long bodyTenant) throws Exception {
        String body = json.writeValueAsString(Map.of("tenantId", bodyTenant, "legalEntityCode", ENTITY,
                "batchKey", batch, "handoffActionId", action, "period", PERIOD, "currencyCode", "CNY",
                "totalAmount", amount.toPlainString()));
        return json.readTree(mvc.perform(post("/api/internal/finance/payroll-batches")
                .param("tenantId", Long.toString(tenant)).header("X-Tenant-Id", tenant)
                .header("X-Internal-Token", TOKEN).contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
    }

    private void seedLedger(long ledgerId) {
        jdbc.update("""
                INSERT INTO fin_ledger (id,tenant_id,ledger_code,ledger_name,legal_entity_code,base_currency)
                VALUES (?, ?, ?, 'ERP 修复夹具', ?, 'CNY')
                """, ledgerId, tenant, LEDGER, ENTITY);
        jdbc.update("""
                INSERT INTO fin_period (tenant_id,ledger_id,period_code,start_date,end_date) VALUES (?, ?, ?, ?, ?)
                """, tenant, ledgerId, PERIOD, MONTH.atDay(1), MONTH.atEndOfMonth());
        jdbc.update("""
                INSERT INTO fin_account (tenant_id,ledger_id,account_code,account_name,account_type)
                VALUES (?, ?, '6601', '管理费用', 'EXPENSE'), (?, ?, '2211', '职工薪酬', 'LIABILITY')
                """, tenant, ledgerId, tenant, ledgerId);
        jdbc.update("""
                INSERT INTO fin_rule_version (tenant_id,ledger_id,rule_code,version_no,effective_from)
                VALUES (?, ?, 'POSTING-RULES-v1', 1, ?)
                """, tenant, ledgerId, MONTH.atDay(1));
    }

    private int countVouchers() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM fin_voucher WHERE tenant_id=? AND posting_type='PAYROLL'",
                Integer.class, tenant);
    }

    private void closeFixturePeriod() {
        assertEquals(1, jdbc.update("UPDATE fin_period SET status='CLOSED' WHERE tenant_id=? AND period_code=?", tenant, PERIOD));
    }
}
