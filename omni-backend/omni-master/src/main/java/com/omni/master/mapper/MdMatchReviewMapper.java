package com.omni.master.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.master.entity.MdMatchReview;
import org.apache.ibatis.annotations.Select;

/**
 * 映射复核 Mapper。
 *
 * @author Omni-Stack Team
 */
public interface MdMatchReviewMapper extends BaseMapper<MdMatchReview> {

    /**
     * 跨租户统计待人工复核的映射记录总数（供 Prometheus Gauge 抓取线程调用）。
     *
     * @return 待复核总数
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true")
    @Select("SELECT COUNT(1) FROM md_match_review WHERE status = 'PENDING' AND deleted = 0")
    long countAllPendingReviewsAcrossTenants();
}
