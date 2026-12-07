package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinMatchQuota;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 匹配额度 Mapper。 */
public interface FinMatchQuotaMapper extends BaseMapper<FinMatchQuota> {

    /**
     * 幂等建立采购行额度行。
     *
     * @param tenantId 租户 ID
     * @param ledgerId 账簿 ID
     * @param poLineId 采购订单行 ID
     * @return 影响行数
     */
    @Insert("INSERT IGNORE INTO fin_match_quota "
            + "(tenant_id, ledger_id, po_line_id, matched_qty, matched_amount, version, deleted) "
            + "VALUES (#{tenantId}, #{ledgerId}, #{poLineId}, 0, 0, 0, 0)")
    int insertIgnore(@Param("tenantId") Long tenantId,
                     @Param("ledgerId") Long ledgerId,
                     @Param("poLineId") Long poLineId);

    /**
     * 锁定采购行匹配额度。
     *
     * @param tenantId 租户 ID
     * @param ledgerId 账簿 ID
     * @param poLineId 采购订单行 ID
     * @return 额度行
     */
    @Select("SELECT * FROM fin_match_quota WHERE tenant_id = #{tenantId} "
            + "AND ledger_id = #{ledgerId} AND po_line_id = #{poLineId} FOR UPDATE")
    FinMatchQuota selectForUpdate(@Param("tenantId") Long tenantId,
                                  @Param("ledgerId") Long ledgerId,
                                  @Param("poLineId") Long poLineId);
}
