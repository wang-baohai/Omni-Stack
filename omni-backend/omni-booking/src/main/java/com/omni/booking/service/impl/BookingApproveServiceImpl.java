package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.config.BookingAsyncConfig;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgCbaFlightRemark;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgPullGoodsItem;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgCbaFlightRemarkMapper;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.security.BookingSystemScope;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.service.BookingRuleService;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidator;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.booking.validation.ValidationScenario;
import com.omni.booking.validation.ValidationSkips;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * 批舱作业台、双轨批量批复、批量改备注与航班转订父子双向联动服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
public class BookingApproveServiceImpl implements BookingApproveService {

    private final BkgFlightQuotaMapper quotaMapper;
    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BkgCbaFlightRemarkMapper cbaRemarkMapper;
    private final BkgPullGoodsItemMapper pullGoodsItemMapper;
    private final FlightInternalClient flightInternalClient;
    private final PricingInternalClient pricingInternalClient;
    private final BookingRuleService bookingRuleService;
    private final FlightDepartureGuard departureGuard;
    private final BookingValidator bookingValidator;
    private final SingleApproveTxService singleApproveTxService;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;
    private final Executor bookingApproveExecutor;

    /** 显式构造注入有界批舱线程池 */
    public BookingApproveServiceImpl(
            BkgFlightQuotaMapper quotaMapper,
            BkgReservationMapper reservationMapper,
            BkgSegmentMapper segmentMapper,
            BkgCbaFlightRemarkMapper cbaRemarkMapper,
            BkgPullGoodsItemMapper pullGoodsItemMapper,
            FlightInternalClient flightInternalClient,
            PricingInternalClient pricingInternalClient,
            BookingRuleService bookingRuleService,
            FlightDepartureGuard departureGuard,
            BookingValidator bookingValidator,
            SingleApproveTxService singleApproveTxService,
            ReliableMessageRelay reliableMessageRelay,
            ObjectMapper objectMapper,
            @Qualifier(BookingAsyncConfig.BOOKING_APPROVE_EXECUTOR) Executor bookingApproveExecutor) {
        this.quotaMapper = quotaMapper;
        this.reservationMapper = reservationMapper;
        this.segmentMapper = segmentMapper;
        this.cbaRemarkMapper = cbaRemarkMapper;
        this.pullGoodsItemMapper = pullGoodsItemMapper;
        this.flightInternalClient = flightInternalClient;
        this.pricingInternalClient = pricingInternalClient;
        this.bookingRuleService = bookingRuleService;
        this.departureGuard = departureGuard;
        this.bookingValidator = bookingValidator;
        this.singleApproveTxService = singleApproveTxService;
        this.reliableMessageRelay = reliableMessageRelay;
        this.objectMapper = objectMapper;
        this.bookingApproveExecutor = bookingApproveExecutor;
    }

    /** {@inheritDoc} */
    @Override
    public BookingWorkbenchDtos.ApproveFlightQuotaSummaryVO getApproveFlightQuota(
            String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode, String arrAirportCode) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String carrier = upper(carrierCode);
        String flt = flightNo.trim();
        String dep = upper(depAirportCode);
        String arr = upper(arrAirportCode);

        // 5 块信息通过有界线程池并发装填，3 秒超时降级不拖垮主接口
        CompletableFuture<BkgFlightQuota> fQuota = CompletableFuture.supplyAsync(() ->
                BookingSystemScope.runAsSystem(tenantId, () -> quotaMapper.selectOne(new LambdaQueryWrapper<BkgFlightQuota>()
                        .eq(BkgFlightQuota::getCarrierCode, carrier)
                        .eq(BkgFlightQuota::getFlightNo, flt)
                        .eq(BkgFlightQuota::getFlightDate, flightDate)
                        .eq(BkgFlightQuota::getDepAirportCode, dep)
                        .eq(BkgFlightQuota::getArrAirportCode, arr)
                        .last("LIMIT 1"))), bookingApproveExecutor);

        CompletableFuture<List<BkgSegment>> fSegments = CompletableFuture.supplyAsync(() ->
                BookingSystemScope.runAsSystem(tenantId, () -> segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                        .eq(BkgSegment::getCarrierCode, carrier)
                        .eq(BkgSegment::getFlightNo, flt)
                        .eq(BkgSegment::getFlightDate, flightDate)
                        .eq(BkgSegment::getDepAirportCode, dep)
                        .eq(BkgSegment::getArrAirportCode, arr))), bookingApproveExecutor);

        CompletableFuture<BkgCbaFlightRemark> fRemark = CompletableFuture.supplyAsync(() ->
                BookingSystemScope.runAsSystem(tenantId, () -> cbaRemarkMapper.selectOne(new LambdaQueryWrapper<BkgCbaFlightRemark>()
                        .eq(BkgCbaFlightRemark::getCarrierCode, carrier)
                        .eq(BkgCbaFlightRemark::getFlightNo, flt)
                        .eq(BkgCbaFlightRemark::getFlightDate, flightDate)
                        .eq(BkgCbaFlightRemark::getOrigin, dep)
                        .last("LIMIT 1"))), bookingApproveExecutor);

        CompletableFuture<InternalServiceContracts.FlightCostDTO> fCost = CompletableFuture.supplyAsync(() -> {
            try {
                R<InternalServiceContracts.FlightCostDTO> r =
                        pricingInternalClient.queryFlightCost(tenantId, tenantId, carrier, flt, flightDate, dep);
                return (r != null && r.getCode() == 200) ? r.getData() : null;
            } catch (Exception ex) {
                log.warn("并发获取航班成本超时或降级: {}{}, err={}", carrier, flt, ex.getMessage());
                return null;
            }
        }, bookingApproveExecutor);

        CompletableFuture<BigDecimal> fPullFee = CompletableFuture.supplyAsync(() ->
                BookingSystemScope.runAsSystem(tenantId, () -> {
                    List<BkgPullGoodsItem> items = pullGoodsItemMapper.selectList(new LambdaQueryWrapper<BkgPullGoodsItem>()
                            .eq(BkgPullGoodsItem::getRepCarrierCode, carrier)
                            .eq(BkgPullGoodsItem::getRepFlightNo, flt)
                            .eq(BkgPullGoodsItem::getRepFlightDate, flightDate)
                            .eq(BkgPullGoodsItem::getDepAirportCode, dep));
                    return items.stream().map(i -> i.getFee() != null ? i.getFee() : BigDecimal.ZERO)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                }), bookingApproveExecutor);

        try {
            CompletableFuture.allOf(fQuota, fSegments, fRemark, fCost, fPullFee).get(3, TimeUnit.SECONDS);
        } catch (Exception ex) {
            log.warn("批舱聚合看板并发查询部分超时，启用降级组装: {}{}, err={}", carrier, flt, ex.getMessage());
        }

        BkgFlightQuota quota = getNowQuietly(fQuota, null);
        List<BkgSegment> segs = getNowQuietly(fSegments, List.of());
        BkgCbaFlightRemark cbaRemark = getNowQuietly(fRemark, null);
        InternalServiceContracts.FlightCostDTO costDto = getNowQuietly(fCost, null);
        BigDecimal pullFee = getNowQuietly(fPullFee, BigDecimal.ZERO);

        InternalServiceContracts.PayloadResolveDTO payload = null;
        if (quota != null && quota.getDynamicLegId() != null) {
            try {
                R<InternalServiceContracts.PayloadResolveDTO> pr =
                        flightInternalClient.resolvePayload(tenantId, tenantId, quota.getDynamicLegId());
                if (pr != null && pr.getCode() == 200) {
                    payload = pr.getData();
                }
            } catch (Exception ex) {
                log.warn("解析航班业载降级: legId={}", quota.getDynamicLegId());
            }
        }

        BigDecimal maxW = quota != null && quota.getMaxWeight() != null ? quota.getMaxWeight() : BigDecimal.ZERO;
        BigDecimal maxV = quota != null && quota.getMaxVolume() != null ? quota.getMaxVolume() : BigDecimal.ZERO;
        BigDecimal ssW = BigDecimal.ZERO;
        BigDecimal ssV = BigDecimal.ZERO;
        BigDecimal nnW = BigDecimal.ZERO;
        BigDecimal nnV = BigDecimal.ZERO;
        BigDecimal bookingRevenue = BigDecimal.ZERO;

        for (BkgSegment s : segs) {
            // 仅汇总主票或独立有运单（避免无转有父子重复统计）
            if (s.getParentSegmentId() != null) {
                continue;
            }
            if ("SS".equals(s.getStatus())) {
                ssW = ssW.add(zero(s.getCfmWeight()));
                ssV = ssV.add(zero(s.getCfmVolume()));
                bookingRevenue = bookingRevenue.add(zero(s.getFee()));
            } else if ("NN".equals(s.getStatus())) {
                nnW = nnW.add(zero(s.getReqWeight()));
                nnV = nnV.add(zero(s.getReqVolume()));
            }
        }

        BigDecimal totalRevenue = bookingRevenue.add(pullFee);
        BigDecimal slmCostYuan = costDto != null && StringUtils.hasText(costDto.getChargeSubtotalDisplay())
                ? new BigDecimal(costDto.getChargeSubtotalDisplay()).multiply(BigDecimal.valueOf(10000))
                : BigDecimal.ZERO;
        BigDecimal margin = totalRevenue.subtract(slmCostYuan);

        boolean departed = departureGuard.isFlightDeparted(tenantId, carrier, flt, flightDate, dep, arr);
        boolean charter = bookingRuleService.isCharterFlight(carrier, flt, dep, arr, flightDate);

        return new BookingWorkbenchDtos.ApproveFlightQuotaSummaryVO(
                quota != null ? quota.getId() : null,
                carrier, flt, flightDate, dep, arr,
                quota != null ? quota.getActype() : null,
                fmt3(maxW), fmt3(maxV),
                payload != null ? payload.getPassengerNum() : 0,
                payload != null ? payload.getBaggageWeight() : "0.000",
                payload != null ? payload.getBaggageVolume() : "0.000",
                fmt3(ssW), fmt3(ssV), fmt3(nnW), fmt3(nnV),
                fmt3(maxW.subtract(ssW)), fmt3(maxV.subtract(ssV)),
                costDto != null ? costDto.getChargeSubtotalDisplay() : "0.0",
                fmt4(bookingRevenue), fmt4(pullFee), fmt4(margin),
                cbaRemark != null ? cbaRemark.getRemark() : null,
                departed, charter);
    }

    /** {@inheritDoc} */
    @Override
    public BookingWorkbenchDtos.ApproveFivePanelVO getApproveFivePanel(
            String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode, String arrAirportCode) {
        BookingWorkbenchDtos.ApproveFlightQuotaSummaryVO summary = getApproveFlightQuota(
                carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode);
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String carrier = upper(carrierCode);
        String flt = flightNo.trim();
        String dep = upper(depAirportCode);
        String arr = upper(arrAirportCode);

        BkgFlightQuota quota = quotaMapper.selectOne(new LambdaQueryWrapper<BkgFlightQuota>()
                .eq(BkgFlightQuota::getCarrierCode, carrier)
                .eq(BkgFlightQuota::getFlightNo, flt)
                .eq(BkgFlightQuota::getFlightDate, flightDate)
                .eq(BkgFlightQuota::getDepAirportCode, dep)
                .eq(BkgFlightQuota::getArrAirportCode, arr)
                .last("LIMIT 1"));

        List<BkgSegment> segs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getCarrierCode, carrier)
                .eq(BkgSegment::getFlightNo, flt)
                .eq(BkgSegment::getFlightDate, flightDate)
                .eq(BkgSegment::getDepAirportCode, dep)
                .eq(BkgSegment::getArrAirportCode, arr));

        // 汇总 4 维度件重体（nonUU / SS / awbNonUU / awbSS）与 4 口径万元收入
        BigDecimal nonUuW = BigDecimal.ZERO, nonUuV = BigDecimal.ZERO;
        BigDecimal ssW = BigDecimal.ZERO, ssV = BigDecimal.ZERO;
        BigDecimal awbNonUuW = BigDecimal.ZERO, awbNonUuV = BigDecimal.ZERO;
        BigDecimal awbSsW = BigDecimal.ZERO, awbSsV = BigDecimal.ZERO;
        BigDecimal preSaleFee = BigDecimal.ZERO, inSaleFee = BigDecimal.ZERO;
        BigDecimal ssPreSaleFee = BigDecimal.ZERO, ssInSaleFee = BigDecimal.ZERO;

        for (BkgSegment s : segs) {
            if ("UU".equalsIgnoreCase(s.getStatus())) {
                continue;
            }
            BkgReservation res = reservationMapper.selectById(s.getResId());
            boolean hasAwb = res != null && StringUtils.hasText(res.getAwbNo());
            boolean isSs = "SS".equalsIgnoreCase(s.getStatus());
            BigDecimal w = isSs ? zero(s.getCfmWeight()) : zero(s.getReqWeight());
            BigDecimal v = isSs ? zero(s.getCfmVolume()) : zero(s.getReqVolume());
            BigDecimal fee = zero(s.getFee());

            // 顶层维度（跳过无转有子段避免重复统计）
            if (s.getParentSegmentId() == null) {
                nonUuW = nonUuW.add(w);
                nonUuV = nonUuV.add(v);
                preSaleFee = preSaleFee.add(fee);
                if (isSs) {
                    ssW = ssW.add(w);
                    ssV = ssV.add(v);
                    ssPreSaleFee = ssPreSaleFee.add(fee);
                }
            }
            // 有运单维度（包含独立有运单与无转有子票）
            if (hasAwb) {
                awbNonUuW = awbNonUuW.add(w);
                awbNonUuV = awbNonUuV.add(v);
                inSaleFee = inSaleFee.add(fee);
                if (isSs) {
                    awbSsW = awbSsW.add(w);
                    awbSsV = awbSsV.add(v);
                    ssInSaleFee = ssInSaleFee.add(fee);
                }
            }
        }

        BigDecimal pullFee = new BigDecimal(summary.pullGoodsFee());
        BigDecimal tenK = BigDecimal.valueOf(10000);
        BigDecimal preSaleWan = preSaleFee.add(pullFee).divide(tenK, 2, RoundingMode.HALF_UP);
        BigDecimal inSaleWan = inSaleFee.add(pullFee).divide(tenK, 2, RoundingMode.HALF_UP);
        BigDecimal ssPreSaleWan = ssPreSaleFee.add(pullFee).divide(tenK, 2, RoundingMode.HALF_UP);
        BigDecimal ssInSaleWan = ssInSaleFee.add(pullFee).divide(tenK, 2, RoundingMode.HALF_UP);
        BigDecimal pullWan = pullFee.divide(tenK, 2, RoundingMode.HALF_UP);

        BigDecimal varCostWan = BigDecimal.ZERO;
        try {
            R<InternalServiceContracts.FlightCostDTO> cr =
                    pricingInternalClient.queryFlightCost(tenantId, tenantId, carrier, flt, flightDate, dep);
            if (cr != null && cr.getCode() == 200 && cr.getData() != null) {
                if (StringUtils.hasText(cr.getData().getVarCostSubtotal())) {
                    varCostWan = new BigDecimal(cr.getData().getVarCostSubtotal()).divide(tenK, 2, RoundingMode.HALF_UP);
                } else if (StringUtils.hasText(cr.getData().getChargeSubtotalDisplay())) {
                    varCostWan = new BigDecimal(cr.getData().getChargeSubtotalDisplay()).setScale(2, RoundingMode.HALF_UP);
                }
            }
        } catch (Exception ignored) {
            // 降级为 0
        }

        BookingWorkbenchDtos.FourDimWeightVolVO fourDim = new BookingWorkbenchDtos.FourDimWeightVolVO(
                fmt3(nonUuW), fmt3(nonUuV), calcVolumeRatio(nonUuW, nonUuV),
                fmt3(ssW), fmt3(ssV), calcVolumeRatio(ssW, ssV),
                fmt3(awbNonUuW), fmt3(awbNonUuV), calcVolumeRatio(awbNonUuW, awbNonUuV),
                fmt3(awbSsW), fmt3(awbSsV), calcVolumeRatio(awbSsW, awbSsV));

        BookingWorkbenchDtos.FeeSummaryVO feeSummary = new BookingWorkbenchDtos.FeeSummaryVO(
                preSaleWan.toPlainString(), inSaleWan.toPlainString(),
                ssPreSaleWan.toPlainString(), ssInSaleWan.toPlainString(),
                pullWan.toPlainString(), varCostWan.toPlainString(),
                preSaleWan.subtract(varCostWan).setScale(2, RoundingMode.HALF_UP).toPlainString(),
                ssPreSaleWan.subtract(varCostWan).setScale(2, RoundingMode.HALF_UP).toPlainString());

        String voyage = (quota != null && StringUtils.hasText(quota.getVoyage()))
                ? quota.getVoyage() : dep + "-" + arr;
        String category = quota != null && StringUtils.hasText(quota.getFlightCategory())
                ? quota.getFlightCategory() : ("CK".equalsIgnoreCase(carrier) ? "C" : "P");

        return new BookingWorkbenchDtos.ApproveFivePanelVO(summary, voyage, category, fourDim, feeSummary);
    }

    /** {@inheritDoc} */
    @Override
    public byte[] exportBlnDiffCsv(String carrierCode, String flightNo, LocalDate flightDate,
                                   String depAirportCode, String arrAirportCode) {
        List<BkgSegment> segs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getCarrierCode, upper(carrierCode))
                .eq(BkgSegment::getFlightNo, flightNo.trim())
                .eq(BkgSegment::getFlightDate, flightDate)
                .eq(BkgSegment::getDepAirportCode, upper(depAirportCode))
                .eq(StringUtils.hasText(arrAirportCode), BkgSegment::getArrAirportCode,
                        StringUtils.hasText(arrAirportCode) ? upper(arrAirportCode) : null));
        StringBuilder sb = new StringBuilder("航段ID,订舱ID,航班,日期,起降,状态,申请板箱(reqUld),结算板箱(blnUld),差异说明\n");
        for (BkgSegment s : segs) {
            String reqUld = s.getReqUldJson() != null ? s.getReqUldJson() : "";
            String blnUld = s.getBlnUldJson() != null ? s.getBlnUldJson() : "";
            if (!reqUld.equals(blnUld)) {
                sb.append(String.format("%d,%d,%s%s,%s,%s-%s,%s,\"%s\",\"%s\",%s\n",
                        s.getId(), s.getResId(), s.getCarrierCode(), s.getFlightNo(), s.getFlightDate(),
                        s.getDepAirportCode(), s.getArrAirportCode(), s.getStatus(),
                        reqUld.replace("\"", "'"), blnUld.replace("\"", "'"),
                        s.getEditSegReason() != null ? s.getEditSegReason() : "板箱变更"));
            }
        }
        return sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private String calcVolumeRatio(BigDecimal weight, BigDecimal volume) {
        if (volume == null || volume.compareTo(BigDecimal.ZERO) <= 0) {
            return "0.00";
        }
        return weight.divide(volume, 2, RoundingMode.HALF_UP).toPlainString();
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingCoreDtos.SegmentVO> listFlightSegments(
            String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode, String arrAirportCode) {
        List<BkgSegment> segs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getCarrierCode, upper(carrierCode))
                .eq(BkgSegment::getFlightNo, flightNo.trim())
                .eq(BkgSegment::getFlightDate, flightDate)
                .eq(BkgSegment::getDepAirportCode, upper(depAirportCode))
                .eq(StringUtils.hasText(arrAirportCode), BkgSegment::getArrAirportCode,
                        StringUtils.hasText(arrAirportCode) ? upper(arrAirportCode) : null)
                .orderByAsc(BkgSegment::getStatus, BkgSegment::getBookedTime));
        return segs.stream().map(this::toSegmentVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingWorkbenchDtos.ApproveItemResult> approveBatchTolerant(
            List<BookingWorkbenchDtos.ApproveSegmentItem> items) {
        List<BookingWorkbenchDtos.ApproveItemResult> results = new ArrayList<>(items.size());
        for (BookingWorkbenchDtos.ApproveSegmentItem item : items) {
            try {
                results.add(singleApproveTxService.approveOneRequiresNew(item, null));
            } catch (BusinessException ex) {
                results.add(new BookingWorkbenchDtos.ApproveItemResult(
                        item.getSegmentId(), false, null, ex.getMessage()));
            }
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<BookingWorkbenchDtos.ApproveItemResult> approveBatchAtomic(
            List<BookingWorkbenchDtos.ApproveSegmentItem> items,
            Predicate<BookingValidationHandler> skipRule) {
        List<BookingWorkbenchDtos.ApproveItemResult> results = new ArrayList<>(items.size());
        for (BookingWorkbenchDtos.ApproveSegmentItem item : items) {
            results.add(singleApproveTxService.approveOneInCurrentTx(item, skipRule));
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveSegmentsRemarks(List<BookingWorkbenchDtos.SegmentRemarkUpdateItem> items,
                                    Predicate<BookingValidationHandler> skipRule) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        for (BookingWorkbenchDtos.SegmentRemarkUpdateItem item : items) {
            BkgSegment seg = segmentMapper.selectById(item.getSegmentId());
            BkgReservation res = seg != null ? reservationMapper.selectById(seg.getResId()) : null;
            BookingWorkbenchDtos.SegmentEditFlags flags =
                    item.getFlags() != null ? item.getFlags() : new BookingWorkbenchDtos.SegmentEditFlags();

            List<BkgSegment> allResSegs = res != null
                    ? segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getResId, res.getId()))
                    : List.of();
            BookingValidationContext ctx = BookingValidationContext.builder()
                    .tenantId(tenantId)
                    .userId(identity.userId())
                    .username(identity.username())
                    .existingReservation(res)
                    .existingSegments(allResSegs)
                    .targetSegment(seg)
                    .targetStatus(seg != null ? seg.getStatus() : null)
                    .targetReqUld(flags.isEditReqUld() ? item.getReqUld() : null)
                    .targetBlnUld(flags.isEditBlnUld() ? item.getBlnUld() : null)
                    .targetLimitFlag(flags.isEditLimitFlag() ? item.getLimitFlag() : null)
                    .targetSphcd(flags.isEditSphcd() ? item.getSphcd() : null)
                    .sphcdCheck(flags.isEditSphcd())
                    .targetEditSegReason(item.getEditSegReason())
                    .modifiedAccFlight(flags.isEditAccFlight())
                    .modifiedUldOrLimit(flags.isEditReqUld() || flags.isEditBlnUld() || flags.isEditLimitFlag() || flags.isEditUldCounts())
                    .build();
            bookingValidator.validate(ValidationScenario.SAVE_REMARKS, ctx, skipRule);

            if (flags.isEditSegRemarks()) {
                seg.setSegRemarks(item.getSegRemarks());
            }
            if (flags.isEditUldRemarks()) {
                seg.setUldRemarks(item.getUldRemarks());
            }
            if (flags.isEditAllocateRemarks()) {
                seg.setAllocateRemarks(item.getAllocateRemarks());
            }
            if (flags.isEditReqUld()) {
                seg.setReqUldJson(toJson(item.getReqUld()));
            }
            if (flags.isEditBlnUld()) {
                seg.setBlnUldJson(toJson(item.getBlnUld()));
            }
            if (flags.isEditAccFlight()) {
                seg.setAccFlightNo(item.getAccFlightNo());
                seg.setAccFlightDate(item.getAccFlightDate());
            }
            if (flags.isEditAllocatePriorityLevel()) {
                seg.setAllocatePriorityLevel(item.getAllocatePriorityLevel());
            }
            if (flags.isEditGroupAgent()) {
                seg.setGroupAgent(item.getGroupAgent());
            }
            if (flags.isEditUldCounts()) {
                seg.setUdp(item.getUdp());
                seg.setMdp(item.getMdp());
                seg.setLdp(item.getLdp());
                seg.setLdc(item.getLdc());
            }
            if (StringUtils.hasText(item.getEditSegReason())) {
                seg.setEditSegReason(item.getEditSegReason());
            }
            if ("Y".equals(seg.getAutoConfirm())) {
                seg.setAutoConfirm("M");
            }
            segmentMapper.updateById(seg);

            if (flags.isEditLimitFlag() || flags.isEditRemarks() || flags.isEditSphcd()) {
                if (flags.isEditLimitFlag()) {
                    res.setLimitFlag(item.getLimitFlag());
                }
                if (flags.isEditRemarks()) {
                    res.setRemarks(item.getRemarks());
                }
                if (flags.isEditSphcd()) {
                    res.setSphcd(item.getSphcd());
                }
                reservationMapper.updateById(res);
            }

            // 父无运单修改 limitFlag / 结算航班 / 配载备注时级联同步所有子票并逐子票发事件
            if (!StringUtils.hasText(res.getAwbNo())
                    && (flags.isEditLimitFlag() || flags.isEditAccFlight() || flags.isEditAllocateRemarks())) {
                List<BkgSegment> children = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                        .eq(BkgSegment::getParentSegmentId, seg.getId()));
                for (BkgSegment child : children) {
                    if (flags.isEditAccFlight()) {
                        child.setAccFlightNo(seg.getAccFlightNo());
                        child.setAccFlightDate(seg.getAccFlightDate());
                    }
                    if (flags.isEditAllocateRemarks()) {
                        child.setAllocateRemarks(seg.getAllocateRemarks());
                    }
                    segmentMapper.updateById(child);

                    BkgReservation childRes = reservationMapper.selectById(child.getResId());
                    if (childRes != null) {
                        if (flags.isEditLimitFlag()) {
                            childRes.setLimitFlag(res.getLimitFlag());
                            reservationMapper.updateById(childRes);
                        }
                        emitSimpleEvent(tenantId, "booking.updated.v1", "UPDATE_REMARKS", childRes, child);
                    }
                }
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingWorkbenchDtos.FlightTransferResult transferFlights(
            BookingWorkbenchDtos.FlightTransferRequest req,
            Predicate<BookingValidationHandler> skipRule) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        String targetCarrier = upper(req.getTargetCarrierCode());
        String targetFlightNo = req.getTargetFlightNo().trim();
        String targetDep = upper(req.getTargetDepAirportCode());
        String targetArr = upper(req.getTargetArrAirportCode());

        Set<Long> handledIds = new HashSet<>();
        int transferred = 0;
        int skippedDup = 0;
        List<Long> detachedChildren = new ArrayList<>();

        for (Long segId : req.getSegmentIds()) {
            if (handledIds.contains(segId)) {
                skippedDup++;
                continue;
            }
            BkgSegment seg = segmentMapper.selectById(segId);
            if (seg == null) {
                throw new BusinessException(404, "待转订航段不存在: " + segId);
            }
            // 已在目标航班（例如随父段已级联搬移）自动去重跳过
            if (targetCarrier.equalsIgnoreCase(seg.getCarrierCode())
                    && targetFlightNo.equalsIgnoreCase(seg.getFlightNo())
                    && req.getTargetFlightDate().equals(seg.getFlightDate())) {
                skippedDup++;
                handledIds.add(segId);
                continue;
            }

            BkgReservation res = reservationMapper.selectById(seg.getResId());
            List<BkgSegment> allResSegs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                    .eq(BkgSegment::getResId, res.getId()));

            BookingValidationContext ctx = BookingValidationContext.builder()
                    .tenantId(tenantId)
                    .userId(identity.userId())
                    .username(identity.username())
                    .existingReservation(res)
                    .existingSegments(allResSegs)
                    .targetSegment(seg)
                    .targetCarrierCode(targetCarrier)
                    .targetFlightNo(targetFlightNo)
                    .targetFlightDate(req.getTargetFlightDate())
                    .targetDepAirportCode(targetDep)
                    .targetArrAirportCode(targetArr)
                    .build();
            bookingValidator.validate(ValidationScenario.FLIGHT_CHANGE, ctx, skipRule);
            InternalServiceContracts.DynamicLegDTO targetLeg = ctx.getResolvedLegs().get("TARGET");

            // 单独转订子航段：显式通过 UpdateWrapper 将 parent_segment_id / parent_res_id 置 NULL（绕开 MyBatis-Plus NOT_NULL 忽略）
            Long oldParentSegId = seg.getParentSegmentId();
            if (oldParentSegId != null) {
                seg.setParentSegmentId(null);
                seg.setParentResId(null);
                segmentMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<BkgSegment>()
                        .eq(BkgSegment::getId, seg.getId())
                        .set(BkgSegment::getParentSegmentId, null)
                        .set(BkgSegment::getParentResId, null));
                if (res.getParentResId() != null) {
                    res.setParentResId(null);
                    reservationMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<BkgReservation>()
                            .eq(BkgReservation::getId, res.getId())
                            .set(BkgReservation::getParentResId, null));
                }
                detachedChildren.add(seg.getId());
            }

            boolean isStartVoyage = res != null && res.getOrigin() != null
                    && res.getOrigin().equalsIgnoreCase(seg.getDepAirportCode());
            applyFlightMove(seg, targetCarrier, targetFlightNo, req.getTargetFlightDate(), targetLeg, req.getReason(), isStartVoyage);
            segmentMapper.updateById(seg);
            handledIds.add(seg.getId());
            transferred++;
            emitSimpleEvent(tenantId, "booking.rebooked.v1", "TRANSFER", res, seg);

            if (oldParentSegId != null) {
                singleApproveTxService.recalculateParentArrival(oldParentSegId);
            }

            // 父航段转订：级联全部子航段（保留父子关系，子票重跑中转衔接校验，仅跳过权限校验）
            if (!StringUtils.hasText(res.getAwbNo())) {
                List<BkgSegment> children = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                        .eq(BkgSegment::getParentSegmentId, seg.getId()));
                for (BkgSegment child : children) {
                    if (targetCarrier.equalsIgnoreCase(child.getCarrierCode())
                            && targetFlightNo.equalsIgnoreCase(child.getFlightNo())
                            && req.getTargetFlightDate().equals(child.getFlightDate())) {
                        handledIds.add(child.getId());
                        skippedDup++;
                        continue;
                    }
                    BkgReservation childRes = reservationMapper.selectById(child.getResId());
                    List<BkgSegment> childSegs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                            .eq(BkgSegment::getResId, childRes.getId()));

                    BookingValidationContext childCtx = BookingValidationContext.builder()
                            .tenantId(tenantId)
                            .userId(identity.userId())
                            .username(identity.username())
                            .existingReservation(childRes)
                            .existingSegments(childSegs)
                            .targetSegment(child)
                            .targetCarrierCode(targetCarrier)
                            .targetFlightNo(targetFlightNo)
                            .targetFlightDate(req.getTargetFlightDate())
                            .targetDepAirportCode(targetDep)
                            .targetArrAirportCode(targetArr)
                            .build();
                    // 子票级联仅跳过权限校验，中转衔接校验绝不跳过
                    Predicate<BookingValidationHandler> childSkip = skipRule != null
                            ? skipRule.or(ValidationSkips.PERMISSION_RELATED)
                            : ValidationSkips.PERMISSION_RELATED;
                    bookingValidator.validate(ValidationScenario.FLIGHT_CHANGE, childCtx, childSkip);

                    boolean childStartVoyage = childRes != null && childRes.getOrigin() != null
                            && childRes.getOrigin().equalsIgnoreCase(child.getDepAirportCode());
                    applyFlightMove(child, targetCarrier, targetFlightNo, req.getTargetFlightDate(), targetLeg, req.getReason(), childStartVoyage);
                    segmentMapper.updateById(child);
                    handledIds.add(child.getId());
                    transferred++;
                    emitSimpleEvent(tenantId, "booking.rebooked.v1", "CASCADE_TRANSFER", childRes, child);
                }
            }
        }

        return new BookingWorkbenchDtos.FlightTransferResult(transferred, skippedDup, detachedChildren);
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingWorkbenchDtos.FlightRevenueItemVO> getFlightRevenue(
            String depAirportCode, String arrAirportCode, LocalDate startDate, int count) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LocalDate from = startDate != null ? startDate : LocalDate.now();
        int limit = Math.max(1, Math.min(count > 0 ? count : 10, 30));

        List<BkgFlightQuota> quotas = quotaMapper.selectList(new LambdaQueryWrapper<BkgFlightQuota>()
                .eq(BkgFlightQuota::getDepAirportCode, upper(depAirportCode))
                .eq(BkgFlightQuota::getArrAirportCode, upper(arrAirportCode))
                .ge(BkgFlightQuota::getFlightDate, from)
                .orderByAsc(BkgFlightQuota::getFlightDate, BkgFlightQuota::getPlanDepTimeLc)
                .last("LIMIT " + limit));

        List<BookingWorkbenchDtos.FlightRevenueItemVO> list = new ArrayList<>(quotas.size());
        for (BkgFlightQuota q : quotas) {
            List<BkgSegment> ssSegs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                    .eq(BkgSegment::getCarrierCode, q.getCarrierCode())
                    .eq(BkgSegment::getFlightNo, q.getFlightNo())
                    .eq(BkgSegment::getFlightDate, q.getFlightDate())
                    .eq(BkgSegment::getDepAirportCode, q.getDepAirportCode())
                    .eq(BkgSegment::getStatus, "SS")
                    .isNull(BkgSegment::getParentSegmentId));
            BigDecimal weight = ssSegs.stream().map(s -> zero(s.getCfmWeight())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal bkgFee = ssSegs.stream().map(s -> zero(s.getFee())).reduce(BigDecimal.ZERO, BigDecimal::add);

            List<BkgPullGoodsItem> pullItems = pullGoodsItemMapper.selectList(new LambdaQueryWrapper<BkgPullGoodsItem>()
                    .eq(BkgPullGoodsItem::getRepCarrierCode, q.getCarrierCode())
                    .eq(BkgPullGoodsItem::getRepFlightNo, q.getFlightNo())
                    .eq(BkgPullGoodsItem::getRepFlightDate, q.getFlightDate())
                    .eq(BkgPullGoodsItem::getDepAirportCode, q.getDepAirportCode()));
            BigDecimal pullFee = pullItems.stream().map(i -> zero(i.getFee())).reduce(BigDecimal.ZERO, BigDecimal::add);

            String costDisplay = "0.0";
            BigDecimal costYuan = BigDecimal.ZERO;
            try {
                R<InternalServiceContracts.FlightCostDTO> cr = pricingInternalClient.queryFlightCost(
                        tenantId, tenantId, q.getCarrierCode(), q.getFlightNo(), q.getFlightDate(), q.getDepAirportCode());
                if (cr != null && cr.getCode() == 200 && cr.getData() != null
                        && StringUtils.hasText(cr.getData().getChargeSubtotalDisplay())) {
                    costDisplay = cr.getData().getChargeSubtotalDisplay();
                    costYuan = new BigDecimal(costDisplay).multiply(BigDecimal.valueOf(10000));
                }
            } catch (Exception ignored) {
                // 成本接口降级
            }
            BigDecimal margin = bkgFee.add(pullFee).subtract(costYuan);
            list.add(new BookingWorkbenchDtos.FlightRevenueItemVO(
                    q.getCarrierCode(), q.getFlightNo(), q.getFlightDate(),
                    q.getDepAirportCode(), q.getArrAirportCode(),
                    fmt3(weight), fmt4(bkgFee), fmt4(pullFee), costDisplay, fmt4(margin)));
        }
        return list;
    }

    /** {@inheritDoc} */
    @Override
    public boolean isDeparted(String carrierCode, String flightNo, LocalDate flightDate,
                              String depAirportCode, String arrAirportCode) {
        return departureGuard.isFlightDeparted(ServiceIdentityContext.requireTenantId(),
                upper(carrierCode), flightNo.trim(), flightDate, upper(depAirportCode), upper(arrAirportCode));
    }

    private void applyFlightMove(BkgSegment seg, String targetCarrier, String targetFlightNo,
                                 LocalDate targetDate, InternalServiceContracts.DynamicLegDTO targetLeg,
                                 String reason, boolean isStartVoyage) {
        // 仅首航段（isStartVoyage）首次转订冻结原结算航班与结算日期
        if (isStartVoyage && !StringUtils.hasText(seg.getAccFlightNo())) {
            seg.setAccFlightNo(seg.getCarrierCode() + seg.getFlightNo());
            seg.setAccFlightDate(seg.getFlightDate());
        }
        String note = "由 " + seg.getCarrierCode() + seg.getFlightNo() + "/" + seg.getFlightDate()
                + " 转订至 " + targetCarrier + targetFlightNo + "/" + targetDate
                + (StringUtils.hasText(reason) ? " (" + reason + ")" : "");
        seg.setCarrierCode(targetCarrier);
        seg.setFlightNo(targetFlightNo);
        seg.setFlightDate(targetDate);
        if (targetLeg != null) {
            seg.setStd(targetLeg.getPlanDepTimeLc());
            seg.setActype(targetLeg.getActype());
        }
        seg.setSegRemarks(StringUtils.hasText(seg.getSegRemarks()) ? seg.getSegRemarks() + "; " + note : note);
    }

    private void emitSimpleEvent(Long tenantId, String eventType, String action, BkgReservation res, BkgSegment seg) {
        String eventId = "bkg-wb-" + UUID.randomUUID().toString().replace("-", "");
        BookingCoreDtos.BookingDomainEvent evt = new BookingCoreDtos.BookingDomainEvent();
        evt.setEventId(eventId);
        evt.setEventType(eventType);
        evt.setTenantId(tenantId);
        evt.setResId(res.getId());
        evt.setReservationNo(res.getReservationNo());
        evt.setAwbPrefix(res.getAwbPrefix());
        evt.setAwbNo(res.getAwbNo());
        evt.setOwnParticipantCode(res.getOwnParticipantCode());
        evt.setAccAgentCode(res.getAccAgentCode());
        evt.setOrigin(res.getOrigin());
        evt.setDest(res.getDest());
        evt.setDi(res.getDi());
        evt.setSalesPolicyCode(seg.getSalesPolicyCode());
        evt.setFlightDate(seg.getFlightDate());
        evt.setFlightNo(seg.getCarrierCode() + seg.getFlightNo());
        evt.setDeltaWeight(BigDecimal.ZERO);
        evt.setAction(action);
        reliableMessageRelay.send(BookingServiceImpl.BOOKING_DOMAIN_BINDING, evt, tenantId, eventId);
    }

    private BookingCoreDtos.SegmentVO toSegmentVO(BkgSegment s) {
        return new BookingCoreDtos.SegmentVO(
                s.getId(), s.getResId(), s.getParentResId(), s.getParentSegmentId(),
                s.getDepAirportCode(), s.getArrAirportCode(), s.getCarrierCode(), s.getFlightNo(),
                s.getFlightDate(), s.getStd(), s.getActype(), s.getVoyageType(), s.getStatus(),
                s.getReqPieces(), fmt3(s.getReqWeight()), fmt3(s.getReqChargeWeight()), fmt3(s.getReqVolume()),
                s.getCfmPieces(), fmt3(s.getCfmWeight()), fmt3(s.getCfmChargeWeight()), fmt3(s.getCfmVolume()),
                s.getArrPieces(), fmt3(s.getArrWeight()), fmt3(s.getArrChargeWeight()), fmt3(s.getArrVolume()),
                s.getReqUldJson(), s.getBlnUldJson(), s.getAccFlightNo(), s.getAccFlightDate(),
                s.getSalesPolicyCode(), s.getAutoConfirm(), s.getRuleConfirmedId(),
                fmt3(s.getEstPullWeight()), fmt4(s.getEstPullFee()),
                fmt4(s.getPrice()), fmt4(s.getFee()), fmt4(s.getShareRate()),
                s.getRatingResult(), s.getRatingScore(),
                s.getSegRemarks(), s.getUldRemarks(), s.getAllocateRemarks(), s.getEditSegReason(), s.getVersion());
    }

    private <T> T getNowQuietly(CompletableFuture<T> future, T fallback) {
        try {
            return future.isDone() && !future.isCompletedExceptionally() ? future.getNow(fallback) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private BigDecimal zero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private String fmt3(BigDecimal v) {
        return (v != null ? v : BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private String fmt4(BigDecimal v) {
        return (v != null ? v : BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private String toJson(Object obj) {
        if (obj == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return obj.toString();
        }
    }
}
