package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/** 制造工序过账在指定账簿的生效规则。 */
@Mapper
public interface FinManufacturingOperationRuleMapper {

    /** 查找租户和账簿范围内适用于业务发生日的规则。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT v.version_no, r.wip_account_code, r.absorption_account_code, r.approval_ref
            FROM fin_rule_version v
            JOIN fin_manufacturing_operation_rule r ON r.rule_version_id = v.id
            WHERE v.tenant_id = #{tenantId} AND v.ledger_id = #{ledgerId}
              AND v.rule_code = 'MFG-OPERATION-COST-v1' AND v.status = 'ACTIVE' AND v.deleted = 0
              AND v.effective_from <= #{businessDate}
            ORDER BY v.effective_from DESC, v.version_no DESC
            LIMIT 1
            """)
    Rule applicable(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                    @Param("businessDate") LocalDate businessDate);

    /** 已生效的在制与费用吸收科目。 */
    @Data
    class Rule {
        private Integer versionNo;
        private String wipAccountCode;
        private String absorptionAccountCode;
        private String approvalRef;
    }
}
