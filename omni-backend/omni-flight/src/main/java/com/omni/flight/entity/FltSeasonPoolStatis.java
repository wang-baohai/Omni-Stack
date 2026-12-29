package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 运力池按周几班次统计实体。 */
@Data
@TableName("flt_season_pool_statis")
public class FltSeasonPoolStatis implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    private Long tenantId;
    private Long planId;
    private Integer fltWeek;
    private Integer totalNum;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
