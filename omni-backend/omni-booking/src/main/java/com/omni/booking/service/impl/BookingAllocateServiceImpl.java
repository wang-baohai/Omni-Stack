package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingAllocateService;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.RateEstimateService;
import com.omni.booking.validation.handler.BookingCrudValidationHandlers;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 无转有分配服务实现（含 preAllocates 实时 120% 预加载 + 对向 DI 票证预检）。
 *
 * @author Omni-Stack Team
 */
@Service
public class BookingAllocateServiceImpl implements BookingAllocateService {

    private static final BigDecimal TOLERANCE_RATIO = new BigDecimal("1.20");

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BookingConfigFlagService flagService;
    private final PricingInternalClient pricingInternalClient;
    private final BookingAllocateTxService allocateTxService;
    private final RateEstimateService rateEstimateService;

    /** 兼容既有单测 4 参构造 */
    public BookingAllocateServiceImpl(BkgReservationMapper reservationMapper,
                                      BookingConfigFlagService flagService,
                                      PricingInternalClient pricingInternalClient,
                                      BookingAllocateTxService allocateTxService) {
        this(reservationMapper, null, flagService, pricingInternalClient, allocateTxService, null);
    }

    @Autowired
    public BookingAllocateServiceImpl(BkgReservationMapper reservationMapper,
                                      BkgSegmentMapper segmentMapper,
                                      BookingConfigFlagService flagService,
                                      PricingInternalClient pricingInternalClient,
                                      BookingAllocateTxService allocateTxService,
                                      RateEstimateService rateEstimateService) {
        this.reservationMapper = reservationMapper;
        this.segmentMapper = segmentMapper;
        this.flagService = flagService;
        this.pricingInternalClient = pricingInternalClient;
        this.allocateTxService = allocateTxService;
        this.rateEstimateService = rateEstimateService;
    }

    /** {@inheritDoc} */
    @Override
    public BookingWorkbenchDtos.AllocateSummaryVO preAllocates(Long parentResId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BkgReservation parent = reservationMapper.selectById(parentResId);
        if (parent == null) {
            throw new BusinessException(404, "无转有父订舱不存在: " + parentResId);
        }
        List<BkgSegment> segs = segmentMapper != null
                ? segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                        .eq(BkgSegment::getResId, parentResId).orderByAsc(BkgSegment::getId))
                : List.of();
        List<BookingWorkbenchDtos.AllocateSegmentCapacityVO> capList = new ArrayList<>();
        for (BkgSegment ps : segs) {
            BkgSegmentMapper.FactCapacityRow live = segmentMapper.selectFactCapacity(ps.getId());
            BigDecimal usedW = live != null && live.usedWeight() != null ? live.usedWeight() : zero(ps.getArrWeight());
            BigDecimal usedV = live != null && live.usedVolume() != null ? live.usedVolume() : zero(ps.getArrVolume());
            BigDecimal cfmW = zero(ps.getCfmWeight());
            BigDecimal cfmV = zero(ps.getCfmVolume());
            capList.add(new BookingWorkbenchDtos.AllocateSegmentCapacityVO(
                    ps.getId(), ps.getCarrierCode(), ps.getFlightNo(), ps.getFlightDate(),
                    ps.getDepAirportCode(), ps.getArrAirportCode(), ps.getStatus(),
                    fmt3(cfmW), fmt3(cfmV), fmt3(usedW), fmt3(usedV),
                    fmt3(cfmW.multiply(TOLERANCE_RATIO)), fmt3(cfmV.multiply(TOLERANCE_RATIO))));
        }

        List<BkgReservation> children = reservationMapper.selectList(new LambdaQueryWrapper<BkgReservation>()
                .eq(BkgReservation::getParentResId, parentResId)
                .orderByDesc(BkgReservation::getId));
        List<BookingCoreDtos.ReservationVO> subVos = children.stream().map(c -> new BookingCoreDtos.ReservationVO(
                c.getId(), c.getReservationNo(), c.getAwbPrefix(), c.getAwbNo(), c.getAwbType(),
                c.getParentResId(), c.getBookedFrom(), c.getOwnParticipantCode(), c.getAccAgentCode(),
                c.getVipParticipantCode(), c.getOrigin(), c.getTransfer1(), c.getTransfer2(), c.getTransfer3(),
                c.getDest(), c.getDi(), c.getPieces(), fmt3(c.getWeight()), fmt3(c.getChargeWeight()),
                fmt3(c.getVolume()), c.getDimsDesc(), c.getMeasUnit(), c.getCommodityCode(), c.getCargoDesc(), c.getSphcd(),
                c.getUldFlag(), c.getProductCode(), c.getSalesPolicyCode(), c.getLimitFlag(),
                fmt4(c.getRatePrice()), fmt4(c.getFee()), c.getRemarks(),
                c.getOwnerUserId(), c.getOwnerUnitId(), c.getVersion(), List.of(), List.of()))
                .toList();

        InternalServiceContracts.RateCalcResult rate = rateEstimateService != null
                ? rateEstimateService.calculateRate(tenantId, parent, segs) : null;

        return new BookingWorkbenchDtos.AllocateSummaryVO(
                parent.getId(), parent.getReservationNo(), parent.getOrigin(), parent.getDest(), parent.getDi(),
                parent.getOwnParticipantCode(), parent.getSalesPolicyCode(), parent.getPieces(),
                fmt3(parent.getWeight()), fmt3(parent.getChargeWeight()), fmt3(parent.getVolume()),
                capList, subVos,
                rate != null && rate.isHasValidRate() ? rate.getUnitPrice() : fmt4(parent.getRatePrice()),
                rate != null && rate.isHasValidRate() ? rate.getTotalCharge() : fmt4(parent.getFee()));
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingWorkbenchDtos.AllocateRowResult> preCheck(BookingWorkbenchDtos.BatchAllocateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BkgReservation parent = reservationMapper.selectById(request.getParentResId());
        if (parent == null) {
            throw new BusinessException(404, "无转有父订舱不存在: " + request.getParentResId());
        }
        boolean skipTicket = flagService.isEnabled(BookingSpaceDtos.FLAG_TICKET_SKIP);
        List<BookingWorkbenchDtos.AllocateRowResult> results = new ArrayList<>(request.getItems().size());

        for (BookingWorkbenchDtos.AllocateItemRequest item : request.getItems()) {
            String prefix = item.getAwbPrefix().trim();
            String awbNo = item.getAwbNo().trim();
            if (!isValidMod7(awbNo)) {
                results.add(new BookingWorkbenchDtos.AllocateRowResult(
                        prefix, awbNo, false, null, null, "运单号格式或 Mod7 校验位非法"));
                continue;
            }
            if ("112".equals(prefix) && !skipTicket) {
                String agent = StringUtils.hasText(parent.getAccAgentCode())
                        ? parent.getAccAgentCode() : parent.getOwnParticipantCode();
                try {
                    BookingCrudValidationHandlers.validateAwbWithOppositeDiProbe(
                            pricingInternalClient, tenantId, prefix, awbNo, agent, parent.getDi());
                } catch (BusinessException be) {
                    if (be.getCode() >= 500) {
                        throw be;
                    }
                    results.add(new BookingWorkbenchDtos.AllocateRowResult(
                            prefix, awbNo, false, null, null, be.getMessage()));
                    continue;
                }
            }
            results.add(new BookingWorkbenchDtos.AllocateRowResult(prefix, awbNo, true, null, "READY", null));
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    public BookingWorkbenchDtos.BatchAllocateResponse batchAllocate(
            BookingWorkbenchDtos.BatchAllocateRequest request, boolean portalMode) {
        List<BookingWorkbenchDtos.AllocateRowResult> success = new ArrayList<>();
        List<BookingWorkbenchDtos.AllocateRowResult> errors = new ArrayList<>();
        for (BookingWorkbenchDtos.AllocateItemRequest item : request.getItems()) {
            try {
                success.add(allocateTxService.allocateOneRequiresNew(request.getParentResId(), item, portalMode));
            } catch (BusinessException ex) {
                errors.add(new BookingWorkbenchDtos.AllocateRowResult(
                        item.getAwbPrefix(), item.getAwbNo(), false, null, null, ex.getMessage()));
            }
        }
        return new BookingWorkbenchDtos.BatchAllocateResponse(
                request.getParentResId(), success.size(), errors.size(), success, errors);
    }

    private boolean isValidMod7(String awbNo) {
        if (awbNo == null || awbNo.length() != 8) {
            return false;
        }
        for (int i = 0; i < 8; i++) {
            if (!Character.isDigit(awbNo.charAt(i))) {
                return false;
            }
        }
        int serial7 = Integer.parseInt(awbNo.substring(0, 7));
        int check = Character.getNumericValue(awbNo.charAt(7));
        return (serial7 % 7) == check;
    }

    private BigDecimal zero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private String fmt3(BigDecimal v) {
        return zero(v).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private String fmt4(BigDecimal v) {
        return v != null ? v.setScale(4, RoundingMode.HALF_UP).toPlainString() : null;
    }
}
