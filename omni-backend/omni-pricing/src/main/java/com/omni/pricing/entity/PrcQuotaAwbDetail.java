package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 考核量运单明细与 EQ 清单元数据实体（仅 SS 计入考核，同 fltId 合并）。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_quota_awb_detail")
public class PrcQuotaAwbDetail extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long quotaId;
    private Long periodItemId;
    private String fltId;
    private String flightNo;
    private LocalDate flightDate;
    private String policyType;
    private String awbPrefix;
    private String awbNo;
    private Integer blnUld;
    private BigDecimal blnPivotWeight;
    private BigDecimal blnWeightDiff;
    private BigDecimal actualWeight;
    private Integer isIata;
    private String segmentStatus;
    private String sourceEventId;
    private String status;
    @TableLogic private Integer deleted;
}
