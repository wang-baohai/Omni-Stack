package com.omni.finance.service.impl;

import com.omni.finance.dto.BankDtos;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class BankStatementCsvTest {

    @Test
    void readsLegacyHeaderAndPreservesTheExistingAmountScale() {
        BankDtos.ImportCmd input = new BankDtos.ImportCmd();
        input.setAccountCode("1002");
        input.setLegalEntityCode("LE-PILOT-01");
        input.setCsv("""
                externalKey,direction,amount,currency,txnDate,counterparty,legalEntityCode
                externalKey-LEGACY,OUT,10.005,CNY,2026-09-03,"试点,供应商",
                """);

        BankStatementCsv.Statement statement = BankStatementCsv.read(input, "CNY", null);

        assertThat(statement.rows()).containsExactly(new BankStatementCsv.Row(2, "externalKey-LEGACY", "OUT",
                new BigDecimal("10.01"), "CNY", LocalDate.of(2026, 9, 3), "试点,供应商"));
        assertThat(statement.opening()).isNull();
        assertThat(statement.closing()).isNull();
    }
}
