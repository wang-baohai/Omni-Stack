package com.omni.booking.validation;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 订舱校验上下文（在单次校验链各 Handler 之间共享数据与缓存查库结果）。
 *
 * @author Omni-Stack Team
 */
@Data
@Builder
public class BookingValidationContext {

    private Long tenantId;
    private Long userId;
    private String username;
    private boolean portalMode;
    private BookingCoreDtos.BookingSaveRequest saveRequest;
    private BkgReservation existingReservation;
    private List<BkgSegment> existingSegments;

    // 批复 / 改备注 / 转订 / 无转有上下文扩展字段
    private BkgSegment targetSegment;
    private String targetStatus;
    private List<String> targetReqUld;
    private List<String> targetBlnUld;
    private String targetLimitFlag;
    private String targetSphcd;
    private boolean sphcdCheck;
    private String targetAccFlightNo;
    private LocalDate targetAccFlightDate;
    private String targetEditSegReason;
    private boolean modifiedUldOrLimit;
    private boolean modifiedAccFlight;

    // 航班转订目标
    private String targetCarrierCode;
    private String targetFlightNo;
    private LocalDate targetFlightDate;
    private String targetDepAirportCode;
    private String targetArrAirportCode;

    // 无转有目标运单
    private String allocateAwbPrefix;
    private String allocateAwbNo;
    private String allocateDimsDesc;

    /** 校验过程中解析的动态航班缓存（key: carrier+flightNo+date+dep+arr） */
    @Builder.Default
    private Map<String, InternalServiceContracts.DynamicLegDTO> resolvedLegs = new HashMap<>();

    /** 自动批复规则结果缓存（segmentIndex -> ruleId） */
    @Builder.Default
    private Map<Integer, Long> autoConfirmRuleHits = new HashMap<>();

    /** 自动批复命中的备注缓存（segmentIndex -> remark） */
    @Builder.Default
    private Map<Integer, String> autoConfirmRemarks = new HashMap<>();
}
