package com.omni.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.booking.entity.BkgSegment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

/** 订舱航段表 Mapper（含无转有 120% 实时 SQL 聚合查询）。 */
@Mapper
public interface BkgSegmentMapper extends BaseMapper<BkgSegment> {

    /**
     * 实时聚合查询指定父航段下所有未删除 SS 子航段的已分配重量与体积（用于无转有 120% 精准判额）。
     */
    @Select("""
            SELECT
              COALESCE(SUM(cfm_weight), 0.000) AS usedWeight,
              COALESCE(SUM(cfm_volume), 0.000) AS usedVolume
            FROM bkg_segment
            WHERE deleted = 0
              AND parent_segment_id = #{parentSegmentId}
              AND status = 'SS'
            """)
    FactCapacityRow selectFactCapacity(@Param("parentSegmentId") Long parentSegmentId);

    /** 父航段实时已占重量/体积聚合行 */
    record FactCapacityRow(BigDecimal usedWeight, BigDecimal usedVolume) {
    }
}
