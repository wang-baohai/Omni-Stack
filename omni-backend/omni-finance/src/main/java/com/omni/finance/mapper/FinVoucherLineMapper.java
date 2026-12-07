package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.finance.dto.OpeningClosingDtos;
import com.omni.finance.entity.FinVoucherLine;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 凭证分录 Mapper。 */
public interface FinVoucherLineMapper extends BaseMapper<FinVoucherLine> {

    /** 单一账簿截至会计期末的已入账分录。 */
    String STATEMENT_LINES = """
            FROM fin_voucher v
            JOIN fin_voucher_line l ON l.tenant_id = v.tenant_id AND l.voucher_id = v.id AND l.deleted = 0
            WHERE v.tenant_id = #{tenantId} AND v.ledger_id = #{ledgerId} AND v.currency_code = #{currency}
              AND v.period_code <= #{periodCode} AND v.voucher_date <= #{periodEnd}
              AND v.status IN ('POSTED', 'REVERSED') AND v.deleted = 0
            """;

    /** 本期经营分录。期初和损益结转的冲销继承原来源域。 */
    String PERIOD_ACTIVITY = """
            v.period_code = #{periodCode} AND v.voucher_date >= #{periodStart}
            AND v.source_domain NOT IN ('OPENING', 'PERIOD_CLOSE')
            AND v.posting_type NOT IN ('OPENING_BALANCE', 'PERIOD_CLOSE')
            """;

    /** 查询同一总账范围内的期末余额和本期活动。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT l.account_code, SUM(l.debit_amount) AS debit_through, SUM(l.credit_amount) AS credit_through,
              SUM(CASE WHEN
            """ + PERIOD_ACTIVITY + """
                THEN l.debit_amount ELSE 0.00 END) AS debit_activity,
              SUM(CASE WHEN
            """ + PERIOD_ACTIVITY + """
                THEN l.credit_amount ELSE 0.00 END) AS credit_activity
            """ + STATEMENT_LINES + "GROUP BY l.account_code ORDER BY l.account_code")
    List<StatementBalance> statementBalances(
            @Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId, @Param("currency") String currency,
            @Param("periodCode") String periodCode, @Param("periodStart") LocalDate periodStart,
            @Param("periodEnd") LocalDate periodEnd);

    /** 按相同报表口径分页读取原凭证分录和业务来源。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT v.id AS voucher_id, v.voucher_no, v.voucher_date, v.posting_type, v.source_domain,
                   v.source_action_id, l.source_document_id, l.source_line_id,
                   l.debit_amount AS debit, l.credit_amount AS credit
            """ + STATEMENT_LINES + """
              AND l.account_code = #{accountCode}
              AND (#{incomeOnly} = FALSE OR (
            """ + PERIOD_ACTIVITY + ")) ORDER BY v.voucher_date, v.id, l.line_no")
    Page<OpeningClosingDtos.DrillLine> statementEntries(
            Page<OpeningClosingDtos.DrillLine> page, @Param("tenantId") Long tenantId,
            @Param("ledgerId") Long ledgerId, @Param("currency") String currency, @Param("periodCode") String periodCode,
            @Param("periodStart") LocalDate periodStart, @Param("periodEnd") LocalDate periodEnd,
            @Param("accountCode") String accountCode, @Param("incomeOnly") boolean incomeOnly);

    /** 科目期末及本期经营的借贷发生额。 */
    record StatementBalance(String accountCode, BigDecimal debitThrough, BigDecimal creditThrough,
                            BigDecimal debitActivity, BigDecimal creditActivity) {
    }
}
