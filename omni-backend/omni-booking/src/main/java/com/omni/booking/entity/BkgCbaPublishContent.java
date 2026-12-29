package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * CBA 装机计划发布运单明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cba_publish_content")
public class BkgCbaPublishContent extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long pubId;
    private Long legId;
    private Long resId;
    private Long parentResId;
    private Long segmentId;
    private Integer isRoot;
    private Integer hasDetailRes;
    private Long assembleSegmentId;
    private String origin;
    private String dest;
    private String awbPrefix;
    private String awbNo;
    private String ownParticipantCode;
    private String groupAgent;
    private String bookingClass;
    private BigDecimal cbaPriority;
    private Integer cfmPieces;
    private Integer arrPieces;
    private BigDecimal cfmWeight;
    private BigDecimal cfmVolume;
    private String cargoDesc;
    private String dimsDesc;
    private String commodityCode;
    private String splUld;
    private Integer hcount;
    private Integer mcount;
    private Integer lcount;
    private Integer ccount;
    private String sphcd;
    private String salesPolicyCode;
    private String ratingResult;
    private String ratingScore;
    private String uldRemark;
    private String loadRemark;
}
