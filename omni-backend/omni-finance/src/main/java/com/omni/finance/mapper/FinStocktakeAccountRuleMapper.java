package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/** 盘点专用科目规则从同一账簿的有效版本读取。 */
@Mapper
public interface FinStocktakeAccountRuleMapper {

    /** 选择发生日已启用且完成映射的盘点第一阶段版本。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT v.version_no, a.inventory_account_code, a.pending_account_code, a.approval_ref
              FROM fin_rule_version v
              JOIN fin_stocktake_account_rule a ON a.rule_version_id = v.id
             WHERE v.tenant_id = #{tenantId} AND v.ledger_id = #{ledgerId} AND v.rule_code = #{ruleCode}
               AND v.status = 'ACTIVE' AND v.deleted = 0 AND v.effective_from <= #{businessDate}
             ORDER BY v.effective_from DESC, v.version_no DESC
             LIMIT 1
            """)
    AccountRule effective(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                          @Param("ruleCode") String ruleCode, @Param("businessDate") LocalDate businessDate);

    /** 待处理规则映射与有效版本。 */
    @Data
    class AccountRule {
        private int versionNo;
        private String inventoryAccountCode;
        private String pendingAccountCode;
        private String approvalRef;
    }
}
