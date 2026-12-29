package com.omni.booking.service.impl;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.SecondLegPaddingService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 二程卡班（RFS）自动补订服务实现（WP-05 强化 fail-closed 策略 + 跳过 UU 航段 + 采用主票申报件重体）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecondLegPaddingServiceImpl implements SecondLegPaddingService {

    private final FlightInternalClient flightInternalClient;
    private final BkgSegmentMapper segmentMapper;

    /** {@inheritDoc} */
    @Override
    public BkgSegment padIfNeeded(BkgReservation res, List<BkgSegment> segments) {
        if (res == null || !StringUtils.hasText(res.getAwbNo()) || segments == null || segments.isEmpty()) {
            return null;
        }
        String lastTransit = resolveLastTransit(res);
        if (!StringUtils.hasText(lastTransit) || lastTransit.equalsIgnoreCase(res.getDest())) {
            return null;
        }
        List<BkgSegment> activeSegs = segments.stream()
                .filter(s -> s != null && !"UU".equalsIgnoreCase(s.getStatus()))
                .toList();
        // 若已存在有效 lastTransit -> dest 航段则不再重复补订
        boolean alreadyBooked = activeSegs.stream().anyMatch(s ->
                lastTransit.equalsIgnoreCase(s.getDepAirportCode())
                        && res.getDest().equalsIgnoreCase(s.getArrAirportCode()));
        if (alreadyBooked) {
            return null;
        }

        // 查找到达 lastTransit 的有效前段（跳过 UU）
        BkgSegment prevSeg = activeSegs.stream()
                .filter(s -> lastTransit.equalsIgnoreCase(s.getArrAirportCode()))
                .findFirst()
                .orElse(null);
        if (prevSeg == null) {
            return null;
        }

        Long tenantId = res.getTenantId();
        R<InternalServiceContracts.RfsRouteDTO> routeResp = flightInternalClient.matchRfsRoute(
                tenantId, tenantId, lastTransit, res.getDest(), prevSeg.getFlightDate());
        if (routeResp == null || routeResp.getCode() != 200 || routeResp.getData() == null) {
            return null;
        }
        InternalServiceContracts.RfsRouteDTO route = routeResp.getData();

        LocalDateTime prevArrTime = resolvePrevArrivalTime(tenantId, prevSeg);
        LocalDateTime earliestDep = prevArrTime.plusHours(route.getTransHours() != null ? route.getTransHours() : 4);

        InternalServiceContracts.ActiveRfsQuery rfsQuery = new InternalServiceContracts.ActiveRfsQuery();
        rfsQuery.setTenantId(tenantId);
        rfsQuery.setDepAirportCode(lastTransit);
        rfsQuery.setArrAirportCode(res.getDest());
        rfsQuery.setEarliestDepTime(earliestDep);
        rfsQuery.setLatestDepTime(earliestDep.plusDays(3));

        R<List<InternalServiceContracts.DynamicLegDTO>> rfsResp =
                flightInternalClient.listActiveRfs(tenantId, rfsQuery);
        if (rfsResp == null || rfsResp.getCode() != 200 || rfsResp.getData() == null || rfsResp.getData().isEmpty()) {
            // fail-closed：命中 RFS 二程路由配置却无可用卡班时抛业务异常回滚事务
            throw new BusinessException(400, "命中二程卡班(RFS)路由[" + lastTransit + "->" + res.getDest()
                    + "]但未找到满足衔接时间的可用卡班，无法自动补订");
        }

        InternalServiceContracts.DynamicLegDTO chosen = rfsResp.getData().getFirst();
        boolean autoSs = "SS".equals(prevSeg.getStatus()) && !StringUtils.hasText(res.getSphcd());

        // 使用主票 res 申报件重体（空则回退前段）
        Integer pcs = res.getPieces() != null ? res.getPieces() : prevSeg.getReqPieces();
        java.math.BigDecimal wt = res.getWeight() != null ? res.getWeight() : prevSeg.getReqWeight();
        java.math.BigDecimal cw = res.getChargeWeight() != null ? res.getChargeWeight() : prevSeg.getReqChargeWeight();
        java.math.BigDecimal vol = res.getVolume() != null ? res.getVolume() : prevSeg.getReqVolume();

        BkgSegment rfsSeg = new BkgSegment();
        rfsSeg.setTenantId(tenantId);
        rfsSeg.setResId(res.getId());
        rfsSeg.setDepAirportCode(chosen.getDepAirportCode());
        rfsSeg.setArrAirportCode(chosen.getArrAirportCode());
        rfsSeg.setCarrierCode(chosen.getCarrierCode());
        rfsSeg.setFlightNo(chosen.getFlightNo());
        rfsSeg.setFlightDate(chosen.getFlightDate());
        rfsSeg.setStd(chosen.getPlanDepTimeLc());
        rfsSeg.setActype("RFS");
        rfsSeg.setVoyageType("M");
        rfsSeg.setBookingClass("A");
        rfsSeg.setStatus(autoSs ? "SS" : "NN");
        rfsSeg.setReqPieces(pcs);
        rfsSeg.setReqWeight(wt);
        rfsSeg.setReqChargeWeight(cw);
        rfsSeg.setReqVolume(vol);
        if (autoSs) {
            rfsSeg.setCfmPieces(pcs);
            rfsSeg.setCfmWeight(wt);
            rfsSeg.setCfmChargeWeight(cw);
            rfsSeg.setCfmVolume(vol);
            rfsSeg.setAccFlightNo(chosen.getCarrierCode() + chosen.getFlightNo());
            rfsSeg.setAccFlightDate(chosen.getFlightDate());
            rfsSeg.setAutoConfirm("Y");
        } else {
            rfsSeg.setAutoConfirm("N");
        }
        rfsSeg.setSalesPolicyCode(prevSeg.getSalesPolicyCode());
        rfsSeg.setBookedTime(LocalDateTime.now());
        rfsSeg.setSegRemarks("系统自动补订二程卡班(RFS)");
        segmentMapper.insert(rfsSeg);
        return rfsSeg;
    }

    private LocalDateTime resolvePrevArrivalTime(Long tenantId, BkgSegment prevSeg) {
        R<InternalServiceContracts.DynamicLegDTO> resp = flightInternalClient.getDynamicByKey(
                tenantId, tenantId, prevSeg.getCarrierCode(), prevSeg.getFlightNo(),
                prevSeg.getFlightDate(), prevSeg.getDepAirportCode(), prevSeg.getArrAirportCode());
        if (resp != null && resp.getCode() == 200 && resp.getData() != null && resp.getData().getPlanArrTimeLc() != null) {
            return resp.getData().getPlanArrTimeLc();
        }
        return prevSeg.getStd() != null ? prevSeg.getStd().plusHours(2) : LocalDateTime.now();
    }

    private String resolveLastTransit(BkgReservation res) {
        if (StringUtils.hasText(res.getTransfer3())) {
            return res.getTransfer3().trim();
        }
        if (StringUtils.hasText(res.getTransfer2())) {
            return res.getTransfer2().trim();
        }
        if (StringUtils.hasText(res.getTransfer1())) {
            return res.getTransfer1().trim();
        }
        return null;
    }
}
