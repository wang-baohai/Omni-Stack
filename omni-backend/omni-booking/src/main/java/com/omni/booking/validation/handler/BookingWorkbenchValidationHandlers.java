package com.omni.booking.validation.handler;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgFlightSpSale;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.BookingMasterConfigService;
import com.omni.booking.service.BookingPermissionService;
import com.omni.booking.service.BookingRuleService;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.booking.service.impl.BookingAutoConfirmServiceImpl;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.booking.validation.PermissionRelatedValidation;
import com.omni.booking.validation.TimeRelatedValidation;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 批复、批量改备注、航班转订与无转有分配 4 大场景的全部原子校验处理器（WP-05 精修版）。
 *
 * @author Omni-Stack Team
 */
public final class BookingWorkbenchValidationHandlers {

    private static final Set<String> SHANGHAI_AIRPORTS = Set.of("PVG", "SHA");

    /** 11 个标准受限销售政策码（需必填 limitFlag）+ CONTRACT 兼容 */
    public static final Set<String> LIMITED_FLAG_SALES_POLICIES = Set.of(
            "PMJB", "DBSY", "ZBKK", "ZBBK", "TQZB", "JJHB", "JJPB", "JJBB", "ZXHB", "ZXPB", "ZXBB", "CONTRACT");

    private BookingWorkbenchValidationHandlers() {
    }

    // ==================== 1. Approve (8 步) ====================

    /** 批复 1：航段与订舱存在性 */
    @Component
    public static class ApproveExistenceHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            if (ctx.getTargetSegment() == null || ctx.getExistingReservation() == null) {
                throw new BusinessException(404, "待批复航段或订舱记录不存在");
            }
        }
    }

    /** 批复 2：航班未起飞（TimeRelatedValidation） */
    @Component
    @RequiredArgsConstructor
    public static class ApproveFlightNotDepartedHandler implements BookingValidationHandler, TimeRelatedValidation {
        private final FlightDepartureGuard departureGuard;

        @Override
        public void validate(BookingValidationContext ctx) {
            BkgSegment seg = ctx.getTargetSegment();
            if (departureGuard.isFlightDeparted(ctx.getTenantId(), seg.getCarrierCode(), seg.getFlightNo(),
                    seg.getFlightDate(), seg.getDepAirportCode(), seg.getArrAirportCode())) {
                throw new BusinessException(400, "航班已起飞，禁止批复舱位: " + seg.getCarrierCode() + seg.getFlightNo());
            }
        }
    }

    /** 批复 3：航线权限（接入 BookingPermissionService + 包舱公司豁免） */
    @Component
    public static class ApproveRoutePermissionHandler implements BookingValidationHandler, PermissionRelatedValidation {
        private final BookingRuleService ruleService;
        private final BookingPermissionService permissionService;

        public ApproveRoutePermissionHandler(BookingRuleService ruleService) {
            this(ruleService, null);
        }

        @Autowired
        public ApproveRoutePermissionHandler(BookingRuleService ruleService,
                                             BookingPermissionService permissionService) {
            this.ruleService = ruleService;
            this.permissionService = permissionService;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            BkgSegment seg = ctx.getTargetSegment();
            if (ruleService.isCharterFlight(seg.getCarrierCode(), seg.getFlightNo(),
                    seg.getDepAirportCode(), seg.getArrAirportCode(), seg.getFlightDate())) {
                return;
            }
            if (ctx.getUserId() == null) {
                throw new BusinessException(403, "无权执行航线批复操作");
            }
            if (permissionService != null) {
                String di = ctx.getExistingReservation() != null ? ctx.getExistingReservation().getDi() : "D";
                if (!permissionService.hasBookingRoutePermission(ctx.getUserId(), seg.getCarrierCode(),
                        seg.getFlightNo(), seg.getDepAirportCode(), seg.getArrAirportCode(), di, seg.getFlightDate())) {
                    throw new BusinessException(403, "当前用户无航线 " + seg.getDepAirportCode() + "-" + seg.getArrAirportCode() + " 批舱权限");
                }
            }
        }
    }

    /** 批复 4：子航段批复 SS 时父订舱对应航段必须已 SS */
    @Component
    @RequiredArgsConstructor
    public static class ApproveParentConfirmedHandler implements BookingValidationHandler {
        private final BkgSegmentMapper segmentMapper;

        @Override
        public void validate(BookingValidationContext ctx) {
            BkgSegment seg = ctx.getTargetSegment();
            if (!"SS".equalsIgnoreCase(ctx.getTargetStatus()) || seg.getParentSegmentId() == null) {
                return;
            }
            BkgSegment parent = segmentMapper.selectById(seg.getParentSegmentId());
            if (parent == null || !"SS".equals(parent.getStatus())) {
                throw new BusinessException(400, "父无运单订舱航段尚未确认(SS)，子航段禁止批复为 SS");
            }
        }
    }

    /** 批复/改备注 5：国际 BUP 禁 PGA（由 sphcd 含 BUP 或 uldFlag=Y 触发，同时校验 reqUld 与 blnUld） */
    @Component
    public static class ApproveBupPgaHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            BkgReservation res = ctx.getExistingReservation();
            String effectiveSph = StringUtils.hasText(ctx.getTargetSphcd()) ? ctx.getTargetSphcd() : res.getSphcd();
            boolean isBup = BookingCrudValidationHandlers.containsBupSph(effectiveSph)
                    || "Y".equalsIgnoreCase(res.getUldFlag());
            if (!"I".equalsIgnoreCase(res.getDi()) || !isBup) {
                return;
            }
            if (containsPga(ctx.getTargetReqUld()) || containsPga(ctx.getTargetBlnUld())) {
                throw new BusinessException(400, "国际整板整箱(BUP)禁止使用 PGA 板型");
            }
        }

        private boolean containsPga(List<String> ulds) {
            return ulds != null && ulds.stream().anyMatch(u -> u != null && u.toUpperCase(Locale.ROOT).contains("PGA"));
        }
    }

    /** 批复 6：上海始发（cityCode=SHA，含 PVG/SHA）国际非豁免批 SS 必录结算板箱 blnUld */
    @Component
    public static class ApproveShanghaiBlnUldHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            if (!"SS".equalsIgnoreCase(ctx.getTargetStatus())) {
                return;
            }
            BkgReservation res = ctx.getExistingReservation();
            BkgSegment seg = ctx.getTargetSegment();
            if (!"I".equalsIgnoreCase(res.getDi())
                    || !SHANGHAI_AIRPORTS.contains(seg.getDepAirportCode().toUpperCase(Locale.ROOT))) {
                return;
            }
            String policy = StringUtils.hasText(seg.getSalesPolicyCode()) ? seg.getSalesPolicyCode() : res.getSalesPolicyCode();
            if (StringUtils.hasText(policy)
                    && BookingAutoConfirmServiceImpl.EXEMPT_ULD_POLICIES.contains(policy.trim().toUpperCase(Locale.ROOT))) {
                return;
            }
            boolean hasInputBln = ctx.getTargetBlnUld() != null
                    && ctx.getTargetBlnUld().stream().anyMatch(StringUtils::hasText);
            boolean hasExistingBln = StringUtils.hasText(seg.getBlnUldJson())
                    && !"[]".equals(seg.getBlnUldJson().trim())
                    && !"null".equals(seg.getBlnUldJson().trim());
            if (!hasInputBln && !hasExistingBln) {
                throw new BusinessException(400, "上海始发国际非豁免协议批复 SS 必须填写结算板箱(blnUld)");
            }
        }
    }

    /** 批复 7：批复 SS 时校验非 RFS 航段销售政策仍开放 */
    @Component
    @RequiredArgsConstructor
    public static class ApproveSalesPolicyOpenHandler implements BookingValidationHandler {
        private final BkgFlightQuotaMapper quotaMapper;
        private final BkgFlightSpSaleMapper spSaleMapper;

        @Override
        public void validate(BookingValidationContext ctx) {
            if (!"SS".equalsIgnoreCase(ctx.getTargetStatus())) {
                return;
            }
            BkgSegment seg = ctx.getTargetSegment();
            if ("RFS".equalsIgnoreCase(seg.getActype())) {
                return;
            }
            String policy = StringUtils.hasText(seg.getSalesPolicyCode())
                    ? seg.getSalesPolicyCode() : ctx.getExistingReservation().getSalesPolicyCode();
            if (!StringUtils.hasText(policy)) {
                return;
            }
            BkgFlightQuota quota = quotaMapper.selectOne(new LambdaQueryWrapper<BkgFlightQuota>()
                    .eq(BkgFlightQuota::getCarrierCode, seg.getCarrierCode())
                    .eq(BkgFlightQuota::getFlightNo, seg.getFlightNo())
                    .eq(BkgFlightQuota::getFlightDate, seg.getFlightDate())
                    .eq(BkgFlightQuota::getDepAirportCode, seg.getDepAirportCode())
                    .eq(BkgFlightQuota::getArrAirportCode, seg.getArrAirportCode())
                    .last("LIMIT 1"));
            if (quota == null) {
                return;
            }
            Long open = spSaleMapper.selectCount(new LambdaQueryWrapper<BkgFlightSpSale>()
                    .eq(BkgFlightSpSale::getFlightQuotaId, quota.getId())
                    .eq(BkgFlightSpSale::getSalesPolicyCode, policy.trim().toUpperCase(Locale.ROOT))
                    .eq(BkgFlightSpSale::getStatus, "OPEN"));
            if (open == null || open == 0) {
                throw new BusinessException(400, "航段销售政策已关闭，无法批复 SS: " + policy);
            }
        }
    }

    /** 批复 8：RFS 航段批复 SS 强制本票存在卡车附件（永不跳过） */
    @Component
    @RequiredArgsConstructor
    public static class ApproveRfsAttachmentHandler implements BookingValidationHandler {
        private final RfsAttachmentService rfsAttachmentService;

        @Override
        public void validate(BookingValidationContext ctx) {
            if (!"SS".equalsIgnoreCase(ctx.getTargetStatus())) {
                return;
            }
            BkgSegment seg = ctx.getTargetSegment();
            if ("RFS".equalsIgnoreCase(seg.getActype()) && !rfsAttachmentService.hasValidRfsAttachment(seg.getResId())) {
                throw new BusinessException(400, "卡班(RFS)航段批复 SS 必须已绑定卡车确认书附件");
            }
        }
    }

    // ==================== 2. SaveRemarks (7 步) ====================

    /** 改备注 1：存在性与航线管辖权限 */
    @Component
    public static class RemarksPermissionHandler implements BookingValidationHandler, PermissionRelatedValidation {
        private final BookingPermissionService permissionService;

        public RemarksPermissionHandler() {
            this(null);
        }

        @Autowired
        public RemarksPermissionHandler(BookingPermissionService permissionService) {
            this.permissionService = permissionService;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            if (ctx.getTargetSegment() == null || ctx.getExistingReservation() == null) {
                throw new BusinessException(404, "待修改备注的航段不存在");
            }
            if (permissionService != null && ctx.getUserId() != null) {
                BkgSegment seg = ctx.getTargetSegment();
                if (!permissionService.hasBookingRoutePermission(ctx.getUserId(), seg.getCarrierCode(),
                        seg.getFlightNo(), seg.getDepAirportCode(), seg.getArrAirportCode(),
                        ctx.getExistingReservation().getDi(), seg.getFlightDate())) {
                    throw new BusinessException(403, "当前用户无权修改该航段备注");
                }
            }
        }
    }

    /** 改备注 2：自然日超起飞日 +2 天禁改（受 SPC_BOOKING_FLIGHT_DEP_SS 控制） */
    @Component
    @RequiredArgsConstructor
    public static class RemarksWithinTwoDaysHandler implements BookingValidationHandler, TimeRelatedValidation {
        private final FlightDepartureGuard departureGuard;

        @Override
        public void validate(BookingValidationContext ctx) {
            BkgSegment seg = ctx.getTargetSegment();
            if (!departureGuard.isWithinUpdateDays(ctx.getTenantId(), seg.getCarrierCode(), seg.getFlightNo(),
                    seg.getFlightDate(), seg.getDepAirportCode(), seg.getArrAirportCode(), 2)) {
                throw new BusinessException(400, "航班起飞已超过 2 天，禁止修改航段备注");
            }
        }
    }

    /** 改备注 3：起飞后细粒度限制 */
    @Component
    @RequiredArgsConstructor
    public static class RemarksPostDepartureDetailHandler implements BookingValidationHandler, TimeRelatedValidation {
        private final FlightDepartureGuard departureGuard;

        @Override
        public void validate(BookingValidationContext ctx) {
            BkgSegment seg = ctx.getTargetSegment();
            departureGuard.validatePostDepartureModification(
                    ctx.getTenantId(), seg.getCarrierCode(), seg.getFlightNo(),
                    seg.getFlightDate(), seg.getDepAirportCode(), seg.getArrAirportCode(),
                    ctx.isModifiedAccFlight(), ctx.isModifiedUldOrLimit(), ctx.getTargetEditSegReason());
        }
    }

    /** 改备注 4：特货代码变更重检 BUP 授权与双层禁运（sphcdCheck=true 触发） */
    @Component
    public static class RemarksSphcdHandler implements BookingValidationHandler {
        private final BookingRuleService bookingRuleService;
        private final BookingMasterConfigService masterConfigService;
        private final BkgSegmentMapper segmentMapper;

        public RemarksSphcdHandler(BookingRuleService bookingRuleService,
                                   BookingMasterConfigService masterConfigService,
                                   BkgSegmentMapper segmentMapper) {
            this.bookingRuleService = bookingRuleService;
            this.masterConfigService = masterConfigService;
            this.segmentMapper = segmentMapper;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            if (!ctx.isSphcdCheck() || !StringUtils.hasText(ctx.getTargetSphcd())) {
                return;
            }
            BkgReservation res = ctx.getExistingReservation();
            List<BkgSegment> activeSegs = (ctx.getExistingSegments() != null && !ctx.getExistingSegments().isEmpty())
                    ? ctx.getExistingSegments()
                    : (segmentMapper != null
                        ? segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getResId, res.getId()))
                        : List.of(ctx.getTargetSegment()));

            List<BkgSegment> nonUu = activeSegs.stream()
                    .filter(s -> s != null && !"UU".equalsIgnoreCase(s.getStatus()))
                    .toList();
            if (nonUu.isEmpty()) {
                return;
            }

            boolean isBup = BookingCrudValidationHandlers.containsBupSph(ctx.getTargetSphcd());
            boolean hasLicense = (masterConfigService == null);
            List<String> allAirports = new ArrayList<>();
            allAirports.add(res.getOrigin());
            allAirports.add(res.getDest());
            for (BkgSegment s : nonUu) {
                allAirports.add(s.getDepAirportCode());
                allAirports.add(s.getArrAirportCode());
                if (isBup && !hasLicense && masterConfigService.hasValidBupLicense(
                        res.getOwnParticipantCode(), s.getCarrierCode(),
                        s.getDepAirportCode(), s.getArrAirportCode(), s.getFlightDate())) {
                    hasLicense = true;
                }
                BookingSpaceDtos.EmbargoMatchQuery q = new BookingSpaceDtos.EmbargoMatchQuery();
                q.setAirportCodes(allAirports);
                q.setCarrierCode(s.getCarrierCode());
                q.setFlightNo(s.getFlightNo());
                q.setActype(s.getActype());
                q.setCommodityCode(res.getCommodityCode());
                q.setSphcd(ctx.getTargetSphcd());
                q.setFlightDate(s.getFlightDate());
                bookingRuleService.doMatchEmbargo(q);
            }
            if (isBup && !hasLicense) {
                throw new BusinessException(403, "新增 BUP 特货代码失败：代理人未获 BUP 协议授权");
            }
        }
    }

    /** 改备注 5：11 个标准受限销售政策码必填限制数 limitFlag */
    @Component
    public static class RemarksLimitFlagHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            BkgSegment seg = ctx.getTargetSegment();
            String sp = StringUtils.hasText(seg.getSalesPolicyCode())
                    ? seg.getSalesPolicyCode().trim().toUpperCase(Locale.ROOT)
                    : (ctx.getExistingReservation().getSalesPolicyCode() != null
                        ? ctx.getExistingReservation().getSalesPolicyCode().trim().toUpperCase(Locale.ROOT) : "");
            if (ctx.isModifiedUldOrLimit()
                    && LIMITED_FLAG_SALES_POLICIES.contains(sp)
                    && !StringUtils.hasText(ctx.getTargetLimitFlag())
                    && !StringUtils.hasText(ctx.getExistingReservation().getLimitFlag())) {
                throw new BusinessException(400, "受限销售政策(" + sp + ")要求填写限制数(limitFlag)");
            }
        }
    }

    // ==================== 3. FlightChange (4 步，中转永不跳过) ====================

    /** 转订 1：目标航班存在未取消 */
    @Component
    @RequiredArgsConstructor
    public static class FlightChangeTargetExistsHandler implements BookingValidationHandler {
        private final FlightInternalClient flightInternalClient;

        @Override
        public void validate(BookingValidationContext ctx) {
            R<InternalServiceContracts.DynamicLegDTO> resp = flightInternalClient.getDynamicByKey(
                    ctx.getTenantId(), ctx.getTenantId(), ctx.getTargetCarrierCode(), ctx.getTargetFlightNo(),
                    ctx.getTargetFlightDate(), ctx.getTargetDepAirportCode(), ctx.getTargetArrAirportCode());
            InternalServiceContracts.DynamicLegDTO leg = (resp != null && resp.getCode() == 200) ? resp.getData() : null;
            if (leg == null) {
                throw new BusinessException(400, "目标转订航班不存在");
            }
            if ("CANCEL".equalsIgnoreCase(leg.getFlightStatus())) {
                throw new BusinessException(400, "目标转订航班已取消，禁止转订");
            }
            ctx.getResolvedLegs().put("TARGET", leg);
        }
    }

    /** 转订 2：目标航班未起飞（TimeRelatedValidation） */
    @Component
    @RequiredArgsConstructor
    public static class FlightChangeNotDepartedHandler implements BookingValidationHandler, TimeRelatedValidation {
        private final FlightDepartureGuard departureGuard;

        @Override
        public void validate(BookingValidationContext ctx) {
            if (departureGuard.isFlightDeparted(ctx.getTenantId(), ctx.getTargetCarrierCode(), ctx.getTargetFlightNo(),
                    ctx.getTargetFlightDate(), ctx.getTargetDepAirportCode(), ctx.getTargetArrAirportCode())) {
                throw new BusinessException(400, "目标转订航班已起飞，禁止转订");
            }
        }
    }

    /** 转订 3：起降站完全一致且非同航班 */
    @Component
    public static class FlightChangeRouteAndDiffHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            BkgSegment seg = ctx.getTargetSegment();
            if (!seg.getDepAirportCode().equalsIgnoreCase(ctx.getTargetDepAirportCode())
                    || !seg.getArrAirportCode().equalsIgnoreCase(ctx.getTargetArrAirportCode())) {
                throw new BusinessException(400, "航班转订起降站必须与原航段完全一致");
            }
            if (seg.getCarrierCode().equalsIgnoreCase(ctx.getTargetCarrierCode())
                    && seg.getFlightNo().equalsIgnoreCase(ctx.getTargetFlightNo())
                    && seg.getFlightDate().equals(ctx.getTargetFlightDate())) {
                throw new BusinessException(400, "目标航班与原航班相同，无需转订");
            }
        }
    }

    /** 转订 4：多航段中转衔接时间校验（按 [origin, t1..t3, dest] 排序 + 同段取最晚日期去重，永不跳过） */
    @Component
    @RequiredArgsConstructor
    public static class FlightChangeTransitHandler implements BookingValidationHandler {
        private final FlightInternalClient flightInternalClient;

        @Override
        public void validate(BookingValidationContext ctx) {
            List<BkgSegment> allSegs = ctx.getExistingSegments();
            if (allSegs == null || allSegs.size() <= 1) {
                return;
            }
            InternalServiceContracts.DynamicLegDTO targetLeg = ctx.getResolvedLegs().get("TARGET");
            if (targetLeg == null) {
                return;
            }
            BkgReservation res = ctx.getExistingReservation();
            List<String> routeOrder = res != null
                    ? BookingCrudValidationHandlers.buildRouteOrder(res.getOrigin(), res.getTransfer1(),
                    res.getTransfer2(), res.getTransfer3(), res.getDest())
                    : List.of();
            BkgSegment changing = ctx.getTargetSegment();

            // 排除 UU 并按 (dep, arr) 保留最晚 flightDate 去重
            Map<String, BkgSegment> dedup = new LinkedHashMap<>();
            for (BkgSegment s : allSegs) {
                if ("UU".equalsIgnoreCase(s.getStatus()) && !s.getId().equals(changing.getId())) {
                    continue;
                }
                String key = (s.getDepAirportCode() + "-" + s.getArrAirportCode()).toUpperCase(Locale.ROOT);
                BkgSegment prev = dedup.get(key);
                java.time.LocalDate curDate = s.getId().equals(changing.getId()) ? targetLeg.getFlightDate() : s.getFlightDate();
                java.time.LocalDate prevDate = prev == null ? null
                        : (prev.getId().equals(changing.getId()) ? targetLeg.getFlightDate() : prev.getFlightDate());
                if (prev == null || (curDate != null && prevDate != null && curDate.isAfter(prevDate))) {
                    dedup.put(key, s);
                }
            }
            if (dedup.size() <= 1) {
                return;
            }

            List<BkgSegment> sorted = dedup.values().stream()
                    .sorted(Comparator
                            .comparingInt((BkgSegment s) -> BookingCrudValidationHandlers.routeIndex(routeOrder, s.getDepAirportCode()))
                            .thenComparing(BkgSegment::getId))
                    .toList();

            List<InternalServiceContracts.TransitLegItem> legItems = new ArrayList<>();
            for (BkgSegment s : sorted) {
                InternalServiceContracts.TransitLegItem item = new InternalServiceContracts.TransitLegItem();
                if (s.getId().equals(changing.getId())) {
                    item.setDepAirportCode(targetLeg.getDepAirportCode());
                    item.setArrAirportCode(targetLeg.getArrAirportCode());
                    item.setDi(targetLeg.getDi());
                    item.setPlanDepTimeLc(targetLeg.getPlanDepTimeLc());
                    item.setPlanArrTimeLc(targetLeg.getPlanArrTimeLc());
                } else {
                    R<InternalServiceContracts.DynamicLegDTO> otherResp = flightInternalClient.getDynamicByKey(
                            ctx.getTenantId(), ctx.getTenantId(), s.getCarrierCode(), s.getFlightNo(),
                            s.getFlightDate(), s.getDepAirportCode(), s.getArrAirportCode());
                    InternalServiceContracts.DynamicLegDTO other =
                            (otherResp != null && otherResp.getCode() == 200) ? otherResp.getData() : null;
                    if (other == null) {
                        continue;
                    }
                    item.setDepAirportCode(other.getDepAirportCode());
                    item.setArrAirportCode(other.getArrAirportCode());
                    item.setDi(other.getDi());
                    item.setPlanDepTimeLc(other.getPlanDepTimeLc());
                    item.setPlanArrTimeLc(other.getPlanArrTimeLc());
                }
                legItems.add(item);
            }
            if (legItems.size() <= 1) {
                return;
            }
            InternalServiceContracts.TransitValidateRequest tv = new InternalServiceContracts.TransitValidateRequest();
            tv.setTenantId(ctx.getTenantId());
            tv.setLegs(legItems);
            R<InternalServiceContracts.TransitValidateResult> resp =
                    flightInternalClient.validateTransit(ctx.getTenantId(), tv);
            if (resp == null || resp.getCode() != 200 || resp.getData() == null || !resp.getData().isValid()) {
                String msg = (resp != null && resp.getData() != null) ? resp.getData().getMessage() : "转订后中转衔接时间不足";
                throw new BusinessException(400, msg);
            }
        }
    }

    // ==================== 4. Allocate 无转有 (8 步精修) ====================

    /** 无转有综合 8 项校验处理器（全航段非 UU 分批检查 + 112 票证对向 DI 探测） */
    @Component
    @RequiredArgsConstructor
    public static class AllocateCoreValidationHandler implements BookingValidationHandler {
        private final BkgReservationMapper reservationMapper;
        private final FlightDepartureGuard departureGuard;
        private final BookingConfigFlagService flagService;
        private final PricingInternalClient pricingInternalClient;

        @Override
        public void validate(BookingValidationContext ctx) {
            BkgReservation parent = ctx.getExistingReservation();
            List<BkgSegment> parentSegs = ctx.getExistingSegments();

            // 1. 运单查重
            Long dup = reservationMapper.selectCount(new LambdaQueryWrapper<BkgReservation>()
                    .eq(BkgReservation::getAwbPrefix, ctx.getAllocateAwbPrefix())
                    .eq(BkgReservation::getAwbNo, ctx.getAllocateAwbNo()));
            if (dup != null && dup > 0) {
                throw new BusinessException(409, "运单号已存在订舱: " + ctx.getAllocateAwbPrefix() + "-" + ctx.getAllocateAwbNo());
            }

            // 2. 父票必须为无运单订舱
            if (parent == null || StringUtils.hasText(parent.getAwbNo()) || !"A".equalsIgnoreCase(parent.getAwbType())) {
                throw new BusinessException(400, "无转有父订舱不存在或不是无运单占舱");
            }

            // 3. 父票有航段且全部为 SS
            if (parentSegs == null || parentSegs.isEmpty()
                    || parentSegs.stream().anyMatch(s -> !"SS".equals(s.getStatus()))) {
                throw new BusinessException(400, "父订舱必须存在航段且全部处于已确认(SS)状态方可无转有");
            }

            // 4. 任一航段起飞未超过 24 小时
            for (BkgSegment seg : parentSegs) {
                if (departureGuard.isDepartedOverHours(ctx.getTenantId(), seg.getCarrierCode(), seg.getFlightNo(),
                        seg.getFlightDate(), seg.getDepAirportCode(), seg.getArrAirportCode(), 24)) {
                    throw new BusinessException(400, "父订舱航段起飞已超过 24 小时，禁止无转有");
                }
            }

            // 5. 前缀一致（父无前缀仅允许 112）
            String expectedPrefix = StringUtils.hasText(parent.getAwbPrefix()) ? parent.getAwbPrefix().trim() : "112";
            if (!expectedPrefix.equals(ctx.getAllocateAwbPrefix())) {
                throw new BusinessException(400, "无转有运单前缀必须与父订舱一致: 期望 " + expectedPrefix);
            }

            // 6. 非分批订舱检查：检查全部非 UU 航段是否存在任意重复 (dep, arr) 航段
            Set<String> seenRoutes = new HashSet<>();
            for (BkgSegment s : parentSegs) {
                if ("UU".equalsIgnoreCase(s.getStatus())) {
                    continue;
                }
                String routeKey = (s.getDepAirportCode() + "-" + s.getArrAirportCode()).toUpperCase(Locale.ROOT);
                if (!seenRoutes.add(routeKey)) {
                    throw new BusinessException(400, "分批订舱(含重复航段 " + routeKey + ")不支持无转有分配");
                }
            }

            // 7. 112 票证校验（支持对向 DI 探测）
            if ("112".equals(ctx.getAllocateAwbPrefix())
                    && !flagService.isEnabled(BookingSpaceDtos.FLAG_TICKET_SKIP)) {
                String agent = StringUtils.hasText(parent.getAccAgentCode())
                        ? parent.getAccAgentCode() : parent.getOwnParticipantCode();
                BookingCrudValidationHandlers.validateAwbWithOppositeDiProbe(
                        pricingInternalClient, ctx.getTenantId(),
                        ctx.getAllocateAwbPrefix(), ctx.getAllocateAwbNo(), agent, parent.getDi());
            }

            // 8. 国际中转尺寸必填
            boolean isTransit = StringUtils.hasText(parent.getTransfer1()) || parentSegs.size() > 1;
            if ("I".equalsIgnoreCase(parent.getDi()) && isTransit
                    && !StringUtils.hasText(ctx.getAllocateDimsDesc())
                    && !StringUtils.hasText(parent.getDimsDesc())) {
                throw new BusinessException(400, "国际中转无转有子票必须填写货物尺寸(dimsDesc)");
            }
        }
    }
}
