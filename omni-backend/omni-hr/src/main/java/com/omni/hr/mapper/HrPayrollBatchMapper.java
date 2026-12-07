package com.omni.hr.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.hr.entity.HrPayrollBatch;
import org.apache.ibatis.annotations.Mapper;

/** {@link HrPayrollBatch} 数据访问。 */
@Mapper
public interface HrPayrollBatchMapper extends BaseMapper<HrPayrollBatch> {

    /**
     * 锁定租户内批次，串行化批准及交接状态写入。
     *
     * @param tenantId 租户
     * @param id 批次 ID
     * @return 批次或空值
     */
    default HrPayrollBatch lock(Long tenantId, Long id) {
        return selectOne(new LambdaQueryWrapper<HrPayrollBatch>()
                .eq(HrPayrollBatch::getTenantId, tenantId).eq(HrPayrollBatch::getId, id)
                .last("FOR UPDATE"));
    }
}
