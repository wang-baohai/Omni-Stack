package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 订舱航段实体（状态：NN 排队 / SS 确认 / UU 拒绝）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_segment")
public class BkgSegment extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long resId;
    private Long parentResId;
    private Long parentSegmentId;
    private String depAirportCode;
    private String arrAirportCode;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private LocalDateTime std;
    private String actype;
    private String voyageType;
    private String bookingClass;
    private String status;
    private Integer reqPieces;
    private BigDecimal reqWeight;
    private BigDecimal reqChargeWeight;
    private BigDecimal reqVolume;
    private Integer cfmPieces;
    private BigDecimal cfmWeight;
    private BigDecimal cfmChargeWeight;
    private BigDecimal cfmVolume;
    private Integer arrPieces;
    private BigDecimal arrWeight;
    private BigDecimal arrChargeWeight;
    private BigDecimal arrVolume;
    private Integer udp;
    private Integer mdp;
    private Integer ldp;
    private Integer ldc;
    private String reqUldJson;
    private String blnUldJson;
    private String accFlightNo;
    private LocalDate accFlightDate;
    private String salesPolicyCode;
    private String autoConfirm;
    private Long ruleConfirmedId;
    private String allocatePriorityLevel;
    private String groupAgent;
    private BigDecimal cbaPriority;
    private BigDecimal estPullWeight;
    private BigDecimal estPullFee;
    private BigDecimal price;
    private BigDecimal fee;
    private BigDecimal shareRate;
    private String ratingResult;
    private String ratingScore;
    private String segRemarks;
    private String uldRemarks;
    private String allocateRemarks;
    private String editSegReason;
    private LocalDateTime bookedTime;
    private Integer hoursNumber;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
