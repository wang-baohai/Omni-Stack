package com.omni.booking.change;

import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgChangeDetail;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.validation.BookingValidationHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 订舱信息修改策略（FLIGHT_EDIT）。
 * <p>
 * 强约束：件数/重量/体积/密度直通变更仅更新主表与全票所有有效（非 UU）航段的申请量（req*）并置 {@code autoConfirm=M}，
 * <strong>绝不篡改已确认量（cfm*）</strong>！备注/特货审批回调经 {@code saveSegmentsRemarks} 触发 BUP 与禁运校验。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class FlightEditChangeStrategy implements BookingChangeStrategy {

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BookingApproveService approveService;

    @Override
    public String changeType() {
        return BookingChangeDtos.TYPE_FLIGHT_EDIT;
    }

    @Override
    public List<BkgChangeDetail> buildDetails(Long tenantId, BkgReservation res,
                                              List<BkgSegment> affectedSegs,
                                              BookingChangeDtos.SubmitChangeRequest req) {
        return List.of();
    }

    /**
     * 直通执行数量/密度变更（仅修改主单量与有效航段 req*，严禁篡改 cfm*，若 autoConfirm=Y 则置 M）。
     */
    public void applyQuantityEditDirectly(BkgReservation res, List<BkgSegment> allResSegments,
                                          BookingChangeDtos.SubmitChangeRequest req) {
        if (req.getNewPieces() != null) {
            res.setPieces(req.getNewPieces());
        }
        if (req.getNewWeight() != null) {
            res.setWeight(req.getNewWeight().setScale(3, RoundingMode.HALF_UP));
        }
        if (req.getNewChargeWeight() != null) {
            res.setChargeWeight(req.getNewChargeWeight().setScale(3, RoundingMode.HALF_UP));
        }
        if (req.getNewVolume() != null) {
            res.setVolume(req.getNewVolume().setScale(3, RoundingMode.HALF_UP));
        }
        if (req.getNewDensity() != null) {
            res.setDensity(req.getNewDensity().trim());
        }
        reservationMapper.updateById(res);

        for (BkgSegment seg : allResSegments) {
            if ("UU".equalsIgnoreCase(seg.getStatus())) {
                continue;
            }
            if (req.getNewPieces() != null) {
                seg.setReqPieces(req.getNewPieces());
            }
            if (req.getNewWeight() != null) {
                seg.setReqWeight(req.getNewWeight().setScale(3, RoundingMode.HALF_UP));
            }
            if (req.getNewChargeWeight() != null) {
                seg.setReqChargeWeight(req.getNewChargeWeight().setScale(3, RoundingMode.HALF_UP));
            }
            if (req.getNewVolume() != null) {
                seg.setReqVolume(req.getNewVolume().setScale(3, RoundingMode.HALF_UP));
            }
            if ("Y".equals(seg.getAutoConfirm())) {
                seg.setAutoConfirm("M");
            }
            // 严禁覆写 cfmPieces / cfmWeight / cfmChargeWeight / cfmVolume！
            segmentMapper.updateById(seg);
        }
    }

    @Override
    public void execute(Long tenantId, BkgReservation res, List<BkgSegment> targetSegs,
                        BookingChangeDtos.SubmitChangeRequest req,
                        Predicate<BookingValidationHandler> skipRule) {
        boolean hasSegOrSphChange = req.getNewSegRemarks() != null || req.getNewUldRemarks() != null
                || req.getNewRemarks() != null || req.getNewSphcd() != null;
        if (!hasSegOrSphChange) {
            return;
        }
        // 主表备注与特货代码先写主单（同一事务内，若后续 saveSegmentsRemarks 失败则一起回滚）
        boolean resDirty = false;
        if (req.getNewRemarks() != null) {
            res.setRemarks(req.getNewRemarks().trim());
            resDirty = true;
        }
        if (req.getNewSphcd() != null) {
            res.setSphcd(normalizeSphCsv(req.getNewSphcd()));
            resDirty = true;
        }
        if (resDirty) {
            reservationMapper.updateById(res);
        }
        if (targetSegs != null && !targetSegs.isEmpty()) {
            List<BookingWorkbenchDtos.SegmentRemarkUpdateItem> items = targetSegs.stream().map(s -> {
                BookingWorkbenchDtos.SegmentRemarkUpdateItem it = new BookingWorkbenchDtos.SegmentRemarkUpdateItem();
                it.setSegmentId(s.getId());
                BookingWorkbenchDtos.SegmentEditFlags f = new BookingWorkbenchDtos.SegmentEditFlags();
                f.setEditSegRemarks(req.getNewSegRemarks() != null);
                f.setEditUldRemarks(req.getNewUldRemarks() != null);
                f.setEditRemarks(req.getNewRemarks() != null);
                f.setEditSphcd(req.getNewSphcd() != null);
                it.setFlags(f);
                it.setSegRemarks(req.getNewSegRemarks());
                it.setUldRemarks(req.getNewUldRemarks());
                it.setRemarks(req.getNewRemarks() != null ? req.getNewRemarks().trim() : null);
                it.setSphcd(req.getNewSphcd() != null ? normalizeSphCsv(req.getNewSphcd()) : null);
                return it;
            }).toList();
            approveService.saveSegmentsRemarks(items, skipRule);
        }
    }

    public static Set<String> normalizeSphSet(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    public static String normalizeSphCsv(String csv) {
        return normalizeSphSet(csv).stream().sorted().collect(Collectors.joining(","));
    }
}
