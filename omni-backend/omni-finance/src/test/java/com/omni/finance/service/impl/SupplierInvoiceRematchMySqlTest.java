package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.dto.InvoiceDtos;
import com.omni.finance.dto.ProcurementMatchDtos;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinApBalanceMapper;
import com.omni.finance.mapper.FinClosingBatchMapper;
import com.omni.finance.mapper.FinInvoiceAllocationMapper;
import com.omni.finance.mapper.FinInvoiceCorrectionMapper;
import com.omni.finance.mapper.FinInvoiceExceptionMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinMatchQuotaMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinPostingExceptionMapper;
import com.omni.finance.mapper.FinRuleVersionMapper;
import com.omni.finance.mapper.FinSupplierInvoiceLineMapper;
import com.omni.finance.mapper.FinSupplierInvoiceMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.security.FinanceTenantTablePolicy;
import com.omni.finance.service.FinancePostingResultPublisher;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 在隔离的 MySQL 使用正式 Finance Mapper 验证差异、额度、应付及凭证的同事务变化。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "finance")
class SupplierInvoiceRematchMySqlTest {

    private static final YearMonth MONTH = YearMonth.now().minusMonths(1);
    private static final String LEDGER = "LEDGER-PILOT-01";
    private static final long PO = 61L;
    private static final long PO_LINE = 62L;
    private static final long OPERATOR = 63L;

    private long tenant;
    private JdbcTemplate jdbc;
    private TransactionTemplate transactions;
    private SupplierInvoiceServiceImpl invoices;
    private LedgerPostingServiceImpl posting;
    private ProcurementInternalClient procurement;
    private ProcurementMatchDtos.MatchContext context;

    @BeforeEach
    void prepareFixture() {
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
        seedLedger();
        transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("finance-fixture", new SpringManagedTransactionFactory(), source));
        var tenantTables = new FinanceTenantTablePolicy();
        var interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                return new LongValue(tenant);
            }

            @Override
            public boolean ignoreTable(String tableName) {
                return !tenantTables.appliesTo(tableName);
            }
        }));
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        configuration.addMappers("com.omni.finance.mapper");
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        var json = new ObjectMapper().findAndRegisterModules();
        var ledgers = session.getMapper(FinLedgerMapper.class);
        posting = new LedgerPostingServiceImpl(ledgers, session.getMapper(FinAccountMapper.class),
                session.getMapper(FinPeriodMapper.class), session.getMapper(FinClosingBatchMapper.class),
                session.getMapper(FinRuleVersionMapper.class), session.getMapper(FinVoucherMapper.class),
                session.getMapper(FinVoucherLineMapper.class), session.getMapper(FinPostingExceptionMapper.class),
                json, mock(FinancePostingResultPublisher.class), mock(com.omni.finance.client.InventoryInternalClient.class));
        procurement = mock(ProcurementInternalClient.class);
        context = new ProcurementMatchDtos.MatchContext();
        context.setPoId(PO);
        context.setSupplierId(71L);
        context.setCurrencyCode("CNY");
        context.setStatus("PARTIAL_RECEIVED");
        var sourceLine = new ProcurementMatchDtos.MatchLine();
        sourceLine.setPoLineId(PO_LINE);
        sourceLine.setMaterialCode("SKU-B04");
        sourceLine.setUnit("EA");
        sourceLine.setUnitPrice("100.000000");
        sourceLine.setInvoiceEligibleQty("6.000000");
        context.setLines(List.of(sourceLine));
        when(procurement.matchContext(tenant, tenant, PO)).thenReturn(R.ok(context));
        invoices = new SupplierInvoiceServiceImpl(session.getMapper(FinSupplierInvoiceMapper.class),
                session.getMapper(FinSupplierInvoiceLineMapper.class), session.getMapper(FinInvoiceAllocationMapper.class),
                session.getMapper(FinInvoiceCorrectionMapper.class), session.getMapper(FinInvoiceExceptionMapper.class),
                session.getMapper(FinApBalanceMapper.class), session.getMapper(FinMatchQuotaMapper.class),
                ledgers, procurement, posting, json);
    }

    @Test
    void correctsOneCentDifferenceOnceAndPreservesTheOriginalInvoice() {
        var original = request(List.of(line(PO_LINE, "6", "100.01")));
        var disputed = transactions.execute(ignored -> invoices.create(tenant, original));
        assertNotNull(disputed);
        assertEquals("EXCEPTION", disputed.getStatus());
        assertEquals("600.06", disputed.getTotalAmount());
        assertNull(disputed.getVoucherId());
        assertEquals("OPEN", invoices.exceptions(tenant).getFirst().getStatus());
        assertTrue(invoices.exceptions(tenant).getFirst().getDetail().contains("单价不一致"));
        assertEquals(0, count("fin_voucher"));
        assertEquals(new BigDecimal("0.000000"), matchedQuantity());

        // 模拟迁移前账单的明细版本，不依赖新请求摘要才能重放。
        jdbc.update("UPDATE fin_supplier_invoice SET original_request_hash = NULL WHERE tenant_id = ?", tenant);
        var request = correction(disputed, List.of(line(PO_LINE, "6", "100.00")));
        var posted = rematch(disputed, request);
        assertEquals("MATCHED", posted.getStatus());
        assertEquals(1, posted.getMatchRevisionNo());
        assertEquals("600.00", posted.getTotalAmount());
        assertNotNull(posted.getVoucherId());
        assertEquals(posted.getVoucherId(), rematch(disputed, request).getVoucherId());
        assertEquals(posted.getVoucherId(), transactions.execute(ignored -> invoices.create(tenant, original)).getVoucherId());
        assertEquals("RESOLVED", invoices.exceptions(tenant).getFirst().getStatus());
        assertEquals(List.of("0:100.010000", "1:100.000000"), jdbc.queryForList("""
                SELECT CONCAT(match_revision_no, ':', unit_price) FROM fin_supplier_invoice_line
                WHERE tenant_id = ? ORDER BY match_revision_no, line_no
                """, String.class, tenant));
        assertEquals(new BigDecimal("6.000000"), matchedQuantity());
        assertEquals("600.00", invoices.apBalances(tenant, 71L).getFirst().getOutstandingAmount());
        assertEquals(1, count("fin_invoice_correction"));
        assertEquals(1, count("fin_invoice_allocation"));
        assertEquals(1, count("fin_ap_balance"));
        assertEquals(1, count("fin_voucher"));
        var voucher = posting.get(tenant, posted.getVoucherId());
        assertEquals("600.00", voucher.getTotalDebit());
        assertEquals("600.00", voucher.getTotalCredit());
        assertEquals(List.of("2202.01:600.00:0.00", "2202:0.00:600.00"), voucher.getLines().stream()
                .map(line -> line.getAccountCode() + ':' + line.getDebit() + ':' + line.getCredit()).toList());

        request.setReason("不同的更正内容");
        assertEquals(409, assertThrows(BusinessException.class, () -> rematch(disputed, request)).getCode());
        request.setRequestId("new-action-after-posting");
        assertEquals(409, assertThrows(BusinessException.class, () -> rematch(disputed, request)).getCode());
    }

    @Test
    void rejectsCombinedQuantityAndRollsBackCorrectionWhenPeriodCloses() {
        var original = request(List.of(line(PO_LINE, "4", "100.00"), line(PO_LINE, "3", "100.00"),
                line(999L, "1", "100.00")));
        var disputed = transactions.execute(ignored -> invoices.create(tenant, original));
        assertEquals("EXCEPTION", disputed.getStatus());
        assertEquals(3, disputed.getLines().size());
        assertEquals(999L, disputed.getLines().getLast().getPoLineId());
        String detail = invoices.exceptions(tenant).getFirst().getDetail();
        assertTrue(detail.contains("可匹配数量不足"));
        assertTrue(detail.contains("采购行不存在"));
        assertEquals(new BigDecimal("0.000000"), matchedQuantity());

        jdbc.update("UPDATE fin_period SET status = 'CLOSED' WHERE tenant_id = ?", tenant);
        var request = correction(disputed, List.of(line(PO_LINE, "6", "100.00")));
        assertEquals(409, assertThrows(BusinessException.class, () -> rematch(disputed, request)).getCode());
        assertEquals(0, count("fin_invoice_correction"));
        assertEquals(0, count("fin_invoice_allocation"));
        assertEquals(0, count("fin_ap_balance"));
        assertEquals(0, count("fin_voucher"));
        assertEquals("OPEN", invoices.exceptions(tenant).getFirst().getStatus());
        assertEquals(0, invoices.get(tenant, disputed.getId()).getMatchRevisionNo());
        assertEquals(new BigDecimal("0.000000"), matchedQuantity());
    }

    @Test
    void refreshesQuantityUnderMatchLockAndReservesAnInFlightReturn() {
        var current = new ProcurementMatchDtos.MatchContext();
        current.setPoId(PO);
        current.setSupplierId(context.getSupplierId());
        current.setCurrencyCode(context.getCurrencyCode());
        current.setStatus(context.getStatus());
        var line = new ProcurementMatchDtos.MatchLine();
        line.setPoLineId(PO_LINE);
        line.setUnitPrice("100.000000");
        line.setInvoiceEligibleQty("6.000000");
        line.setRequestedReturnQty("1.000000");
        current.setLines(List.of(line));
        when(procurement.matchContext(tenant, tenant, PO)).thenReturn(R.ok(context), R.ok(current));

        var disputed = transactions.execute(ignored -> invoices.create(tenant, request(List.of(line(PO_LINE, "6", "100.00")))));
        assertEquals("EXCEPTION", disputed.getStatus());
        assertNull(disputed.getVoucherId());
        assertEquals(new BigDecimal("0.000000"), matchedQuantity());
        assertEquals(0, count("fin_invoice_allocation"));
        assertEquals(0, count("fin_voucher"));
    }

    private void seedLedger() {
        jdbc.update("""
                INSERT INTO fin_ledger (tenant_id, ledger_code, ledger_name, legal_entity_code, base_currency)
                VALUES (?, ?, '采购三单匹配试点', 'LE-B04', 'CNY')
                """, tenant, LEDGER);
        Long ledgerId = jdbc.queryForObject("SELECT id FROM fin_ledger WHERE tenant_id = ? AND ledger_code = ?",
                Long.class, tenant, LEDGER);
        jdbc.update("""
                INSERT INTO fin_period (tenant_id, ledger_id, period_code, start_date, end_date, status)
                VALUES (?, ?, ?, ?, ?, 'OPEN')
                """, tenant, ledgerId, MONTH.toString(), MONTH.atDay(1), MONTH.atEndOfMonth());
        jdbc.update("""
                INSERT INTO fin_account (tenant_id, ledger_id, account_code, account_name, account_type)
                SELECT ?, ?, account_code, account_name, account_type FROM fin_account
                WHERE tenant_id = 1 AND account_code IN ('2202', '2202.01')
                  AND ledger_id = (SELECT id FROM fin_ledger WHERE tenant_id = 1 AND ledger_code = ?)
                """, tenant, ledgerId, LEDGER);
        jdbc.update("""
                INSERT INTO fin_rule_version (tenant_id, ledger_id, rule_code, version_no, effective_from)
                VALUES (?, ?, 'POSTING-RULES-v1', 1, ?)
                """, tenant, ledgerId, MONTH.atDay(1));
    }

    private InvoiceDtos.CreateRequest request(List<InvoiceDtos.Line> lines) {
        var request = new InvoiceDtos.CreateRequest();
        request.setRequestId("B04-CREATE");
        request.setPoId(PO);
        request.setInvoiceNo("B04-NET-INVOICE");
        request.setInvoiceDate(MONTH.atDay(10));
        request.setLines(lines);
        return request;
    }

    private InvoiceDtos.RematchRequest correction(InvoiceDtos.InvoiceView invoice, List<InvoiceDtos.Line> lines) {
        var request = new InvoiceDtos.RematchRequest();
        request.setRequestId("B04-REMATCH");
        request.setVersion(invoice.getVersion());
        request.setApprovalRef("B04-ISOLATED-REVIEW");
        request.setReason("试点核对采购单价");
        request.setLines(lines);
        return request;
    }

    private InvoiceDtos.Line line(long poLineId, String quantity, String price) {
        var line = new InvoiceDtos.Line();
        line.setPoLineId(poLineId);
        line.setQuantity(new BigDecimal(quantity));
        line.setUnitPrice(new BigDecimal(price));
        return line;
    }

    private InvoiceDtos.InvoiceView rematch(InvoiceDtos.InvoiceView invoice, InvoiceDtos.RematchRequest request) {
        return transactions.execute(ignored -> invoices.rematch(tenant, invoice.getId(), OPERATOR, request));
    }

    private BigDecimal matchedQuantity() {
        return jdbc.queryForObject("SELECT matched_qty FROM fin_match_quota WHERE tenant_id = ? AND po_line_id = ?",
                BigDecimal.class, tenant, PO_LINE);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE tenant_id = ?", Integer.class, tenant);
    }
}
