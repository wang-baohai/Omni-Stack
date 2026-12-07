package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.InventoryInternalClient;
import com.omni.finance.client.ManufacturingInternalClient;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.dto.BankDtos;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.OpeningClosingDtos;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinClosingBalanceMapper;
import com.omni.finance.mapper.FinClosingBatchMapper;
import com.omni.finance.mapper.FinInboxEventMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinOpeningBatchMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinPostingExceptionMapper;
import com.omni.finance.mapper.FinRuleVersionMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.security.FinanceTenantTablePolicy;
import com.omni.finance.service.BankReconciliationService;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 在隔离 MySQL 上使用生产 Mapper 验证关账准入和跨期控制对账。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "finance")
class ClosingPeriodMySqlTest {

    private static final String LEDGER = "ERP-FIX-R03";
    private static final String ENTITY = "ERP-FIX-LE";
    private static final String WAREHOUSE = "WH-PILOT-01";
    private static final YearMonth MONTH = YearMonth.now().minusMonths(2);

    private JdbcTemplate jdbc;
    private TransactionTemplate postingTransaction;
    private LedgerPostingServiceImpl postingService;
    private OpeningClosingServiceImpl closingService;
    private BankReconciliationService bank;
    private InventoryInternalClient inventory;
    private ManufacturingInternalClient manufacturing;
    private ProcurementInternalClient procurement;
    private SalesInternalClient sales;
    private long tenant;

    @BeforeEach
    void prepareLedgerInIsolatedSchema() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_finance?"));
        assertTrue(user != null && user.matches("ef_r_finance_[0-9a-f]{8}"));
        UnpooledDataSource source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        assertEquals("erp_fix_finance", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);
        long ledgerId = tenant + 1;
        seedLedger(ledgerId);

        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("finance-fixture", new SpringManagedTransactionFactory(), source));
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        FinanceTenantTablePolicy tenantTables = new FinanceTenantTablePolicy();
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
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        configuration.addInterceptor(interceptor);
        configuration.addMappers("com.omni.finance.mapper");
        SqlSessionTemplate session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        DataSourceTransactionManager manager = new DataSourceTransactionManager(source);
        postingTransaction = new TransactionTemplate(manager);

        bank = mock(BankReconciliationService.class);
        inventory = mock(InventoryInternalClient.class);
        manufacturing = mock(ManufacturingInternalClient.class);
        procurement = mock(ProcurementInternalClient.class);
        sales = mock(SalesInternalClient.class);
        for (YearMonth period : List.of(MONTH, MONTH.plusMonths(1), MONTH.plusMonths(2))) {
            when(bank.closeBlockers(tenant, period.toString())).thenReturn(new BankDtos.CloseBlockerView());
            inventoryValue(period, "0.00");
            String cutoff = period.atEndOfMonth().toString();
            when(manufacturing.wipSummary(tenant, tenant, period.toString(), ENTITY, cutoff))
                    .thenReturn(R.ok(wip(period, ENTITY, "0.00", "0.00", "0.00", 0, 0, "a")));
            var emptyTrade = trade(period.atEndOfMonth(), 0, 0, null, "0");
            when(procurement.closingStockActions(tenant, tenant, ENTITY, null, cutoff)).thenReturn(R.ok(emptyTrade));
            when(sales.closingStockActions(tenant, tenant, ENTITY, null, cutoff)).thenReturn(R.ok(emptyTrade));
        }

        ObjectMapper json = new ObjectMapper().findAndRegisterModules();
        postingService = new LedgerPostingServiceImpl(session.getMapper(FinLedgerMapper.class),
                session.getMapper(FinAccountMapper.class), session.getMapper(FinPeriodMapper.class),
                session.getMapper(FinClosingBatchMapper.class), session.getMapper(FinRuleVersionMapper.class),
                session.getMapper(FinVoucherMapper.class), session.getMapper(FinVoucherLineMapper.class),
                session.getMapper(FinPostingExceptionMapper.class), json, mock(FinancePostingResultPublisher.class), inventory);
        closingService = new OpeningClosingServiceImpl(session.getMapper(FinOpeningBatchMapper.class),
                session.getMapper(FinClosingBatchMapper.class), session.getMapper(FinLedgerMapper.class),
                session.getMapper(FinPeriodMapper.class), session.getMapper(FinAccountMapper.class),
                session.getMapper(FinVoucherMapper.class), session.getMapper(FinVoucherLineMapper.class),
                session.getMapper(FinPostingExceptionMapper.class), session.getMapper(FinInboxEventMapper.class),
                session.getMapper(FinClosingBalanceMapper.class),
                postingService, inventory, manufacturing,
                new TradeClosingSources(session.getMapper(FinLedgerMapper.class), procurement, sales), bank, json, manager);
        ReflectionTestUtils.setField(closingService, "ledgerCode", LEDGER);
    }

    @Test
    void closingWaitsForAnEarlierPostingAndRejectsLaterWrites() throws Exception {
        CountDownLatch voucherWritten = new CountDownLatch(1);
        CountDownLatch permitPostingCommit = new CountDownLatch(1);
        CountDownLatch closeInvoked = new CountDownLatch(1);
        CountDownLatch checkStarted = new CountDownLatch(1);
        CountDownLatch permitCloseFinish = new CountDownLatch(1);
        when(bank.closeBlockers(tenant, MONTH.toString())).thenAnswer(ignored -> {
            checkStarted.countDown();
            await(permitCloseFinish);
            return new BankDtos.CloseBlockerView();
        });
        OpeningClosingDtos.ClosingCmd command = closeCommand(MONTH);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var posting = workers.submit(() -> postingTransaction.execute(status -> {
                LedgerDtos.VoucherView voucher = postingService.post(tenant, posting("ERP-FIX-R03-FIRST"));
                voucherWritten.countDown();
                await(permitPostingCommit);
                return voucher;
            }));
            await(voucherWritten);
            var closing = workers.submit(() -> {
                closeInvoked.countDown();
                return closingService.close(tenant, command);
            });
            await(closeInvoked);
            assertFalse(checkStarted.await(250, TimeUnit.MILLISECONDS));
            assertEquals("OPEN", currentPeriodStatus());
            permitPostingCommit.countDown();
            LedgerDtos.VoucherView beforeClose = posting.get(10, TimeUnit.SECONDS);
            await(checkStarted);
            assertEquals("CLOSING", currentPeriodStatus());
            var active = closingService.closingStatus(tenant, MONTH.toString());
            assertEquals("CLOSING", active.getPeriodStatus());
            assertEquals("CHECKING", active.getBatch().getStatus());
            assertEquals(command.getBatchKey(), active.getBatch().getBatchKey());
            assertEquals(409, assertThrows(BusinessException.class, () -> postingTransaction.execute(
                    status -> postingService.post(tenant, posting("ERP-FIX-R03-LATE")))).getCode());
            LedgerDtos.PostingRequest forgedClose = posting("ERP-FIX-R03-UNGUARDED");
            forgedClose.setPostingType("PERIOD_CLOSE");
            assertEquals(409, assertThrows(BusinessException.class, () -> postingTransaction.execute(
                    status -> postingService.post(tenant, forgedClose))).getCode());
            permitCloseFinish.countDown();
            OpeningClosingDtos.ClosingView finished = closing.get(10, TimeUnit.SECONDS);
            assertEquals("CLOSED", currentPeriodStatus());
            assertEquals("CLOSED", finished.getStatus());
            assertEquals("1:" + beforeClose.getId(), finished.getWatermark());
            assertNotNull(finished.getClosingVoucherId());
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM fin_voucher WHERE tenant_id = ?",
                    Integer.class, tenant));
            assertEquals(finished.getClosingVoucherId(),
                    closingService.close(tenant, command).getClosingVoucherId());
            assertEquals(409, assertThrows(BusinessException.class,
                    () -> closingService.close(tenant, closeCommand(MONTH.plusMonths(1)))).getCode());
        } finally {
            permitPostingCommit.countDown();
            permitCloseFinish.countDown();
            workers.shutdownNow();
        }
    }

    @Test
    void aBlockedAttemptReopensOnlyItsPeriodAndCanResumeWithTheSameKey() {
        assertNull(closingService.closingStatus(tenant, MONTH.toString()).getBatch());
        BankDtos.CloseBlockerView blocked = new BankDtos.CloseBlockerView();
        blocked.setUnmatched(1);
        when(bank.closeBlockers(tenant, MONTH.toString())).thenReturn(blocked);
        OpeningClosingDtos.ClosingCmd command = closeCommand(MONTH);
        OpeningClosingDtos.ClosingView first = closingService.close(tenant, command);
        assertEquals("BLOCKED", first.getStatus());
        assertEquals("OPEN", currentPeriodStatus());
        var resumable = closingService.closingStatus(tenant, MONTH.toString());
        assertEquals("OPEN", resumable.getPeriodStatus());
        assertEquals(first.getId(), resumable.getBatch().getId());
        assertEquals(command.getBatchKey(), resumable.getBatch().getBatchKey());
        assertEquals(first.getCheckResult(), resumable.getBatch().getCheckResult());
        assertNull(closingService.closingStatus(tenant, MONTH.plusMonths(1).toString()).getBatch());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM fin_voucher WHERE tenant_id = ?",
                Integer.class, tenant));

        when(bank.closeBlockers(tenant, MONTH.toString())).thenReturn(new BankDtos.CloseBlockerView());
        OpeningClosingDtos.ClosingView retry = closingService.close(tenant, command);
        assertEquals(first.getId(), retry.getId());
        assertEquals("CLOSED", retry.getStatus());
        assertEquals("CLOSED", currentPeriodStatus());
        var closed = closingService.closingStatus(tenant, MONTH.toString());
        assertEquals("CLOSED", closed.getPeriodStatus());
        assertEquals(retry.getId(), closed.getBatch().getId());
    }

    @Test
    void closesOnlyAfterThePeriodEndAndPreservesExistingBatchRecovery() {
        LocalDate today = LocalDate.now();
        String periodCode = MONTH.toString();
        String endDateUpdate = "UPDATE fin_period SET end_date = ? WHERE tenant_id = ? AND period_code = ?";
        var command = closeCommand(MONTH);

        for (LocalDate cutoff : List.of(today.plusDays(1), today)) {
            jdbc.update(endDateUpdate, cutoff, tenant, periodCode);
            var status = closingService.closingStatus(tenant, periodCode);
            assertEquals("OPEN", status.getPeriodStatus());
            assertFalse(status.isPeriodEnded());
            assertEquals(cutoff.plusDays(1).toString(), status.getEarliestClosingDate());
            assertNull(status.getBatch());
            var rejection = assertThrows(BusinessException.class, () -> closingService.close(tenant, command));
            assertEquals(409, rejection.getCode());
            assertTrue(rejection.getMessage().contains(status.getEarliestClosingDate()));
            assertEquals("OPEN", currentPeriodStatus());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM fin_closing_batch WHERE tenant_id = ?",
                    Integer.class, tenant));
        }

        jdbc.update("""
                INSERT INTO fin_closing_batch (tenant_id, ledger_id, period_id, period_code, batch_key, status)
                SELECT tenant_id, ledger_id, id, period_code, ?, 'CHECKING'
                FROM fin_period WHERE tenant_id = ? AND period_code = ?
                """, command.getBatchKey(), tenant, periodCode);
        jdbc.update("UPDATE fin_period SET status = 'CLOSING' WHERE tenant_id = ? AND period_code = ?",
                tenant, periodCode);
        var blocked = closingService.close(tenant, command);
        assertEquals("BLOCKED", blocked.getStatus());
        assertTrue(blocked.getCheckResult().contains(today.plusDays(1).toString()));
        assertEquals("OPEN", currentPeriodStatus());
        assertNull(blocked.getReconciliationSnapshot());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM fin_voucher WHERE tenant_id = ?", Integer.class, tenant));
        verifyNoInteractions(bank, manufacturing);

        jdbc.update(endDateUpdate, MONTH.atEndOfMonth(), tenant, periodCode);
        assertTrue(closingService.closingStatus(tenant, periodCode).isPeriodEnded());
        var closed = closingService.close(tenant, command);
        assertEquals(blocked.getId(), closed.getId());
        assertEquals("CLOSED", closed.getStatus());
        assertNotNull(closed.getReconciliationSnapshot());
        jdbc.update(endDateUpdate, today, tenant, periodCode);
        assertEquals(closed.getReconciliationSnapshot(), closingService.close(tenant, command).getReconciliationSnapshot());
    }

    @Test
    void closesManufacturingExpensesOnTheirOriginalAccountsAndTransfersLoss() {
        post(MONTH, "ERP-B08-S04-OVERHEAD", "MANUAL", "5101", "2211", "35.00");
        post(MONTH, "ERP-B08-S04-ABSORPTION", "MANUAL", "2211", "5101", "30.00");
        post(MONTH, "ERP-B08-S04-SCRAP", "MANUAL", "6711", "2211", "30.00");

        OpeningClosingDtos.ClosingCmd command = closeCommand(MONTH);
        OpeningClosingDtos.ClosingView close = closingService.close(tenant, command);
        assertEquals("CLOSED", close.getStatus());
        assertEquals("CLOSED", currentPeriodStatus());
        assertNotNull(close.getClosingVoucherId());
        LedgerDtos.VoucherView voucher = postingService.get(tenant, close.getClosingVoucherId());
        assertEquals(List.of("5101:0.00:5.00", "6711:0.00:30.00", "4103:35.00:0.00"),
                voucher.getLines().stream().map(line -> line.getAccountCode() + ":" + line.getDebit()
                        + ":" + line.getCredit()).toList());
        assertEquals("35.00", voucher.getTotalDebit());
        assertEquals("35.00", voucher.getTotalCredit());
        var trial = closingService.trialBalance(tenant, MONTH.toString());
        assertTrue(trial.isBalanced());
        assertEquals(List.of("4103:35.00", "5101:0.00", "6711:0.00"), trial.getLines().stream()
                .filter(line -> List.of("4103", "5101", "6711").contains(line.getAccountCode()))
                .map(line -> line.getAccountCode() + ":" + line.getBalance()).sorted().toList());
        assertEquals(close.getClosingVoucherId(), closingService.close(tenant, command).getClosingVoucherId());
        jdbc.update("""
                UPDATE fin_closing_batch SET closing_voucher_id = NULL, reconciliation_snapshot = NULL
                WHERE tenant_id = ? AND id = ?
                """, tenant, close.getId());
        var legacy = closingService.closingStatus(tenant, MONTH.toString()).getBatch();
        assertEquals(close.getClosingVoucherId(), legacy.getClosingVoucherId());
        assertNull(legacy.getReconciliationSnapshot());
        assertNull(closingService.close(tenant, command).getReconciliationSnapshot());
        assertNull(jdbc.queryForObject("SELECT closing_voucher_id FROM fin_closing_batch WHERE tenant_id = ? AND id = ?",
                Long.class, tenant, close.getId()));
    }

    @Test
    void clearsOppositeExpenseBalancesEvenWhenThePeriodResultIsZero() {
        post(MONTH, "ERP-B08-S04-OFFSET", "MANUAL", "6711", "5101", "20.00");

        OpeningClosingDtos.ClosingView close = closingService.close(tenant, closeCommand(MONTH));
        assertEquals("CLOSED", close.getStatus());
        assertNotNull(close.getClosingVoucherId());
        LedgerDtos.VoucherView voucher = postingService.get(tenant, close.getClosingVoucherId());
        assertEquals(List.of("5101:20.00:0.00", "6711:0.00:20.00"), voucher.getLines().stream()
                .map(line -> line.getAccountCode() + ":" + line.getDebit() + ":" + line.getCredit()).toList());
        assertTrue(closingService.trialBalance(tenant, MONTH.toString()).getLines().stream()
                .allMatch(line -> "0.00".equals(line.getBalance())));
    }

    @Test
    void financialStatementsKeepOperatingResultsAndRollBalancesForwardAfterClose() {
        YearMonth month = MONTH.plusMonths(1);
        String period = month.toString();
        long openingId = post(MONTH, "ERP-B12-S03-OPENING", "OPENING_BALANCE", "1002", "4001", "1000.00");
        long saleId = post(month, "ERP-B12-S03-SALE", "MANUAL", "1002", "6001", "600.00");
        post(month, "ERP-B12-S03-COST", "MANUAL", "6401", "1002", "395.00");
        post(month, "ERP-B12-S03-FEE", "MANUAL", "6603", "1002", "5.00");

        var open = closingService.report(tenant, period);
        assertEquals("OPEN", open.getPeriodStatus());
        assertEquals("200.00", open.getUnclosedProfit());
        assertEquals("1200.00", open.getTotalAssets());
        assertEquals(open.getTotalAssets(), open.getTotalLiabilitiesEquity());
        var close = closingService.close(tenant, closeCommand(month));
        assertEquals("CLOSED", close.getStatus());
        assertNotNull(close.getClosingVoucherId());

        var report = closingService.report(tenant, period);
        assertEquals("CLOSED", report.getPeriodStatus());
        assertEquals(month.atEndOfMonth().toString(), report.getAsOfDate());
        assertEquals("1200.00", report.getTotalAssets());
        assertEquals(report.getTotalAssets(), report.getTotalLiabilitiesEquity());
        assertEquals("0.00", report.getUnclosedProfit());
        assertEquals("600.00", report.getRevenue());
        assertEquals("400.00", report.getExpense());
        assertEquals("200.00", report.getGrossProfit());
        assertEquals(open.getIncomeStatement(), report.getIncomeStatement());

        var balanceSheet = OpeningClosingDtos.Statement.BALANCE_SHEET;
        var incomeStatement = OpeningClosingDtos.Statement.INCOME_STATEMENT;
        var cashPage = closingService.statementEntries(tenant, period, "1002", balanceSheet, 1, 1);
        assertEquals(4, cashPage.getTotal());
        assertEquals(1, cashPage.getRecords().size());
        assertEquals(openingId, cashPage.getRecords().getFirst().getVoucherId());
        assertEquals(saleId, closingService.statementEntries(tenant, period, "1002", balanceSheet, 2, 1)
                .getRecords().getFirst().getVoucherId());
        var income = closingService.statementEntries(tenant, period, "6001", incomeStatement, 1, 20);
        assertEquals(1, income.getTotal());
        assertEquals(saleId, income.getRecords().getFirst().getVoucherId());
        assertEquals("ERP-B12-S03-SALE", income.getRecords().getFirst().getSourceDocumentId());
        var equity = closingService.statementEntries(tenant, period, "4103", balanceSheet, 1, 20);
        assertEquals(close.getClosingVoucherId(), equity.getRecords().getFirst().getVoucherId());

        var nextPeriod = closingService.report(tenant, month.plusMonths(1).toString());
        assertEquals("1200.00", nextPeriod.getTotalAssets());
        assertEquals("1200.00", nextPeriod.getTotalLiabilitiesEquity());
        assertEquals("0.00", nextPeriod.getGrossProfit());
        assertTrue(nextPeriod.getIncomeStatement().isEmpty());
        assertEquals(400, assertThrows(BusinessException.class, () ->
                closingService.statementEntries(tenant, period, "1002", incomeStatement, 1, 20)).getCode());
    }

    @Test
    void reportsBothPeriodsFromDocumentsAndAllocationsAndDatesAReversalInItsOwnPeriod() {
        YearMonth nextMonth = MONTH.plusMonths(1);
        long ledger = tenant + 1;
        long ar = tenant + 10;
        long ap = tenant + 20;
        long arVoucher = post(MONTH, "AR-R03", "SALES_INVOICE", "1122", "6001", "120.00");
        long apVoucher = post(MONTH, "AP-R03", "EXPENSE", "6603", "2202", "90.00");
        jdbc.update("""
                INSERT INTO fin_ar_invoice
                  (id, tenant_id, ledger_id, legal_entity_code, invoice_no, partner_id, source_order_id,
                   currency_code, invoice_date, total_amount, foreign_amount, exchange_rate, request_id, voucher_id)
                VALUES (?, ?, ?, ?, 'AR-R03', 1, 1, 'USD', ?, 120.00, 20.00, 6.000000, 'AR-R03', ?)
                """, ar, tenant, ledger, ENTITY, MONTH.atDay(5), arVoucher);
        jdbc.update("""
                INSERT INTO fin_supplier_invoice
                  (id, tenant_id, ledger_id, legal_entity_code, invoice_no, supplier_id, po_id, currency_code,
                   invoice_date, total_amount, request_id, source_action_id, voucher_id)
                VALUES (?, ?, ?, ?, 'AP-R03', 1, 1, 'CNY', ?, 90.00, 'AP-R03', 'AP-R03', ?)
                """, ap, tenant, ledger, ENTITY, MONTH.atDay(5), apVoucher);
        jdbc.update("""
                INSERT INTO fin_ar_balance
                  (id, tenant_id, ledger_id, partner_id, currency_code, invoice_id, original_amount,
                   received_amount, outstanding_amount)
                VALUES (?, ?, ?, 1, 'CNY', ?, 120.00, 30.00, 90.00)
                """, ar, tenant, ledger, ar);
        jdbc.update("""
                INSERT INTO fin_ap_balance
                  (id, tenant_id, ledger_id, supplier_id, currency_code, invoice_id, original_amount,
                   paid_amount, outstanding_amount)
                VALUES (?, ?, ?, 1, 'CNY', ?, 90.00, 40.00, 50.00)
                """, ap, tenant, ledger, ap);
        long receipt = tenant + 11;
        long payment = tenant + 21;
        long receiptVoucher = post(nextMonth, "RC-R03", "CUSTOMER_RECEIPT", "1002", "1122", "30.00");
        long paymentVoucher = post(nextMonth, "PY-R03", "SUPPLIER_PAYMENT", "2202", "1002", "40.00");
        jdbc.update("""
                INSERT INTO fin_receipt
                  (id, tenant_id, ledger_id, legal_entity_code, receipt_no, partner_id,
                   amount, currency_code, request_id, voucher_id)
                VALUES (?, ?, ?, ?, 'RC-R03', 1, 30.00, 'CNY', 'RC-R03', ?)
                """, receipt, tenant, ledger, ENTITY, receiptVoucher);
        jdbc.update("""
                INSERT INTO fin_receipt_allocation (tenant_id, receipt_id, ar_balance_id, amount)
                VALUES (?, ?, ?, 30.00)
                """, tenant, receipt, ar);
        jdbc.update("""
                INSERT INTO fin_payment
                  (id, tenant_id, ledger_id, legal_entity_code, payment_no, supplier_id, invoice_id,
                   amount, currency_code, status, request_id, voucher_id)
                VALUES (?, ?, ?, ?, 'PY-R03', 1, ?, 55.00, 'CNY', 'CONFIRMED', 'PY-R03', ?)
                """, payment, tenant, ledger, ENTITY, ap, paymentVoucher);
        jdbc.update("""
                INSERT INTO fin_payment_allocation (tenant_id, payment_id, ap_balance_id, amount)
                VALUES (?, ?, ?, 40.00)
                """, tenant, payment, ap);

        assertControlBalances(MONTH, "120.00", "90.00");
        assertControlBalances(nextMonth, "90.00", "50.00");
        var movement = closingService.trialBalance(tenant, nextMonth.toString()).getLines().stream()
                .filter(line -> "1122".equals(line.getAccountCode())).findFirst().orElseThrow();
        assertEquals("30.00", movement.getCredit());
        assertEquals("0.00", movement.getDebit());

        LedgerDtos.ReverseRequest reversal = new LedgerDtos.ReverseRequest();
        reversal.setActionId("RC-REVERSE-R03");
        reversal.setReason("隔离夹具跨期冲销");
        var reversed = postingTransaction.execute(status -> postingService.reverse(tenant, receiptVoucher, reversal));
        assertNotNull(reversed);
        assertControlBalances(MONTH, "120.00", "90.00");
        assertControlBalances(nextMonth, "90.00", "50.00");
        assertControlBalances(MONTH.plusMonths(2), "120.00", "50.00");
        var drill = closingService.drill(tenant, nextMonth.toString(), "1122").getLines().getFirst();
        assertEquals(receiptVoucher, drill.getVoucherId());
        assertEquals("RC-R03", drill.getSourceDocumentId());
        assertEquals(nextMonth.atDay(5).toString(), drill.getVoucherDate());
    }

    @Test
    void blocksClosingWhenAnOpeningVoucherHasNoUnderlyingOpenItems() {
        OpeningClosingDtos.OpeningCmd opening = new OpeningClosingDtos.OpeningCmd();
        opening.setBatchKey("ERP-FIX-R03-NO-OPEN-ITEMS");
        opening.setOpeningDate(MONTH.atDay(1));
        var ar = new OpeningClosingDtos.OpeningLine();
        ar.setAccountCode("1122");
        ar.setDebit(new BigDecimal("120.00"));
        var ap = new OpeningClosingDtos.OpeningLine();
        ap.setAccountCode("2202");
        ap.setCredit(new BigDecimal("120.00"));
        opening.setLines(List.of(ar, ap));
        var batch = postingTransaction.execute(status -> closingService.importOpening(tenant, opening));
        assertNotNull(batch);
        assertNotNull(batch.getVoucherId());
        var reconciliation = closingService.reconciliation(tenant, MONTH.toString());
        assertFalse(reconciliation.isBalanced());
        for (String name : List.of("AR_CONTROL", "AP_CONTROL")) {
            var item = control(reconciliation, name);
            assertEquals("BLOCKED", item.getStatus());
            assertEquals("120.00", item.getGlAmount());
            assertEquals("0.00", item.getSubledgerAmount());
            assertTrue(item.getDetail().contains(opening.getBatchKey()));
        }
        var closing = closingService.close(tenant, closeCommand(MONTH));
        assertEquals("BLOCKED", closing.getStatus());
        assertTrue(closing.getCheckResult().contains("AR_CONTROL=BLOCKED"));
        assertEquals("OPEN", currentPeriodStatus());
    }

    @Test
    void closingChecksSourceReceiptsAndWatermarksEvenWithoutAFinanceInbox() {
        LocalDate cutoff = MONTH.atEndOfMonth();
        String date = cutoff.toString();
        var missing = trade(cutoff, 1, 1, "RECEIPT:12/34", "a");
        var complete = trade(cutoff, 1, 0, null, "b");
        var changed = trade(cutoff, 2, 0, null, "c");
        when(procurement.closingStockActions(tenant, tenant, ENTITY, null, date)).thenReturn(R.ok(missing));
        var preview = control(closingService.reconciliation(tenant, MONTH.toString()), "INVENTORY_GL");
        assertEquals("0.00", preview.getDifference());
        assertEquals("BLOCKED", preview.getStatus());
        assertTrue(preview.getDetail().contains("采购源单动作=1，待回执=1，首条=RECEIPT:12/34"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM fin_inbox_event WHERE tenant_id=?", Integer.class, tenant));
        var command = closeCommand(MONTH);
        var blocked = closingService.close(tenant, command);
        assertEquals("BLOCKED", blocked.getStatus());
        assertEquals("OPEN", currentPeriodStatus());
        assertNull(blocked.getReconciliationSnapshot());

        when(procurement.closingStockActions(tenant, tenant, ENTITY, null, date)).thenReturn(R.ok(complete));
        when(sales.closingStockActions(tenant, tenant, ENTITY, null, date)).thenReturn(R.ok(trade(cutoff.plusDays(1), 1, 0, null, "d")));
        assertTrue(closingService.close(tenant, command).getCheckResult().contains("销售来源范围或统计无法核实"));
        when(sales.closingStockActions(tenant, tenant, ENTITY, null, date)).thenReturn(R.ok(complete), R.ok(changed));
        assertTrue(closingService.close(tenant, command).getCheckResult().contains("关账前购销来源范围或水位变化"));
        assertEquals("OPEN", currentPeriodStatus());

        when(sales.closingStockActions(tenant, tenant, ENTITY, null, date)).thenReturn(R.ok(changed));
        var closed = closingService.close(tenant, command);
        assertEquals("CLOSED", closed.getStatus());
        assertEquals(blocked.getId(), closed.getId());
        assertTrue(control(closed.getReconciliationSnapshot(), "INVENTORY_GL").getDetail().contains(changed.progress().watermark()));
    }

    private StockClosingContracts.Summary trade(LocalDate cutoff, long actions, long pending, String source, String hash) {
        return new StockClosingContracts.Summary(tenant, ENTITY, null, cutoff,
                new StockClosingContracts.Progress(actions, pending, source, hash.repeat(64)));
    }

    @Test
    void closingRequiresInventoryReceiptsToFinishEvenWhenBalancesMatch() {
        LocalDate cutoff = MONTH.atEndOfMonth();
        String receipt = "ERP-B12-RECEIPT";
        String purchaseReturn = "ERP-B12-RETURN";
        long receiptInbox = recordStockInbox(receipt, "PROCUREMENT", "RECEIPT_AVAILABLE", ENTITY, cutoff);
        recordReturnInbox(purchaseReturn, cutoff);
        recordStockInbox("ERP-B12-OTHER-ENTITY", "PROCUREMENT", "RELEASE", "OTHER-LEGAL", cutoff);
        recordStockInbox("ERP-B12-QC-PENDING", "PROCUREMENT", "RECEIPT_PENDING", ENTITY, cutoff);
        long future = recordStockInbox("ERP-B12-NEXT-PERIOD", "PROCUREMENT", "RECEIPT_AVAILABLE", ENTITY, cutoff.plusDays(1));
        jdbc.update("UPDATE fin_inbox_event SET status='FAILED', ledger_id=? WHERE id=?", tenant + 1, future);
        jdbc.update("""
                INSERT INTO fin_posting_exception (tenant_id, ledger_id, inbox_event_id, source_domain,
                    source_action_id, posting_type, status)
                VALUES (?, ?, ?, 'PROCUREMENT', 'ERP-B12-NEXT-PERIOD', 'GOODS_RECEIPT_ACCRUAL', 'PENDING')
                """, tenant, tenant + 1, future);

        var command = closeCommand(MONTH);
        var preview = control(closingService.reconciliation(tenant, MONTH.toString()), "INVENTORY_GL");
        assertEquals("0.00", preview.getDifference());
        assertEquals("BLOCKED", preview.getStatus());
        assertTrue(preview.getDetail().contains("待过账=2，首条收件 ID=" + receiptInbox));
        var blocked = closingService.close(tenant, command);
        assertEquals("BLOCKED", blocked.getStatus());
        assertTrue(blocked.getCheckResult().contains("INVENTORY_GL=BLOCKED"));
        assertEquals("OPEN", currentPeriodStatus());
        assertNull(blocked.getReconciliationSnapshot());

        postAccrual(MONTH, receipt, false, "100.00", "100.00");
        postAccrual(MONTH, purchaseReturn, true, "100.00", "100.00");
        var closed = closingService.close(tenant, command);
        assertEquals("CLOSED", closed.getStatus());
        assertEquals(blocked.getId(), closed.getId());
        assertEquals("OK", control(closed.getReconciliationSnapshot(), "INVENTORY_GL").getStatus());
        var replay = closingService.close(tenant, command);
        assertEquals(closed.getReconciliationSnapshot(), replay.getReconciliationSnapshot());
        assertEquals(closingService.closingStatus(tenant, MONTH.toString()).getBatch(), replay);
    }

    @Test
    void unbilledReceiptsCarryThroughCloseAndClearOnTheMatchingAndReturnDates() {
        YearMonth next = MONTH.plusMonths(1);
        String receipt = "ERP-B12-GRNI-RECEIPT";
        recordStockInbox(receipt, "PROCUREMENT", "RELEASE", ENTITY, MONTH.atDay(5));
        postAccrual(MONTH, receipt, false, "600.00", "600.00");
        inventoryValue(MONTH, "600.00");
        inventoryValue(next, "500.00");
        inventoryValue(next.plusMonths(1), "500.00");

        String returned = "ERP-B12-GRNI-RETURN";
        recordReturnInbox(returned, next.atDay(5));
        postAccrual(next, returned, true, "100.00", "100.00");
        String matched = "ERP-B12-GRNI-INVOICE";
        var request = postingRequest(next.atDay(5), matched, "SUPPLIER_INVOICE", "2202.01", "2202", "500.00");
        request.setSourceDomain("SUPPLIER_INVOICE");
        long invoiceVoucher = post(request);
        long invoice = tenant + 31;
        jdbc.update("""
                INSERT INTO fin_supplier_invoice (id, tenant_id, ledger_id, legal_entity_code, invoice_no, supplier_id,
                    po_id, currency_code, invoice_date, total_amount, request_id, source_action_id, voucher_id)
                VALUES (?, ?, ?, ?, ?, 1, 1, 'CNY', ?, 500.00, ?, ?, ?)
                """, invoice, tenant, tenant + 1, ENTITY, matched, next.atDay(5), matched, matched, invoiceVoucher);
        jdbc.update("""
                INSERT INTO fin_invoice_allocation (tenant_id, invoice_id, invoice_line_id, po_line_id, quantity, amount)
                VALUES (?, ?, 1, 1, 5.0, 500.00)
                """, tenant, invoice);

        var command = closeCommand(MONTH);
        var closed = closingService.close(tenant, command);
        assertEquals("CLOSED", closed.getStatus(), closed.getCheckResult());
        assertAccrual(closed.getReconciliationSnapshot(), "600.00", "600.00", "OK");
        assertAccrual(closingService.reconciliation(tenant, next.toString()), "0.00", "0.00", "OK");

        LedgerDtos.ReverseRequest reversal = new LedgerDtos.ReverseRequest();
        reversal.setActionId("ERP-B12-GRNI-INVOICE-REVERSE");
        reversal.setReason("隔离夹具在后续会计期间冲销账单");
        assertNotNull(postingTransaction.execute(status -> postingService.reverse(tenant, invoiceVoucher, reversal)));
        assertAccrual(closingService.reconciliation(tenant, MONTH.toString()), "600.00", "600.00", "OK");
        assertAccrual(closingService.reconciliation(tenant, next.toString()), "0.00", "0.00", "OK");
        assertAccrual(closingService.reconciliation(tenant, next.plusMonths(1).toString()), "500.00", "500.00", "OK");
        assertEquals(closed.getReconciliationSnapshot(), closingService.close(tenant, command).getReconciliationSnapshot());
    }

    @Test
    void equalAccrualTotalsCannotHideOppositeDocumentDifferences() {
        inventoryValue(MONTH, "300.00");
        for (String action : List.of("ERP-B12-GRNI-DIFF-A", "ERP-B12-GRNI-DIFF-B")) {
            recordStockInbox(action, "PROCUREMENT", "RECEIPT_AVAILABLE", ENTITY, MONTH.atDay(5));
        }
        postAccrual(MONTH, "ERP-B12-GRNI-DIFF-A", false, "100.00", "80.00");
        postAccrual(MONTH, "ERP-B12-GRNI-DIFF-B", false, "200.00", "220.00");
        var preview = closingService.reconciliation(tenant, MONTH.toString());
        assertAccrual(preview, "300.00", "300.00", "DIFFERENCE");
        assertTrue(control(preview, "RECEIPT_ACCRUAL").getDetail().contains("与暂估明细金额不符"));
        var blocked = closingService.close(tenant, closeCommand(MONTH));
        assertEquals("BLOCKED", blocked.getStatus());
        assertTrue(blocked.getCheckResult().contains("RECEIPT_ACCRUAL=DIFFERENCE"));
        assertEquals("OPEN", currentPeriodStatus());
        assertNull(blocked.getClosingVoucherId());
    }

    @Test
    void openingAccrualWithoutReceivedUnbilledDetailBlocksClose() {
        post(MONTH, "ERP-B12-GRNI-OPENING", "OPENING_BALANCE", "4001", "2202.01", "100.00");

        var preview = closingService.reconciliation(tenant, MONTH.toString());
        assertAccrual(preview, "100.00", "0.00", "BLOCKED");
        assertTrue(control(preview, "RECEIPT_ACCRUAL").getDetail().contains("缺少可追溯的暂估明细"));
        var blocked = closingService.close(tenant, closeCommand(MONTH));
        assertEquals("BLOCKED", blocked.getStatus());
        assertTrue(blocked.getCheckResult().contains("RECEIPT_ACCRUAL=BLOCKED"));
        assertEquals("OPEN", currentPeriodStatus());
    }

    @Test
    void closingRechecksInventoryReceiptsBeforeWritingTheSnapshot() {
        LocalDate cutoff = MONTH.atEndOfMonth();
        AtomicInteger reads = new AtomicInteger();
        when(manufacturing.wipSummary(tenant, tenant, MONTH.toString(), ENTITY, cutoff.toString())).thenAnswer(call -> {
            if (reads.incrementAndGet() == 2) {
                recordStockInbox("ERP-B12-LATE-RECEIPT", "PROCUREMENT", "RELEASE", ENTITY, cutoff);
            }
            return R.ok(wip(MONTH, ENTITY, "0.00", "0.00", "0.00", 0, 0, "a"));
        });

        var blocked = closingService.close(tenant, closeCommand(MONTH));
        assertEquals(2, reads.get());
        assertEquals("BLOCKED", blocked.getStatus());
        assertTrue(blocked.getCheckResult().contains("关账核对后发现库存已登记待过账=1"));
        assertEquals("OPEN", currentPeriodStatus());
        assertNull(blocked.getClosingVoucherId());
        assertNull(blocked.getReconciliationSnapshot());
    }

    @Test
    void wipRequiresScopedWatermarkAndNoPendingFactsEvenWhenAmountsMatch() {
        post(MONTH, "ERP-FIX-R08-WIP-GL", "MANUAL", "5001", "4103", "40.00");
        var matching = wip(MONTH, ENTITY, "100.00", "60.00", "40.00", 0, 0, "a");
        var otherLegalEntity = wip(MONTH, "OTHER-LEGAL", "100.00", "60.00", "40.00", 0, 0, "a");
        var pending = wip(MONTH, ENTITY, "100.00", "60.00", "40.00", 1, 0, "b");
        var incomplete = wip(MONTH, ENTITY, "100.00", "60.00", "40.00", 0, 1, "c");
        var newWatermark = wip(MONTH, ENTITY, "100.00", "60.00", "40.00", 0, 0, "d");
        String period = MONTH.toString();
        String cutoff = MONTH.atEndOfMonth().toString();
        var command = closeCommand(MONTH);
        command.setBatchKey("ERP-FIX-R08-CLOSE");

        recordInFlight("ERP-FIX-R08-OTHER-INBOX", "OTHER-LEGAL");
        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.ok(matching));
        var balanced = control(closingService.reconciliation(tenant, period), "WIP_CONTROL");
        assertEquals("OK", balanced.getStatus());
        assertEquals("40.00", balanced.getGlAmount());
        assertEquals("40.00", balanced.getSubledgerAmount());
        assertTrue(balanced.getDetail().contains("已登记待过账=0"));

        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.ok(otherLegalEntity));
        assertTrue(control(closingService.reconciliation(tenant, period), "WIP_CONTROL").getDetail()
                .contains("范围无法核实"));
        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.fail(503, "夹具不可用"));
        assertTrue(control(closingService.reconciliation(tenant, period), "WIP_CONTROL").getDetail()
                .contains("在制服务不可用"));
        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.ok(incomplete));
        assertTrue(closingService.close(tenant, command).getCheckResult().contains("来源缺口=1"));

        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.ok(pending));
        var blocked = control(closingService.reconciliation(tenant, period), "WIP_CONTROL");
        assertEquals("0.00", blocked.getDifference());
        assertEquals("BLOCKED", blocked.getStatus());
        var rejected = closingService.close(tenant, command);
        assertEquals("BLOCKED", rejected.getStatus());
        assertTrue(rejected.getCheckResult().contains("待计=1"));
        assertNull(rejected.getReconciliationSnapshot());
        assertEquals("OPEN", currentPeriodStatus());

        recordInFlight("ERP-FIX-R08-LOCAL-INBOX", ENTITY);
        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.ok(matching));
        assertTrue(closingService.close(tenant, command).getCheckResult().contains("已登记待过账=1"));
        assertEquals("OPEN", currentPeriodStatus());
        jdbc.update("UPDATE fin_inbox_event SET status='POSTED' WHERE tenant_id=? AND event_id='ERP-FIX-R08-LOCAL-INBOX'",
                tenant);

        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff))
                .thenReturn(R.ok(matching), R.ok(newWatermark));
        assertTrue(closingService.close(tenant, command).getCheckResult().contains("关账前在制范围、事实或在途状态变化"));
        assertEquals("OPEN", currentPeriodStatus());

        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.ok(matching));
        var accepted = closingService.close(tenant, command);
        assertEquals("CLOSED", accepted.getStatus());
        assertEquals("CLOSED", currentPeriodStatus());
        assertTrue(accepted.getWipSnapshot().contains(matching.getWatermark()));
        assertEquals(matching.getWatermark(), jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(wip_snapshot,'$.watermark')) FROM fin_closing_batch
                WHERE tenant_id=? AND batch_key='ERP-FIX-R08-CLOSE' AND status='CLOSED'
                """, String.class, tenant));
        assertEquals(ENTITY, jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(wip_snapshot,'$.legalEntityCode')) FROM fin_closing_batch
                WHERE tenant_id=? AND batch_key='ERP-FIX-R08-CLOSE' AND status='CLOSED'
                """, String.class, tenant));
        var snapshot = accepted.getReconciliationSnapshot();
        assertNotNull(snapshot);
        assertEquals(period, snapshot.getPeriodCode());
        assertEquals(accepted.getWatermark(), snapshot.getWatermark());
        assertTrue(snapshot.isBalanced());
        assertEquals(List.of("AR_CONTROL", "AP_CONTROL", "RECEIPT_ACCRUAL", "BANK_RECONCILIATION", "INVENTORY_GL", "WIP_CONTROL"),
                snapshot.getItems().stream().map(OpeningClosingDtos.ReconciliationItem::getName).toList());
        assertTrue(snapshot.getItems().stream().allMatch(item -> "OK".equals(item.getStatus())));
        assertEquals("40.00", control(snapshot, "WIP_CONTROL").getSubledgerAmount());

        when(manufacturing.wipSummary(tenant, tenant, period, ENTITY, cutoff)).thenReturn(R.ok(pending));
        var current = closingService.reconciliation(tenant, period);
        assertFalse(current.isBalanced());
        assertEquals("BLOCKED", control(current, "WIP_CONTROL").getStatus());
        assertEquals(snapshot, closingService.closingStatus(tenant, period).getBatch().getReconciliationSnapshot());
        assertEquals(snapshot, closingService.close(tenant, command).getReconciliationSnapshot());
    }

    private void inventoryValue(YearMonth period, String amount) {
        String cutoff = period.atEndOfMonth().toString();
        InventoryInternalClient.ValuationView valuation = new InventoryInternalClient.ValuationView();
        valuation.setWarehouseCode(WAREHOUSE);
        valuation.setLegalEntityCode(ENTITY);
        valuation.setAsOfDate(cutoff);
        valuation.setEffectiveAsOfDate(cutoff);
        valuation.setValuationComplete(true);
        valuation.setTotalValue(amount);
        when(inventory.valuation(tenant, tenant, WAREHOUSE, cutoff)).thenReturn(R.ok(valuation));
    }

    private ManufacturingInternalClient.WipSummaryView wip(YearMonth month, String entity, String collected,
                                                           String allocated, String ending, int pending, int gaps,
                                                           String watermarkDigit) {
        var result = new ManufacturingInternalClient.WipSummaryView();
        result.setTenantId(tenant);
        result.setScope("LEGAL_ENTITY");
        result.setLegalEntityCode(entity);
        result.setPeriod(month.toString());
        result.setAsOfDate(month.atEndOfMonth().toString());
        result.setBasis("business-date-v1");
        result.setWatermark(watermarkDigit.repeat(64));
        result.setTotalCollectedCost(collected);
        result.setTotalAllocatedCost(allocated);
        result.setTotalEndingWip(ending);
        result.setPendingCostCount(pending);
        result.setSourceGapCount(gaps);
        return result;
    }

    private void recordInFlight(String event, String entity) {
        recordStockInbox(event, "MANUFACTURING", "FG_RECEIPT", entity, MONTH.atDay(20));
    }

    private long recordStockInbox(String event, String source, String movement, String entity, LocalDate date) {
        jdbc.update("""
                INSERT INTO fin_inbox_event
                    (tenant_id,consumer_name,event_id,event_type,source_key,payload_sha256,event_payload,status)
                VALUES (?, 'finance-stock-movement', ?, 'inventory.stock-movement.confirmed.v1', ?, REPEAT('0',64),
                    JSON_OBJECT('tenantId',?,'eventId',?,'sourceActionId',?,'sourceDomain',?,
                                'movementType',?,'businessDate',?,'legalEntityCode',?,'currencyCode','CNY'),
                    'RECEIVED')
                """, tenant, event, event, Long.toString(tenant), event, event, source, movement, date.toString(), entity);
        return jdbc.queryForObject("SELECT id FROM fin_inbox_event WHERE tenant_id=? AND event_id=?", Long.class, tenant, event);
    }

    private void recordReturnInbox(String event, LocalDate date) {
        jdbc.update("""
                INSERT INTO fin_inbox_event
                    (tenant_id,consumer_name,event_id,event_type,source_key,payload_sha256,event_payload,status)
                VALUES (?, 'finance-supplier-return', ?, 'inventory.supplier-return.confirmed.v1', ?, REPEAT('0',64),
                    JSON_OBJECT('tenantId',?,'eventId',?,'eventType','inventory.supplier-return.confirmed.v1',
                        'payload', JSON_OBJECT('requestId',?,'businessDate',?,'legalEntityCode',?,'currencyCode','CNY')),
                    'RECEIVED')
                """, tenant, event, event, Long.toString(tenant), event, event, date.toString(), ENTITY);
    }

    private void postAccrual(YearMonth period, String action, boolean returned, String voucherAmount, String stockAmount) {
        var request = postingRequest(period.atDay(5), action, returned ? "PURCHASE_RETURN" : "GOODS_RECEIPT_ACCRUAL",
                returned ? "2202.01" : "1405", returned ? "1405" : "2202.01", voucherAmount);
        request.setSourceDomain(returned ? "PROCUREMENT_RETURN" : "PROCUREMENT");
        long voucher = post(request);
        assertEquals(1, jdbc.update("""
                UPDATE fin_inbox_event SET status='POSTED', ledger_id=?, voucher_id=?, event_payload=JSON_SET(event_payload, ?, ?)
                WHERE tenant_id=? AND event_id=?
                """, tenant + 1, voucher, returned ? "$.payload.value" : "$.value", stockAmount, tenant, action));
    }

    private static void assertAccrual(OpeningClosingDtos.ReconciliationView view, String gl, String detail, String status) {
        var accrual = control(view, "RECEIPT_ACCRUAL");
        assertEquals(gl, accrual.getGlAmount());
        assertEquals(detail, accrual.getSubledgerAmount());
        assertEquals(status, accrual.getStatus(), accrual.getDetail());
    }

    private void assertControlBalances(YearMonth period, String ar, String ap) {
        var reconciliation = closingService.reconciliation(tenant, period.toString());
        var receivable = control(reconciliation, "AR_CONTROL");
        var payable = control(reconciliation, "AP_CONTROL");
        assertEquals(ar, receivable.getGlAmount());
        assertEquals(ar, receivable.getSubledgerAmount());
        assertEquals(ap, payable.getGlAmount());
        assertEquals(ap, payable.getSubledgerAmount());
        assertEquals("OK", receivable.getStatus());
        assertEquals("OK", payable.getStatus());
        assertTrue(reconciliation.isBalanced());
    }

    private static OpeningClosingDtos.ReconciliationItem control(
            OpeningClosingDtos.ReconciliationView view, String name) {
        return view.getItems().stream().filter(item -> name.equals(item.getName())).findFirst().orElseThrow();
    }

    private void seedLedger(long ledgerId) {
        jdbc.update("""
                INSERT INTO fin_ledger (id, tenant_id, ledger_code, ledger_name, legal_entity_code, base_currency)
                VALUES (?, ?, ?, 'ERP 测试账簿', ?, 'CNY')
                """, ledgerId, tenant, LEDGER, ENTITY);
        for (YearMonth period : List.of(MONTH, MONTH.plusMonths(1), MONTH.plusMonths(2))) {
            jdbc.update("""
                    INSERT INTO fin_period (tenant_id, ledger_id, period_code, start_date, end_date)
                    VALUES (?, ?, ?, ?, ?)
                    """, tenant, ledgerId, period.toString(), period.atDay(1), period.atEndOfMonth());
        }
        jdbc.update("""
                INSERT INTO fin_account (tenant_id, ledger_id, account_code, account_name, account_type)
                SELECT ?, ?, account_code, account_name, account_type
                FROM fin_account WHERE tenant_id = 1
                  AND account_code IN ('1002', '1122', '1405', '2202', '2202.01', '2211', '4001', '4103',
                                       '5001', '5101', '6001', '6401', '6603', '6711')
                  AND ledger_id = (SELECT id FROM fin_ledger WHERE tenant_id = 1 AND ledger_code = 'LEDGER-PILOT-01')
                """, tenant, ledgerId);
        jdbc.update("""
                INSERT INTO fin_rule_version (tenant_id, ledger_id, rule_code, version_no, effective_from)
                VALUES (?, ?, 'POSTING-RULES-v1', 1, ?)
                """, tenant, ledgerId, MONTH.atDay(1));
    }

    private String currentPeriodStatus() {
        return jdbc.queryForObject("SELECT status FROM fin_period WHERE tenant_id = ? AND period_code = ?",
                String.class, tenant, MONTH.toString());
    }

    private static OpeningClosingDtos.ClosingCmd closeCommand(YearMonth period) {
        OpeningClosingDtos.ClosingCmd command = new OpeningClosingDtos.ClosingCmd();
        command.setPeriodCode(period.toString());
        command.setBatchKey("ERP-FIX-R03-CLOSE");
        return command;
    }

    private static LedgerDtos.PostingRequest posting(String actionId) {
        return postingRequest(MONTH.atDay(5), actionId, "MANUAL", "1002", "6001", "50.00");
    }

    private long post(YearMonth period, String actionId, String postingType, String debit, String credit, String sum) {
        return post(postingRequest(period.atDay(5), actionId, postingType, debit, credit, sum));
    }

    private long post(LedgerDtos.PostingRequest request) {
        var voucher = postingTransaction.execute(status -> postingService.post(tenant, request));
        assertNotNull(voucher);
        return voucher.getId();
    }

    private static LedgerDtos.PostingRequest postingRequest(LocalDate date, String actionId, String postingType,
                                                            String debitAccount, String creditAccount, String sum) {
        LedgerDtos.PostingLine debit = new LedgerDtos.PostingLine();
        debit.setAccountCode(debitAccount);
        debit.setDebit(new BigDecimal(sum));
        debit.setSourceDocumentId(actionId);
        LedgerDtos.PostingLine credit = new LedgerDtos.PostingLine();
        credit.setAccountCode(creditAccount);
        credit.setCredit(new BigDecimal(sum));
        credit.setSourceDocumentId(actionId);
        LedgerDtos.PostingRequest request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(LEDGER);
        request.setLegalEntityCode(ENTITY);
        request.setSourceDomain("ERP_REPAIR_FIXTURE");
        request.setSourceActionId(actionId);
        request.setPostingType(postingType);
        request.setBusinessDate(date);
        request.setCurrencyCode("CNY");
        request.setLines(List.of(debit, credit));
        return request;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(12, TimeUnit.SECONDS), "等待隔离并发检查点超时");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
