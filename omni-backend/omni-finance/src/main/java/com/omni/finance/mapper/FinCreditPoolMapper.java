package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinCreditPool;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 信控资金池 Mapper。
 *
 * @author Omni-Stack Team
 */
public interface FinCreditPoolMapper extends BaseMapper<FinCreditPool> {

    /**
     * 跨租户扫描全部启用且未删除的资金池（仅限 XXL-JOB 对账巡检线程使用）。
     *
     * @return 启用资金池列表
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true")
    @Select("SELECT * FROM fin_credit_pool WHERE deleted = 0 AND status = 1 ORDER BY tenant_id ASC, id ASC")
    List<FinCreditPool> selectAllActivePoolsAcrossTenants();

    /**
     * 跨租户扫描临时额度已到期的启用资金池（仅限 XXL-JOB 到期回收线程使用）。
     *
     * @param now 当前时间
     * @return 到期资金池列表
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true")
    @Select("SELECT * FROM fin_credit_pool WHERE deleted = 0 AND status = 1 AND temp_limit > 0 "
            + "AND temp_limit_expire_time IS NOT NULL AND temp_limit_expire_time <= #{now} "
            + "ORDER BY tenant_id ASC, id ASC")
    List<FinCreditPool> selectExpiredTempLimitPoolsAcrossTenants(@Param("now") LocalDateTime now);
}
