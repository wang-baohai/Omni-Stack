package com.omni.booking.validation.handler;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgFlightSpSale;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.BookingMasterConfigService;
import com.omni.booking.service.BookingPermissionService;
import com.omni.booking.service.BookingRuleService;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.ConfigFlagControlledValidation;
import com.omni.booking.validation.PermissionRelatedValidation;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 订舱创建、修改与删除场景的全部原子校验处理器集合（WP-05 精修全部 15 项业务规则）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
public final class BookingCrudValidationHandlers {

    private BookingCrudValidationHandlers() {
    }

    /** 判定特货代码串是否包含 BUP 整板整箱标识 */
    public static boolean containsBupSph(String sphcd) {
        if (!StringUtils.hasText(sphcd)) {
            return false;
        }
        return Arrays.stream(sphcd.split("[,/\\s]+"))
                .map(String::trim)
                .anyMatch(s -> "BUP".equalsIgnoreCase(s));
    }

    /** 1. 新建防重：同租户存在同有效运单号禁止重复创建 */
    @Component
    @RequiredArgsConstructor
    public static class CreateExistBookingHandler implements BookingValidationHandler {
        private final BkgReservationMapper reservationMapper;

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            if (!StringUtils.hasText(req.getAwbNo())) {
                return;
            }
            Long count = reservationMapper.selectCount(new LambdaQueryWrapper<BkgReservation>()
                    .eq(BkgReservation::getAwbPrefix, req.getAwbPrefix() != null ? req.getAwbPrefix().trim() : "")
                    .eq(BkgReservation::getAwbNo, req.getAwbNo().trim()));
            if (count != null && count > 0) {
                throw new BusinessException(409, "有效运单号已存在订舱记录: " + req.getAwbPrefix() + "-" + req.getAwbNo());
            }
        }
    }

    /** 2. 始发站权限校验（接入真实 BookingPermissionService） */
    @Component
    public static class OriginPermissionHandler implements BookingValidationHandler, PermissionRelatedValidation {
        private final BookingPermissionService permissionService;

        public OriginPermissionHandler() {
            this(null);
        }

        @Autowired
        public OriginPermissionHandler(BookingPermissionService permissionService) {
            this.permissionService = permissionService;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            if (req == null || !StringUtils.hasText(req.getOrigin()) || req.getOrigin().trim().length() != 3) {
                throw new BusinessException(400, "始发机场三字码非法");
            }
            if (!StringUtils.hasText(req.getOwnParticipantCode())) {
                throw new BusinessException(403, "缺少订舱代理归属权限标识");
            }
            if (!ctx.isPortalMode() && permissionService != null && ctx.getUserId() != null) {
                if (!permissionService.hasOriginAdminPermission(ctx.getUserId(), req.getOrigin())) {
                    throw new BusinessException(403, "当前用户无始发站 " + req.getOrigin().toUpperCase(Locale.ROOT) + " 订舱管辖权限");
                }
            }
        }
    }

    /** 3. 112 运单票证校验（支持对向 DI D↔I 探测，明确区分国际专用/国内专用/无权使用） */
    @Component
    @RequiredArgsConstructor
    public static class AwbTicketValidationHandler
            implements BookingValidationHandler, ConfigFlagControlledValidation {
        private final BookingConfigFlagService configFlagService;
        private final PricingInternalClient pricingInternalClient;

        @Override
        public String getEnableKey() {
            return BookingSpaceDtos.FLAG_TICKET_SKIP;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            if (!StringUtils.hasText(req.getAwbNo()) || !"112".equals(req.getAwbPrefix())) {
                return;
            }
            if (configFlagService != null && configFlagService.isEnabled(BookingSpaceDtos.FLAG_TICKET_SKIP)) {
                return;
            }
            String di = StringUtils.hasText(req.getDi()) ? req.getDi().trim().toUpperCase(Locale.ROOT) : "D";
            String agent = StringUtils.hasText(req.getAccAgentCode())
                    ? req.getAccAgentCode().trim() : req.getOwnParticipantCode().trim();
            validateAwbWithOppositeDiProbe(pricingInternalClient, ctx.getTenantId(),
                    req.getAwbPrefix().trim(), req.getAwbNo().trim(), agent, di);
        }
    }

    /** 公共 112 运单校验 + 对向 DI（D↔I）精准探测 */
    public static void validateAwbWithOppositeDiProbe(PricingInternalClient pricingClient, Long tenantId,
                                                      String awbPrefix, String awbNo,
                                                      String agentSixCode, String di) {
        InternalServiceContracts.AwbValidateRequest awbReq = new InternalServiceContracts.AwbValidateRequest();
        awbReq.setTenantId(tenantId);
        awbReq.setAwbPrefix(awbPrefix);
        awbReq.setAwbNo(awbNo);
        awbReq.setAgentSixCode(agentSixCode);
        awbReq.setDi(di);
        R<InternalServiceContracts.AwbValidateResult> resp = pricingClient.validateAwb(tenantId, awbReq);
        if (resp != null && resp.getCode() == 200 && resp.getData() != null && resp.getData().isValid()) {
            return;
        }
        // 主校验失败后探测对向 DI（D <-> I），精准区分国内外运单错用
        String oppositeDi = "I".equalsIgnoreCase(di) ? "D" : "I";
        InternalServiceContracts.AwbValidateRequest probeReq = new InternalServiceContracts.AwbValidateRequest();
        probeReq.setTenantId(tenantId);
        probeReq.setAwbPrefix(awbPrefix);
        probeReq.setAwbNo(awbNo);
        probeReq.setAgentSixCode(agentSixCode);
        probeReq.setDi(oppositeDi);
        R<InternalServiceContracts.AwbValidateResult> probeResp = pricingClient.validateAwb(tenantId, probeReq);
        if (probeResp != null && probeResp.getCode() == 200 && probeResp.getData() != null && probeResp.getData().isValid()) {
            if ("I".equalsIgnoreCase(oppositeDi)) {
                throw new BusinessException(400, "BOOKING_AWB_INTERNATIONAL_ONLY: 运单 " + awbPrefix + "-" + awbNo + " 仅限国际订舱使用");
            }
            throw new BusinessException(400, "BOOKING_AWB_DOMESTIC_ONLY: 运单 " + awbPrefix + "-" + awbNo + " 仅限国内订舱使用");
        }
        String msg = resp != null && StringUtils.hasText(resp.getMessage())
                ? resp.getMessage() : "BOOKING_NO_PERMISSION_AWB: 112 运单票证归属校验失败";
        throw new BusinessException(resp != null && resp.getCode() >= 400 ? resp.getCode() : 400, msg);
    }

    /** 3.5 代理人-大客户 VIP 授权校验 */
    @Component
    public static class ParticipantVipHandler implements BookingValidationHandler {
        private final BookingMasterConfigService masterConfigService;

        public ParticipantVipHandler() {
            this(null);
        }

        @Autowired
        public ParticipantVipHandler(BookingMasterConfigService masterConfigService) {
            this.masterConfigService = masterConfigService;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            if (masterConfigService == null || req == null || !StringUtils.hasText(req.getVipParticipantCode())) {
                return;
            }
            boolean ok = masterConfigService.isVipAuthorized(
                    req.getOwnParticipantCode(), req.getVipParticipantCode(), req.getDi(), req.getOrigin());
            if (!ok) {
                throw new BusinessException(403, "代理人 " + req.getOwnParticipantCode()
                        + " 未获大客户 VIP[" + req.getVipParticipantCode() + "] 订舱授权");
            }
        }
    }

    /** 4. 整板整箱 BUP 授权与国际 BUP 禁 PGA 校验（由 sphcd 含 BUP 或 uldFlag=Y 触发，国际校验 reqUld + LicenseAgreement） */
    @Component
    public static class BupAuthorizationHandler implements BookingValidationHandler {
        private final BookingMasterConfigService masterConfigService;

        public BupAuthorizationHandler() {
            this(null);
        }

        @Autowired
        public BupAuthorizationHandler(BookingMasterConfigService masterConfigService) {
            this.masterConfigService = masterConfigService;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            boolean isBup = containsBupSph(req.getSphcd()) || "Y".equalsIgnoreCase(req.getUldFlag());
            if (!isBup) {
                return;
            }
            boolean isInter = "I".equalsIgnoreCase(req.getDi());
            List<BookingCoreDtos.SegmentInput> activeSegs = req.getSegments() == null ? List.of() : req.getSegments().stream()
                    .filter(s -> !"DEL".equalsIgnoreCase(s.getActionFlag()))
                    .toList();

            boolean hasAnyLicense = (masterConfigService == null);
            for (BookingCoreDtos.SegmentInput seg : activeSegs) {
                if (isInter && (containsPga(seg.getReqUld()) || containsPga(seg.getBlnUld()))) {
                    throw new BusinessException(400, "国际整板整箱(BUP)订舱禁止在申请板箱(reqUld)中使用 PGA 板型");
                }
                if (!hasAnyLicense && masterConfigService.hasValidBupLicense(
                        req.getOwnParticipantCode(), seg.getCarrierCode(),
                        seg.getDepAirportCode(), seg.getArrAirportCode(), seg.getFlightDate())) {
                    hasAnyLicense = true;
                }
            }
            if (containsBupSph(req.getSphcd()) && !hasAnyLicense && !activeSegs.isEmpty()) {
                throw new BusinessException(403, "代理人 " + req.getOwnParticipantCode()
                        + " 无生效的整板整箱(BUP)协议授权(bkg_license_agreement)");
            }
        }

        private boolean containsPga(List<String> ulds) {
            return ulds != null && ulds.stream().anyMatch(u -> u != null && u.toUpperCase(Locale.ROOT).contains("PGA"));
        }
    }

    /** 5. 国际货物描述英文字符校验 */
    @Component
    public static class InternationalCargoDescHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            if (!"I".equalsIgnoreCase(req.getDi())) {
                return;
            }
            String desc = req.getCargoDesc();
            if (!StringUtils.hasText(desc) || !desc.chars().allMatch(c -> c >= 32 && c <= 126)) {
                throw new BusinessException(400, "国际订舱货物品名描述(cargoDesc)仅允许标准英文 ASCII 字符");
            }
        }
    }

    /** 6. 航段防重校验（跳过 DEL 与 UU 状态航段） */
    @Component
    public static class SegmentDuplicateHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            Map<Long, BkgSegment> dbMap = ctx.getExistingSegments() == null ? Map.of()
                    : ctx.getExistingSegments().stream()
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity(), (a, b) -> a));
            Set<String> seen = new HashSet<>();
            for (BookingCoreDtos.SegmentInput seg : ctx.getSaveRequest().getSegments()) {
                if ("DEL".equalsIgnoreCase(seg.getActionFlag())) {
                    continue;
                }
                if (seg.getId() != null) {
                    BkgSegment db = dbMap.get(seg.getId());
                    if (db != null && "UU".equalsIgnoreCase(db.getStatus())) {
                        continue;
                    }
                }
                String key = (seg.getCarrierCode() + "|" + seg.getFlightNo() + "|" + seg.getFlightDate()
                        + "|" + seg.getDepAirportCode() + "|" + seg.getArrAirportCode()).toUpperCase(Locale.ROOT);
                if (!seen.add(key)) {
                    throw new BusinessException(400, "订舱包含重复航段: " + seg.getCarrierCode() + seg.getFlightNo()
                            + " " + seg.getDepAirportCode() + "-" + seg.getArrAirportCode());
                }
            }
        }
    }

    /** 7. 航段运量分组校验：按 (dep, arr) 分组（排除 DEL 与 UU），每组汇总 <= 主表且始发站存在有效航段 */
    @Component
    public static class CapacitySumHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            Map<Long, BkgSegment> dbMap = ctx.getExistingSegments() == null ? Map.of()
                    : ctx.getExistingSegments().stream()
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity(), (a, b) -> a));

            List<BookingCoreDtos.SegmentInput> active = req.getSegments().stream()
                    .filter(s -> !"DEL".equalsIgnoreCase(s.getActionFlag()))
                    .filter(s -> {
                        if (s.getId() == null) {
                            return true;
                        }
                        BkgSegment db = dbMap.get(s.getId());
                        return db == null || !"UU".equalsIgnoreCase(db.getStatus());
                    })
                    .toList();

            String origin = req.getOrigin().trim().toUpperCase(Locale.ROOT);
            boolean hasOrigin = active.stream().anyMatch(s -> origin.equalsIgnoreCase(s.getDepAirportCode()));
            if (!hasOrigin) {
                throw new BusinessException(400, "订舱必须至少包含一条从始发站 " + origin + " 出发的有效航段");
            }

            Map<String, List<BookingCoreDtos.SegmentInput>> grouped = active.stream()
                    .collect(Collectors.groupingBy(s ->
                            (s.getDepAirportCode().trim() + "-" + s.getArrAirportCode().trim()).toUpperCase(Locale.ROOT)));

            for (Map.Entry<String, List<BookingCoreDtos.SegmentInput>> entry : grouped.entrySet()) {
                int sumPcs = entry.getValue().stream().mapToInt(BookingCoreDtos.SegmentInput::getReqPieces).sum();
                BigDecimal sumW = entry.getValue().stream().map(BookingCoreDtos.SegmentInput::getReqWeight)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal sumV = entry.getValue().stream().map(BookingCoreDtos.SegmentInput::getReqVolume)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                if (sumPcs > req.getPieces() || sumW.compareTo(req.getWeight()) > 0 || sumV.compareTo(req.getVolume()) > 0) {
                    throw new BusinessException(400, "航段组 [" + entry.getKey() + "] 件数/重量/体积汇总不得超过订舱主表申报量");
                }
            }
        }
    }

    /** 8. 国际中转尺寸必填校验 */
    @Component
    public static class InternationalTransitDimsHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            boolean hasTransit = StringUtils.hasText(req.getTransfer1())
                    || req.getSegments().stream().filter(s -> !"DEL".equalsIgnoreCase(s.getActionFlag())).count() > 1;
            if ("I".equalsIgnoreCase(req.getDi()) && hasTransit && !StringUtils.hasText(req.getDimsDesc())) {
                throw new BusinessException(400, "国际中转订舱必须填写货物尺寸描述(dimsDesc)");
            }
        }
    }

    /** 9. 动态航班存在未取消 + RFS 禁板箱 + 双层禁运匹配 + PDM 产品准入校验（异常优雅降级 + 锁定非 NN NOR 段） */
    @Component
    @RequiredArgsConstructor
    public static class FlightSegmentAndEmbargoHandler implements BookingValidationHandler {
        private final FlightInternalClient flightInternalClient;
        private final PricingInternalClient pricingInternalClient;
        private final BookingRuleService bookingRuleService;

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            Map<Long, BkgSegment> dbMap = ctx.getExistingSegments() == null ? Map.of()
                    : ctx.getExistingSegments().stream()
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity(), (a, b) -> a));

            List<String> voyageFlights = new ArrayList<>();
            List<String> allAirports = new ArrayList<>();
            allAirports.add(req.getOrigin().toUpperCase(Locale.ROOT));
            allAirports.add(req.getDest().toUpperCase(Locale.ROOT));

            for (BookingCoreDtos.SegmentInput seg : req.getSegments()) {
                if ("DEL".equalsIgnoreCase(seg.getActionFlag())) {
                    continue;
                }
                // 修改场景同步 DB 原态：已处于 UU 的旧航段跳过动态和禁运复检
                BkgSegment dbSeg = seg.getId() != null ? dbMap.get(seg.getId()) : null;
                if (dbSeg != null && "UU".equalsIgnoreCase(dbSeg.getStatus())) {
                    continue;
                }

                String carrier = seg.getCarrierCode().trim().toUpperCase(Locale.ROOT);
                String flightNo = seg.getFlightNo().trim();
                String dep = seg.getDepAirportCode().trim().toUpperCase(Locale.ROOT);
                String arr = seg.getArrAirportCode().trim().toUpperCase(Locale.ROOT);
                allAirports.add(dep);
                allAirports.add(arr);
                voyageFlights.add(carrier + flightNo);

                R<InternalServiceContracts.DynamicLegDTO> legResp = flightInternalClient.getDynamicByKey(
                        ctx.getTenantId(), ctx.getTenantId(), carrier, flightNo, seg.getFlightDate(), dep, arr);
                InternalServiceContracts.DynamicLegDTO leg = (legResp != null && legResp.getCode() == 200) ? legResp.getData() : null;
                if (leg == null) {
                    throw new BusinessException(400, "动态航班航段不存在: " + carrier + flightNo + " " + seg.getFlightDate() + " " + dep + "-" + arr);
                }
                if ("CANCEL".equalsIgnoreCase(leg.getFlightStatus())) {
                    throw new BusinessException(400, "目标航班已取消，禁止订舱: " + carrier + flightNo);
                }
                seg.setActype(leg.getActype());
                if (seg.getStd() == null) {
                    seg.setStd(leg.getPlanDepTimeLc());
                }
                String legKey = carrier + "|" + flightNo + "|" + seg.getFlightDate() + "|" + dep + "|" + arr;
                ctx.getResolvedLegs().put(legKey, leg);

                if ("RFS".equalsIgnoreCase(leg.getActype()) && hasUld(seg)) {
                    throw new BusinessException(400, "卡班(RFS)航段禁止申请整板整箱(ULD)");
                }

                BookingSpaceDtos.EmbargoMatchQuery embargoQuery = new BookingSpaceDtos.EmbargoMatchQuery();
                embargoQuery.setAirportCodes(allAirports);
                embargoQuery.setCarrierCode(carrier);
                embargoQuery.setFlightNo(flightNo);
                embargoQuery.setActype(leg.getActype());
                embargoQuery.setAircraftNo(leg.getAircraftNo());
                embargoQuery.setCommodityCode(req.getCommodityCode());
                embargoQuery.setSphcd(req.getSphcd());
                embargoQuery.setFlightDate(seg.getFlightDate());
                bookingRuleService.doMatchEmbargo(embargoQuery);
            }

            if (StringUtils.hasText(req.getProductCode())) {
                try {
                    InternalServiceContracts.ProductValidateRequest pv = new InternalServiceContracts.ProductValidateRequest();
                    pv.setTenantId(ctx.getTenantId());
                    pv.setProductCode(req.getProductCode().trim());
                    pv.setCommodityCode(req.getCommodityCode());
                    pv.setSphcd(req.getSphcd());
                    pv.setVoyageFlights(voyageFlights);
                    R<InternalServiceContracts.ProductValidateResult> pvResp =
                            pricingInternalClient.validateProduct(ctx.getTenantId(), pv);
                    if (pvResp == null || pvResp.getCode() != 200 || pvResp.getData() == null || !pvResp.getData().isValid()) {
                        String msg = (pvResp != null && pvResp.getData() != null)
                                ? pvResp.getData().getMessage() : "产品准入校验失败";
                        throw new BusinessException(400, msg);
                    }
                } catch (BusinessException be) {
                    throw be;
                } catch (Exception ex) {
                    log.warn("PDM 产品准入远程校验异常，执行优雅降级放行: product={}, err={}", req.getProductCode(), ex.getMessage());
                }
            }
        }

        private boolean hasUld(BookingCoreDtos.SegmentInput seg) {
            return (seg.getReqUld() != null && !seg.getReqUld().isEmpty())
                    || (seg.getUdp() != null && seg.getUdp() > 0)
                    || (seg.getMdp() != null && seg.getMdp() > 0)
                    || (seg.getLdp() != null && seg.getLdp() > 0)
                    || (seg.getLdc() != null && seg.getLdc() > 0);
        }
    }

    /** 10. 禁止全卡班（RFS）订舱 */
    @Component
    public static class TruckOnlyRejectHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            List<BookingCoreDtos.SegmentInput> active = ctx.getSaveRequest().getSegments().stream()
                    .filter(s -> !"DEL".equalsIgnoreCase(s.getActionFlag()))
                    .toList();
            if (active.isEmpty()) {
                throw new BusinessException(400, "有效航段不能为空");
            }
            boolean allTruck = active.stream().allMatch(s -> "RFS".equalsIgnoreCase(s.getActype()));
            if (allTruck) {
                throw new BusinessException(400, "订舱有效航段不允许全部为卡班(RFS)");
            }
        }
    }

    /** 11. 销售政策必填 + 本地开关 + 外部运价交集（受 SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION 切换） */
    @Component
    public static class SalesPolicyAvailabilityHandler implements BookingValidationHandler {
        private final BkgFlightQuotaMapper quotaMapper;
        private final BkgFlightSpSaleMapper spSaleMapper;
        private final BookingConfigFlagService configFlagService;
        private final PricingInternalClient pricingInternalClient;

        public SalesPolicyAvailabilityHandler(BkgFlightQuotaMapper quotaMapper, BkgFlightSpSaleMapper spSaleMapper) {
            this(quotaMapper, spSaleMapper, null, null);
        }

        @Autowired
        public SalesPolicyAvailabilityHandler(BkgFlightQuotaMapper quotaMapper,
                                              BkgFlightSpSaleMapper spSaleMapper,
                                              BookingConfigFlagService configFlagService,
                                              PricingInternalClient pricingInternalClient) {
            this.quotaMapper = quotaMapper;
            this.spSaleMapper = spSaleMapper;
            this.configFlagService = configFlagService;
            this.pricingInternalClient = pricingInternalClient;
        }

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            String defaultPolicy = req.getSalesPolicyCode();
            Map<Long, BkgSegment> dbMap = ctx.getExistingSegments() == null ? Map.of()
                    : ctx.getExistingSegments().stream()
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity(), (a, b) -> a));

            Set<String> externalAllowed = null;
            boolean needExternal = pricingInternalClient != null
                    && (configFlagService == null || !configFlagService.isEnabled(BookingSpaceDtos.FLAG_SALES_POLICY_EXTERNAL));

            for (BookingCoreDtos.SegmentInput seg : req.getSegments()) {
                if ("DEL".equalsIgnoreCase(seg.getActionFlag()) || "RFS".equalsIgnoreCase(seg.getActype())) {
                    continue;
                }
                // NOR 已确认非 NN 段锁定跳过政策重检
                BkgSegment db = seg.getId() != null ? dbMap.get(seg.getId()) : null;
                if (db != null && !"NN".equalsIgnoreCase(db.getStatus())) {
                    continue;
                }

                String policy = StringUtils.hasText(seg.getSalesPolicyCode()) ? seg.getSalesPolicyCode() : defaultPolicy;
                if (!StringUtils.hasText(policy)) {
                    throw new BusinessException(400, "非卡班(RFS)航段必须指定销售政策(salesPolicyCode): "
                            + seg.getCarrierCode() + seg.getFlightNo());
                }
                String normPolicy = policy.trim().toUpperCase(Locale.ROOT);
                BkgFlightQuota quota = quotaMapper.selectOne(new LambdaQueryWrapper<BkgFlightQuota>()
                        .eq(BkgFlightQuota::getCarrierCode, seg.getCarrierCode().toUpperCase(Locale.ROOT))
                        .eq(BkgFlightQuota::getFlightNo, seg.getFlightNo().trim())
                        .eq(BkgFlightQuota::getFlightDate, seg.getFlightDate())
                        .eq(BkgFlightQuota::getDepAirportCode, seg.getDepAirportCode().toUpperCase(Locale.ROOT))
                        .eq(BkgFlightQuota::getArrAirportCode, seg.getArrAirportCode().toUpperCase(Locale.ROOT))
                        .last("LIMIT 1"));
                if (quota == null) {
                    throw new BusinessException(400, "航班尚未初始化舱位配额，不可订舱: " + seg.getCarrierCode() + seg.getFlightNo());
                }
                Long openCount = spSaleMapper.selectCount(new LambdaQueryWrapper<BkgFlightSpSale>()
                        .eq(BkgFlightSpSale::getFlightQuotaId, quota.getId())
                        .eq(BkgFlightSpSale::getSalesPolicyCode, normPolicy)
                        .eq(BkgFlightSpSale::getStatus, "OPEN"));
                if (openCount == null || openCount == 0) {
                    throw new BusinessException(400, "航段 " + seg.getCarrierCode() + seg.getFlightNo()
                            + " 未开放销售政策: " + normPolicy);
                }

                if (needExternal) {
                    if (externalAllowed == null) {
                        InternalServiceContracts.SalesPolicyMatchQuery mq = new InternalServiceContracts.SalesPolicyMatchQuery();
                        mq.setTenantId(ctx.getTenantId());
                        mq.setOrigin(req.getOrigin().toUpperCase(Locale.ROOT));
                        mq.setDest(req.getDest().toUpperCase(Locale.ROOT));
                        mq.setDi(StringUtils.hasText(req.getDi()) ? req.getDi().toUpperCase(Locale.ROOT) : "D");
                        mq.setAgentSixCode(StringUtils.hasText(req.getAccAgentCode()) ? req.getAccAgentCode() : req.getOwnParticipantCode());
                        mq.setVipCode(req.getVipParticipantCode());
                        mq.setProductCode(req.getProductCode());
                        mq.setFlightDate(seg.getFlightDate());
                        R<List<String>> extResp = pricingInternalClient.matchSalesPolicies(ctx.getTenantId(), mq);
                        externalAllowed = (extResp != null && extResp.getCode() == 200 && extResp.getData() != null)
                                ? extResp.getData().stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).collect(Collectors.toSet())
                                : Set.of();
                    }
                    if (!externalAllowed.contains(normPolicy)) {
                        throw new BusinessException(400, "销售政策 " + normPolicy + " 未通过外部运价适用范围校验");
                    }
                }
            }
        }
    }

    /** 12. 多航段中转衔接时间校验（按 [origin, transfer1..3, dest] 排序 + 同段分批取最晚 flightDate 去重，永不跳过） */
    @Component
    @RequiredArgsConstructor
    public static class TransitConnectionHandler implements BookingValidationHandler {
        private final FlightInternalClient flightInternalClient;

        @Override
        public void validate(BookingValidationContext ctx) {
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            List<BookingCoreDtos.SegmentInput> active = req.getSegments().stream()
                    .filter(s -> !"DEL".equalsIgnoreCase(s.getActionFlag()))
                    .toList();
            if (active.size() <= 1) {
                return;
            }
            List<String> routeOrder = buildRouteOrder(req.getOrigin(), req.getTransfer1(),
                    req.getTransfer2(), req.getTransfer3(), req.getDest());

            // 按 (dep, arr) 去重分批订舱：同起降段保留最晚 flightDate
            Map<String, BookingCoreDtos.SegmentInput> dedupByRoute = new LinkedHashMap<>();
            for (BookingCoreDtos.SegmentInput seg : active) {
                String key = (seg.getDepAirportCode().trim() + "-" + seg.getArrAirportCode().trim()).toUpperCase(Locale.ROOT);
                BookingCoreDtos.SegmentInput existing = dedupByRoute.get(key);
                if (existing == null || (seg.getFlightDate() != null && existing.getFlightDate() != null
                        && seg.getFlightDate().isAfter(existing.getFlightDate()))) {
                    dedupByRoute.put(key, seg);
                }
            }
            if (dedupByRoute.size() <= 1) {
                return;
            }

            List<BookingCoreDtos.SegmentInput> ordered = dedupByRoute.values().stream()
                    .sorted(Comparator.comparingInt(s -> routeIndex(routeOrder, s.getDepAirportCode())))
                    .toList();

            List<InternalServiceContracts.TransitLegItem> items = new ArrayList<>();
            for (BookingCoreDtos.SegmentInput seg : ordered) {
                String legKey = (seg.getCarrierCode() + "|" + seg.getFlightNo() + "|" + seg.getFlightDate()
                        + "|" + seg.getDepAirportCode() + "|" + seg.getArrAirportCode()).toUpperCase(Locale.ROOT);
                InternalServiceContracts.DynamicLegDTO leg = ctx.getResolvedLegs().get(legKey);
                if (leg == null) {
                    continue;
                }
                InternalServiceContracts.TransitLegItem item = new InternalServiceContracts.TransitLegItem();
                item.setDepAirportCode(leg.getDepAirportCode());
                item.setArrAirportCode(leg.getArrAirportCode());
                item.setDi(leg.getDi());
                item.setPlanDepTimeLc(leg.getPlanDepTimeLc());
                item.setPlanArrTimeLc(leg.getPlanArrTimeLc());
                items.add(item);
            }
            if (items.size() <= 1) {
                return;
            }
            InternalServiceContracts.TransitValidateRequest tv = new InternalServiceContracts.TransitValidateRequest();
            tv.setTenantId(ctx.getTenantId());
            tv.setLegs(items);
            R<InternalServiceContracts.TransitValidateResult> resp =
                    flightInternalClient.validateTransit(ctx.getTenantId(), tv);
            if (resp == null || resp.getCode() != 200 || resp.getData() == null || !resp.getData().isValid()) {
                String msg = (resp != null && resp.getData() != null)
                        ? resp.getData().getMessage() : "多航段中转衔接时间校验不通过";
                throw new BusinessException(400, msg);
            }
        }
    }

    /** 构造 [origin, transfer1, transfer2, transfer3, dest] 顺序节点表 */
    public static List<String> buildRouteOrder(String origin, String t1, String t2, String t3, String dest) {
        List<String> nodes = new ArrayList<>();
        for (String n : List.of(
                origin != null ? origin : "",
                t1 != null ? t1 : "",
                t2 != null ? t2 : "",
                t3 != null ? t3 : "",
                dest != null ? dest : "")) {
            if (StringUtils.hasText(n)) {
                nodes.add(n.trim().toUpperCase(Locale.ROOT));
            }
        }
        return nodes;
    }

    public static int routeIndex(List<String> routeOrder, String airportCode) {
        if (airportCode == null) {
            return 99;
        }
        int idx = routeOrder.indexOf(airportCode.trim().toUpperCase(Locale.ROOT));
        return idx >= 0 ? idx : 99;
    }

    // ==================== Update 前置 4 锁 ====================

    /** 修改前置 1：原订舱必须存在 */
    @Component
    public static class UpdateDataPresenceHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            if (ctx.getExistingReservation() == null) {
                throw new BusinessException(404, "待修改的订舱记录不存在");
            }
        }
    }

    /** 修改前置 2：严禁通过修改接口新增、删除或篡改运单号 */
    @Component
    public static class UpdateAwbConsistencyHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            BkgReservation db = ctx.getExistingReservation();
            BookingCoreDtos.BookingSaveRequest req = ctx.getSaveRequest();
            if (!Objects.equals(norm(db.getAwbPrefix()), norm(req.getAwbPrefix()))
                    || !Objects.equals(norm(db.getAwbNo()), norm(req.getAwbNo()))) {
                throw new BusinessException(400, "修改订舱严禁新增、删除或变更运单号");
            }
        }

        private String norm(String s) {
            return StringUtils.hasText(s) ? s.trim() : null;
        }
    }

    /** 修改前置 3：请求航段清单不得遗漏数据库已有航段 */
    @Component
    public static class UpdateSegmentContainmentHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            if (ctx.getExistingSegments() == null || ctx.getExistingSegments().isEmpty()) {
                return;
            }
            Set<Long> reqIds = ctx.getSaveRequest().getSegments().stream()
                    .map(BookingCoreDtos.SegmentInput::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            for (BkgSegment dbSeg : ctx.getExistingSegments()) {
                if (!reqIds.contains(dbSeg.getId())) {
                    throw new BusinessException(400, "修改订舱不得遗漏原航段 ID: " + dbSeg.getId());
                }
            }
        }
    }

    /** 修改前置 4：同步 DB 原态防篡改，已确认 SS 航段不可标 DEL 且不可改销售政策 */
    @Component
    public static class UpdateConfirmedSegmentLockHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            if (ctx.getExistingSegments() == null) {
                return;
            }
            Map<Long, BkgSegment> dbMap = ctx.getExistingSegments().stream()
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity()));
            for (BookingCoreDtos.SegmentInput seg : ctx.getSaveRequest().getSegments()) {
                if (seg.getId() == null) {
                    continue;
                }
                BkgSegment db = dbMap.get(seg.getId());
                if (db == null) {
                    continue;
                }
                if ("SS".equals(db.getStatus())) {
                    if ("DEL".equalsIgnoreCase(seg.getActionFlag())) {
                        throw new BusinessException(409, "已确认(SS)航段禁止在修改中删除，请走订舱变更审批");
                    }
                    if (StringUtils.hasText(seg.getSalesPolicyCode())
                            && StringUtils.hasText(db.getSalesPolicyCode())
                            && !db.getSalesPolicyCode().equalsIgnoreCase(seg.getSalesPolicyCode().trim())) {
                        throw new BusinessException(409, "已确认(SS)航段禁止直接修改销售政策，请提交销售政策变更申请");
                    }
                }
            }
        }
    }

    // ==================== Delete 2 步 ====================

    /** 删除 1：订舱存在性校验 */
    @Component
    public static class DeleteDataPresenceHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            if (ctx.getExistingReservation() == null) {
                throw new BusinessException(404, "待删除的订舱记录不存在");
            }
        }
    }

    /** 删除 2：存在 SS 已确认航段禁止直接删除 */
    @Component
    public static class DeleteConfirmedSegmentHandler implements BookingValidationHandler {
        @Override
        public void validate(BookingValidationContext ctx) {
            if (ctx.getExistingSegments() == null) {
                return;
            }
            boolean hasConfirmed = ctx.getExistingSegments().stream()
                    .anyMatch(s -> "SS".equals(s.getStatus()));
            if (hasConfirmed) {
                throw new BusinessException(409, "订舱包含已确认(SS)航段，禁止直接删除，请先退舱(UU)");
            }
        }
    }
}
