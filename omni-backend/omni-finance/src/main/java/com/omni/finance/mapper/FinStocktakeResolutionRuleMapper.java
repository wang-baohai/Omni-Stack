package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/** 盘点处置原因及唯一生效的规则版本。 */
@Mapper
public interface FinStocktakeResolutionRuleMapper {

    /** 只从同一账簿最新的适用版本中读取对应方向的规则。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT v.version_no, r.reason_code, r.reason_name, r.offset_account_code, r.approval_ref
            FROM fin_rule_version v
            JOIN fin_stocktake_resolution_rule r ON r.rule_version_id = v.id
            WHERE v.id = (
                SELECT current_rule.id FROM fin_rule_version current_rule
                WHERE current_rule.tenant_id = #{tenantId} AND current_rule.ledger_id = #{ledgerId}
                  AND current_rule.rule_code = 'STOCKTAKE-RESOLUTION-v1' AND current_rule.status = 'ACTIVE'
                  AND current_rule.deleted = 0 AND current_rule.effective_from <= #{postingDate}
                ORDER BY current_rule.effective_from DESC, current_rule.version_no DESC LIMIT 1
            )
              AND r.direction = #{direction}
            ORDER BY r.reason_code
            """)
    List<Rule> applicable(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                          @Param("direction") String direction, @Param("postingDate") LocalDate postingDate);

    /** 受控规则的审批依据和去向科目。 */
    @Data
    class Rule {
        private Integer versionNo;
        private String reasonCode;
        private String reasonName;
        private String offsetAccountCode;
        private String approvalRef;
    }
}
