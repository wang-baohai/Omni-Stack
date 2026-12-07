package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.omni.common.config.JacksonConfig;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.mqlog.mapper.SysMqMessageMapper;
import com.omni.common.mqlog.metrics.MqLogMetrics;
import com.omni.common.mqlog.template.ReliableMessageTemplate;
import com.omni.finance.client.MasterInventoryIdentityClient;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.ProcurementMatchDtos;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinClosingBatchMapper;
import com.omni.finance.mapper.FinInboxEventMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinMatchQuotaMapper;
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
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 用生产 Inbox、凭证和 Outbox 在隔离 MySQL 验证库存消息路由与恢复。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "finance")
class InventoryPostingMySqlTest {

    private static final YearMonth MONTH = YearMonth.now().minusMonths(2);
    private static final String ENTITY_CN = "LE-FIX-R04-CN";
    private static final String ENTITY_EU = "LE-FIX-R04-EU";
    private static final long ENTITY_CN_ID = 1_000_000_000_001_401_001L;
    private static final long ENTITY_EU_ID = 1_000_000_000_001_401_002L;
    private static final String SKU = "SKU-FIX-R04";
    private static final String SKU_ID = "1000000000001401003";
    private static final String RECEIPT_LINE = "1000000000001401004";
    private static final String PO_LINE = "1000000000001401005";
    private static final String RECEIPT_ACTION = RECEIPT_LINE + ":RELEASE";
    private static final String C04 = "inventory.stock-movement.confirmed.v1";
    private static final String C14 = "inventory.supplier-return.confirmed.v1";

    private long tenant;
    private JdbcTemplate jdbc;
    private InventoryFinanceServiceImpl service;
    private LedgerPostingServiceImpl ledger;
    private TransactionTemplate transactions;
    private ProcurementInternalClient procurement;

    @BeforeEach
    void createFinanceFixture() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_finance?"));
        assertTrue(user != null && user.matches("ef_r_finance_[0-9a-f]{8}"));
        UnpooledDataSource dataSource = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(dataSource);
        assertEquals("erp_fix_finance", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);
        var manager = new DataSourceTransactionManager(dataSource);
        transactions = new TransactionTemplate(manager);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("finance-fixture", new SpringManagedTransactionFactory(), dataSource));
        var interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        configuration.addMappers("com.omni.finance.mapper");
        configuration.addMapper(SysMqMessageMapper.class);
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        var beans = new DefaultListableBeanFactory();
        var json = new JacksonConfig(beans.getBeanProvider(com.fasterxml.jackson.databind.Module.class),
                beans.getBeanProvider(tools.jackson.databind.JacksonModule.class)).objectMapper();
        var relay = new ReliableMessageTemplate(session.getMapper(SysMqMessageMapper.class), json, mock(MqLogMetrics.class));
        ReflectionTestUtils.setField(relay, "serviceName", "omni-finance");
        var results = new FinancePostingResultPublisher(relay);
        var master = mock(MasterInventoryIdentityClient.class);
        when(master.resolve(tenant, tenant, ENTITY_CN, SKU)).thenReturn(R.ok(
                new MasterInventoryIdentityClient.Identity(tenant, ENTITY_CN_ID, ENTITY_CN, "CNY", Long.valueOf(SKU_ID), SKU)));
        when(master.resolve(tenant, tenant, ENTITY_EU, SKU)).thenReturn(R.ok(
                new MasterInventoryIdentityClient.Identity(tenant, ENTITY_EU_ID, ENTITY_EU, "EUR", Long.valueOf(SKU_ID), SKU)));
        when(master.resolve(tenant, tenant, "UNKNOWN", SKU)).thenReturn(R.ok(
                new MasterInventoryIdentityClient.Identity(tenant, null, null, null, Long.valueOf(SKU_ID), SKU)));
        var ledgers = session.getMapper(FinLedgerMapper.class);
        var vouchers = session.getMapper(FinVoucherMapper.class);
        var exceptions = session.getMapper(FinPostingExceptionMapper.class);
        procurement = mock(ProcurementInternalClient.class);
        ledger = new LedgerPostingServiceImpl(ledgers, session.getMapper(FinAccountMapper.class),
                session.getMapper(FinPeriodMapper.class), session.getMapper(FinClosingBatchMapper.class),
                session.getMapper(FinRuleVersionMapper.class), vouchers, session.getMapper(FinVoucherLineMapper.class),
                exceptions, json, results, mock(com.omni.finance.client.InventoryInternalClient.class));
        service = new InventoryFinanceServiceImpl(session.getMapper(FinInboxEventMapper.class), exceptions, vouchers,
                ledger, new InventoryPostingResolver(master, ledgers, session.getMapper(FinMatchQuotaMapper.class),
                    vouchers, procurement), mock(FinanceStocktakePosting.class), mock(SupplierReturnCreditPosting.class),
                    results, json, manager);
    }

    @Test
    void postsLegacyAndCurrentEventsToTheirOwnLedgersAndRetainsPostedResultOnConflicts() throws Exception {
        long cn = seedLedger("FIX-CN", ENTITY_CN, "CNY", "OPEN");
        long eu = seedLedger("FIX-EU", ENTITY_EU, "EUR", "OPEN");
        var legacy = stockEvent("legacy", "receipt-cn", "RECEIPT_AVAILABLE", "PROCUREMENT", ENTITY_CN, "CNY", "100.00");
        legacy.remove("eventType");
        legacy.remove("legalEntityId");
        legacy.remove("skuId");
        legacy.remove("warehouseCode");
        legacy.put("tenantId", tenant);
        service.handleStockMovement(legacy);
        var current = stockEvent("current", "receipt-eu", "RELEASE", "PROCUREMENT", ENTITY_EU, "EUR", "120.00");
        var repeated = new LinkedHashMap<>(current);
        repeated.put("eventId", "current-alias");
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> service.handleStockMovement(current));
            var second = executor.submit(() -> service.handleStockMovement(repeated));
            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);
        }
        assertVoucher("receipt-cn", cn, "100.00", "1405", "2202.01");
        assertVoucher("receipt-eu", eu, "120.00", "1405", "2202.01");
        assertEquals(2, vouchers());
        assertEquals(2, replies("POSTED"));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM fin_inbox_event WHERE tenant_id = ? AND status = 'ALIAS'
                """, Integer.class, tenant));
        jdbc.update("UPDATE fin_period SET status = 'CLOSED' WHERE tenant_id = ?", tenant);
        service.handleStockMovement(current);
        var conflict = new LinkedHashMap<>(current);
        conflict.put("value", "500.00");
        service.handleStockMovement(conflict);
        conflict.put("eventId", "different-id-conflict");
        service.handleStockMovement(conflict);
        assertEquals(2, vouchers());
        assertEquals(2, replies("POSTED"));
        assertEquals(0, replies("FAILED"));
        assertEquals(2, ledger.exceptions(tenant, "PENDING").stream()
                .filter(item -> "INVENTORY_EVENT_CONFLICT".equals(item.getFailureCode())).count());
    }

    @Test
    void persistsUnknownAndAmbiguousScopesAndReusesTheActionOnAuthorizedRetry() {
        seedLedger("PILOT-FIX-CN", ENTITY_CN, "CNY", "OPEN");
        var missing = stockEvent("missing", "recover-eu", "RELEASE", "PROCUREMENT", ENTITY_EU, "EUR", "120.00");
        service.handleStockMovement(missing);
        assertEquals(0, vouchers());
        assertEquals(1, replies("FAILED"));
        var pending = exceptionFor("recover-eu");
        assertNull(pending.getLedgerId());
        assertNotNull(pending.getInboxEventId());
        assertEquals("NO_MATCHING_LEDGER", pending.getFailureCode());

        long eu = seedLedger("FIX-EU", ENTITY_EU, "EUR", "OPEN");
        var voucher = service.retryException(tenant, pending.getId());
        assertEquals(voucher.getId(), service.retryException(tenant, pending.getId()).getId());
        service.handleStockMovement(missing);
        assertVoucher("recover-eu", eu, "120.00", "1405", "2202.01");
        assertEquals("RESOLVED", exceptionFor("recover-eu").getStatus());
        assertEquals(eu, exceptionFor("recover-eu").getLedgerId());
        assertEquals(1, exceptionFor("recover-eu").getRetryCount());

        seedLedger("FIX-EU-2", ENTITY_EU, "EUR", "OPEN");
        service.handleStockMovement(stockEvent("ambiguous", "receipt-ambiguous", "RELEASE", "PROCUREMENT",
                ENTITY_EU, "EUR", "120.00"));
        service.handleStockMovement(stockEvent("unknown", "receipt-unknown", "RELEASE", "PROCUREMENT",
                "UNKNOWN", "CNY", "120.00"));
        assertEquals("AMBIGUOUS_LEDGER", exceptionFor("receipt-ambiguous").getFailureCode());
        assertEquals("STOCK_IDENTITY_UNVERIFIED", exceptionFor("receipt-unknown").getFailureCode());
        assertEquals(1, vouchers());
        assertEquals(1, replies("POSTED"));
        assertEquals(3, replies("FAILED"));
    }

    @Test
    void keepsLockedPeriodAndUnsupportedSourceFailuresDurable() {
        long cn = seedLedger("FIX-CN", ENTITY_CN, "CNY", "CLOSED");
        service.handleStockMovement(stockEvent("closed", "closed-action", "RELEASE", "PROCUREMENT", ENTITY_CN, "CNY", "100.00"));
        var closed = exceptionFor("closed-action");
        assertEquals(cn, closed.getLedgerId());
        assertEquals("POSTING_FAILED", closed.getFailureCode());
        assertTrue(closed.getFailureMessage().contains("期间"));
        assertThrows(BusinessException.class, () -> service.retryException(tenant, closed.getId()));
        assertEquals(1, exceptionFor("closed-action").getRetryCount());
        service.handleStockMovement(stockEvent("bad-domain", "unmapped-issue", "ISSUE", "INVENTORY", ENTITY_CN, "CNY", "100.00"));
        assertEquals(cn, exceptionFor("unmapped-issue").getLedgerId());
        assertEquals("UNDEFINED_SOURCE_RULE", exceptionFor("unmapped-issue").getFailureCode());
        assertEquals(0, vouchers());
        assertEquals(2, replies("FAILED"));
        assertEquals("CLOSED", jdbc.queryForObject("SELECT status FROM fin_period WHERE ledger_id = ?", String.class, cn));
    }

    @Test
    void usesC14OnceAndRetainsRealHistoryWhenAnOldReturnHasNoIdentitySnapshot() {
        long cn = seedLedger("FIX-CN", ENTITY_CN, "CNY", "OPEN");
        var accrued = stockEvent("initial-receipt", RECEIPT_ACTION, "RELEASE", "PROCUREMENT", ENTITY_CN, "CNY", "100.00");
        service.handleStockMovement(accrued);
        var reverse = stockEvent("return-c04", "return-action", "REVERSAL", "PROCUREMENT", ENTITY_CN, "CNY", "25.00");
        reverse.put("postingContract", "C-14");
        reverse.put("reversalOfMovementId", accrued.get("movementId"));
        reverse.put("reversalOfSourceActionId", RECEIPT_ACTION);
        reverse.put("movementId", "24");
        service.handleStockMovement(reverse);
        var confirmed = supplierReturn("return-c14", "return-action", reverse);
        service.handleSupplierReturn(confirmed);
        service.handleSupplierReturn(confirmed);
        assertVoucher("return-action", cn, "25.00", "2202.01", "1405");
        assertEquals(2, vouchers());
        assertEquals(2, replies("POSTED"));

        jdbc.update("UPDATE fin_match_quota SET matched_qty = 1 WHERE tenant_id = ? AND ledger_id = ?", tenant, cn);
        stubReturnScope("matched-return", "CONFIRMED", "0", "0", reverse);
        service.handleSupplierReturn(supplierReturn("matched-c14", "matched-return", reverse));
        assertEquals("PURCHASE_RETURN_CREDIT_PENDING", exceptionFor("matched-return").getFailureCode());
        assertEquals(2, vouchers());
        var historical = transactions.execute(status -> ledger.post(tenant, historicalReturn()));
        assertNotNull(historical);
        service.handleSupplierReturn(legacyReturn("legacy-known", "previous-return"));
        assertEquals(historical.getId(), jdbc.queryForObject(
                "SELECT voucher_id FROM fin_inbox_event WHERE tenant_id = ? AND event_id = 'legacy-known'", Long.class, tenant));
        service.handleSupplierReturn(legacyReturn("legacy-unassigned", "unknown-return"));
        assertEquals("LEGACY_RETURN_SCOPE_UNVERIFIED", exceptionFor("unknown-return").getFailureCode());
        assertEquals(3, vouchers());
        assertEquals(3, replies("POSTED"));
        assertEquals(2, replies("FAILED"));
    }

    @Test
    void restoresPendingReturnToAccrualWhenRemainingReceiptCoversMatchedQuantity() {
        long cn = seedLedger("FIX-CN", ENTITY_CN, "CNY", "OPEN");
        var receipt = stockEvent("receipt", RECEIPT_ACTION, "RELEASE", "PROCUREMENT", ENTITY_CN, "CNY", "100.00");
        service.handleStockMovement(receipt);
        jdbc.update("""
                INSERT INTO fin_match_quota (tenant_id,ledger_id,po_line_id,matched_qty,matched_amount,version,deleted)
                VALUES (?,?,?,1,25,0,0)
                """, tenant, cn, Long.valueOf(PO_LINE));
        var returned = stockEvent("return-c04", "unbilled-return", "REVERSAL", "PROCUREMENT", ENTITY_CN, "CNY", "25.00");
        returned.put("movementId", "24");
        returned.put("reversalOfMovementId", receipt.get("movementId"));
        returned.put("reversalOfSourceActionId", RECEIPT_ACTION);
        var confirmed = supplierReturn("unbilled-c14", "unbilled-return", returned);
        service.handleSupplierReturn(confirmed);
        var pending = exceptionFor("unbilled-return");
        assertEquals("PURCHASE_RETURN_SOURCE_PENDING", pending.getFailureCode());
        assertEquals(1, vouchers());

        stubReturnScope("unbilled-return", "REQUESTED", "2", "1", returned);
        var resumed = service.retryException(tenant, pending.getId());
        assertEquals(resumed.getId(), service.retryException(tenant, pending.getId()).getId());
        service.handleSupplierReturn(confirmed);
        assertVoucher("unbilled-return", cn, "25.00", "2202.01", "1405");
        assertEquals("RESOLVED", exceptionFor("unbilled-return").getStatus());
        assertEquals(new BigDecimal("1.000000"), jdbc.queryForObject(
                "SELECT matched_qty FROM fin_match_quota WHERE tenant_id=? AND ledger_id=?", BigDecimal.class, tenant, cn));
        assertEquals(2, vouchers());
        assertEquals(2, replies("POSTED"));
    }

    private void stubReturnScope(String requestId, String status, String eligible, String pending,
                                 Map<String, Object> event) {
        var line = new ProcurementMatchDtos.MatchLine();
        line.setPoLineId(Long.valueOf(PO_LINE));
        line.setInvoiceEligibleQty(eligible);
        line.setRequestedReturnQty(pending);
        boolean confirmed = "CONFIRMED".equals(status);
        when(procurement.returnMatchContext(tenant, tenant, requestId)).thenReturn(R.ok(
                new ProcurementMatchDtos.ReturnMatchContext(requestId, "RET-FIX-R04", status, Long.valueOf(RECEIPT_LINE),
                        confirmed ? Long.valueOf(event.get("movementId").toString()) : null,
                        confirmed ? Long.valueOf(event.get("reversalOfMovementId").toString()) : null,
                        confirmed ? RECEIPT_ACTION : null, "1.000000", confirmed ? "25.00" : null,
                        ENTITY_CN, "WH-FIX-R04", "CNY", line)));
    }

    private long seedLedger(String code, String legalEntity, String currency, String status) {
        jdbc.update("""
                INSERT INTO fin_ledger (tenant_id, ledger_code, ledger_name, legal_entity_code, base_currency)
                VALUES (?, ?, 'ERP 修复夹具', ?, ?)
                """, tenant, code, legalEntity, currency);
        long id = jdbc.queryForObject("SELECT id FROM fin_ledger WHERE tenant_id = ? AND ledger_code = ?", Long.class, tenant, code);
        jdbc.update("""
                INSERT INTO fin_period (tenant_id, ledger_id, period_code, start_date, end_date, status)
                VALUES (?, ?, ?, ?, ?, ?)
                """, tenant, id, MONTH.toString(), MONTH.atDay(1), MONTH.atEndOfMonth(), status);
        jdbc.update("""
                INSERT INTO fin_account (tenant_id, ledger_id, account_code, account_name, account_type)
                SELECT ?, ?, account_code, account_name, account_type FROM fin_account
                WHERE tenant_id = 1 AND account_code IN ('1405', '2202.01', '6401')
                  AND ledger_id = (SELECT id FROM fin_ledger WHERE tenant_id = 1 AND ledger_code = 'LEDGER-PILOT-01')
                """, tenant, id);
        jdbc.update("""
                INSERT INTO fin_rule_version (tenant_id, ledger_id, rule_code, version_no, effective_from)
                VALUES (?, ?, 'POSTING-RULES-v1', 1, ?)
                """, tenant, id, MONTH.atDay(1));
        return id;
    }

    private Map<String, Object> stockEvent(String id, String action, String type, String domain,
                                           String entity, String currency, String value) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", id);
        event.put("eventType", C04);
        event.put("tenantId", Long.toString(tenant));
        event.put("sourceDomain", domain);
        event.put("sourceActionId", action);
        event.put("sourceDocumentId", "ERP-FIX-R04");
        event.put("sourceLineId", RECEIPT_LINE);
        event.put("movementId", "1000000000001401006");
        event.put("movementType", type);
        event.put("legalEntityCode", entity);
        event.put("legalEntityId", Long.toString(ENTITY_EU.equals(entity) ? ENTITY_EU_ID : ENTITY_CN_ID));
        event.put("warehouseCode", "WH-FIX-R04");
        event.put("warehouseId", "1000000000001401007");
        event.put("skuId", SKU_ID);
        event.put("skuCode", SKU);
        event.put("currencyCode", currency);
        event.put("value", value);
        event.put("businessDate", MONTH.atDay(8) + " 10:00:00");
        return event;
    }

    private Map<String, Object> supplierReturn(String id, String action, Map<String, Object> stock) {
        Map<String, Object> payload = new LinkedHashMap<>(stock);
        payload.remove("eventId");
        payload.remove("eventType");
        payload.remove("tenantId");
        payload.remove("sourceDomain");
        payload.remove("sourceActionId");
        payload.remove("movementType");
        payload.put("requestId", action);
        payload.put("returnNo", "RET-FIX-R04");
        payload.put("status", "CONFIRMED");
        payload.put("purchaseOrderLineId", PO_LINE);
        payload.put("sourceDocumentId", "RET-FIX-R04");
        payload.put("quantity", "1.000000");
        return Map.of("eventId", id, "eventType", C14, "tenantId", Long.toString(tenant), "payload", payload);
    }

    private Map<String, Object> legacyReturn(String id, String action) {
        return Map.of("eventId", id, "eventType", C14, "tenantId", tenant, "payload", Map.of(
                "requestId", action, "returnNo", "RET-LEGACY", "status", "CONFIRMED", "movementId", 24, "value", "25.00"));
    }

    private LedgerDtos.PostingRequest historicalReturn() {
        var request = new LedgerDtos.PostingRequest();
        request.setLedgerCode("FIX-CN");
        request.setLegalEntityCode(ENTITY_CN);
        request.setCurrencyCode("CNY");
        request.setSourceDomain("PROCUREMENT_RETURN");
        request.setSourceActionId("previous-return");
        request.setPostingType("PURCHASE_RETURN");
        request.setBusinessDate(MONTH.atDay(8));
        var debit = new LedgerDtos.PostingLine();
        debit.setAccountCode("2202.01");
        debit.setDebit(new BigDecimal("25.00"));
        var credit = new LedgerDtos.PostingLine();
        credit.setAccountCode("1405");
        credit.setCredit(new BigDecimal("25.00"));
        request.setLines(List.of(debit, credit));
        return request;
    }

    private void assertVoucher(String action, long ledgerId, String amount, String debit, String credit) {
        long id = jdbc.queryForObject("""
                SELECT id FROM fin_voucher WHERE tenant_id = ? AND ledger_id = ? AND source_action_id = ?
                """, Long.class, tenant, ledgerId, action);
        var voucher = ledger.get(tenant, id);
        assertEquals(amount, voucher.getTotalDebit());
        assertEquals(amount, voucher.getTotalCredit());
        assertEquals(MONTH.atDay(8).toString(), voucher.getBusinessDate());
        assertEquals(debit, voucher.getLines().getFirst().getAccountCode());
        assertEquals(credit, voucher.getLines().getLast().getAccountCode());
    }

    private int vouchers() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM fin_voucher WHERE tenant_id = ?", Integer.class, tenant);
    }

    private int replies(String status) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_mq_message
                WHERE tenant_id = ? AND binding_name = 'finance-posting-result-out-0'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.status')) = ?
                """, Integer.class, tenant, status);
    }

    private LedgerDtos.ExceptionView exceptionFor(String action) {
        return ledger.exceptions(tenant, null).stream().filter(item -> action.equals(item.getSourceActionId()))
                .findFirst().orElseThrow();
    }
}
