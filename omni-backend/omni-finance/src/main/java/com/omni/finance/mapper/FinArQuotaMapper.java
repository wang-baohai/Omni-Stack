package com.omni.finance.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

/** 应收开票额度 Mapper。 */
public interface FinArQuotaMapper {

    /** 幂等建立额度行。 */
    @Insert("INSERT IGNORE INTO fin_ar_quota (tenant_id, ledger_id, order_line_id, invoiced_qty, version, deleted) "
            + "VALUES (#{tenantId}, #{ledgerId}, #{orderLineId}, 0, 0, 0)")
    int insertIgnore(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                     @Param("orderLineId") Long orderLineId);

    /** 锁定额度行。 */
    @Select("SELECT invoiced_qty FROM fin_ar_quota WHERE tenant_id = #{tenantId} "
            + "AND ledger_id = #{ledgerId} AND order_line_id = #{orderLineId} FOR UPDATE")
    BigDecimal selectInvoicedForUpdate(@Param("tenantId") Long tenantId,
                                       @Param("ledgerId") Long ledgerId,
                                       @Param("orderLineId") Long orderLineId);

    /** 累加已开票数量。 */
    @Update("UPDATE fin_ar_quota SET invoiced_qty = invoiced_qty + #{qty}, version = version + 1 "
            + "WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND order_line_id = #{orderLineId}")
    int addInvoiced(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                    @Param("orderLineId") Long orderLineId, @Param("qty") BigDecimal qty);
}
