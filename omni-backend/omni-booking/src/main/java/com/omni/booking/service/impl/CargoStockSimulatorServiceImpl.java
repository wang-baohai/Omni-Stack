package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgCargoStockAwb;
import com.omni.booking.entity.BkgCargoStockUld;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgCargoStockAwbMapper;
import com.omni.booking.mapper.BkgCargoStockUldMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.CargoStockSimulatorService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 内化货站拉货库存池仿真服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class CargoStockSimulatorServiceImpl implements CargoStockSimulatorService {

    private final BkgCargoStockUldMapper stockUldMapper;
    private final BkgCargoStockAwbMapper stockAwbMapper;
    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingDownstreamDtos.CargoStockUldVO> pageStockUlds(
            int pageNum, int pageSize, String depAirportCode, String arrAirportCode, String boardNo) {
        LambdaQueryWrapper<BkgCargoStockUld> wrapper = new LambdaQueryWrapper<BkgCargoStockUld>()
                .orderByDesc(BkgCargoStockUld::getId);
        if (StringUtils.hasText(depAirportCode)) {
            wrapper.eq(BkgCargoStockUld::getDepAirportCode, depAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(arrAirportCode)) {
            wrapper.eq(BkgCargoStockUld::getArrAirportCode, arrAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(boardNo)) {
            wrapper.like(BkgCargoStockUld::getBoardNo, boardNo.trim().toUpperCase(Locale.ROOT));
        }
        Page<BkgCargoStockUld> page = stockUldMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingDownstreamDtos.CargoStockUldVO> rows = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingDownstreamDtos.CargoStockUldVO createManualStock(
            BookingDownstreamDtos.CreateCargoStockRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String dep = req.getDepAirportCode().trim().toUpperCase(Locale.ROOT);
        String arr = req.getArrAirportCode().trim().toUpperCase(Locale.ROOT);
        String boardNo = req.getBoardNo().trim().toUpperCase(Locale.ROOT);

        BigDecimal totalWeight = req.getAwbs().stream()
                .map(BookingDownstreamDtos.StockAwbInput::getStockWeight)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BkgCargoStockUld uld = new BkgCargoStockUld();
        uld.setTenantId(tenantId);
        uld.setBoardNo(boardNo);
        uld.setUldType(StringUtils.hasText(req.getUldType())
                ? req.getUldType().trim().toUpperCase(Locale.ROOT) : "BULK");
        uld.setDepAirportCode(dep);
        uld.setArrAirportCode(arr);
        uld.setBoardWeight(totalWeight.setScale(3, RoundingMode.HALF_UP));
        uld.setStatus("IN_STOCK");
        stockUldMapper.insert(uld);

        for (BookingDownstreamDtos.StockAwbInput in : req.getAwbs()) {
            BkgCargoStockAwb awb = new BkgCargoStockAwb();
            awb.setTenantId(tenantId);
            awb.setStockUldId(uld.getId());
            awb.setResId(in.getResId());
            awb.setAwbPrefix(in.getAwbPrefix().trim());
            awb.setAwbNo(in.getAwbNo().trim());
            awb.setCarrierCode(in.getCarrierCode().trim().toUpperCase(Locale.ROOT));
            awb.setFlightNo(in.getFlightNo().trim().toUpperCase(Locale.ROOT));
            awb.setFlightDate(in.getFlightDate());
            awb.setDepAirportCode(dep);
            awb.setArrAirportCode(arr);
            awb.setStockPieces(in.getStockPieces());
            awb.setStockWeight(in.getStockWeight().setScale(3, RoundingMode.HALF_UP));
            awb.setUnitPrice(in.getUnitPrice() != null
                    ? in.getUnitPrice().setScale(4, RoundingMode.HALF_UP) : new BigDecimal("18.0000"));
            stockAwbMapper.insert(awb);
        }
        return toVO(uld);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingDownstreamDtos.CargoStockUldVO simulatePullFromBooking(
            BookingDownstreamDtos.SimulatePullFromBookingRequest req) {
        BkgReservation res = reservationMapper.selectById(req.getResId());
        BkgSegment seg = segmentMapper.selectById(req.getSegmentId());
        if (res == null || seg == null || !res.getId().equals(seg.getResId())) {
            throw new BusinessException(404, "订舱记录或航段不存在");
        }
        if (!"SS".equals(seg.getStatus())) {
            throw new BusinessException(400, "仅允许从已确认(SS)航段模拟拉货入库");
        }
        if (!StringUtils.hasText(res.getAwbNo())) {
            throw new BusinessException(400, "无运单订舱不可直接拉货入库，请先执行无转有分配");
        }

        BookingDownstreamDtos.CreateCargoStockRequest createReq = new BookingDownstreamDtos.CreateCargoStockRequest();
        String boardNo = StringUtils.hasText(req.getBoardNo())
                ? req.getBoardNo().trim().toUpperCase(Locale.ROOT)
                : "PULL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        createReq.setBoardNo(boardNo);
        createReq.setUldType(StringUtils.hasText(req.getUldType()) ? req.getUldType() : "BULK");
        createReq.setDepAirportCode(seg.getDepAirportCode());
        createReq.setArrAirportCode(seg.getArrAirportCode());

        BookingDownstreamDtos.StockAwbInput awbIn = new BookingDownstreamDtos.StockAwbInput();
        awbIn.setResId(res.getId());
        awbIn.setAwbPrefix(StringUtils.hasText(res.getAwbPrefix()) ? res.getAwbPrefix() : "112");
        awbIn.setAwbNo(res.getAwbNo());
        awbIn.setCarrierCode(seg.getCarrierCode());
        awbIn.setFlightNo(seg.getFlightNo());
        awbIn.setFlightDate(seg.getFlightDate());
        awbIn.setStockPieces(seg.getCfmPieces() != null && seg.getCfmPieces() > 0 ? seg.getCfmPieces() : seg.getReqPieces());
        awbIn.setStockWeight(seg.getCfmWeight() != null && seg.getCfmWeight().compareTo(BigDecimal.ZERO) > 0
                ? seg.getCfmWeight() : seg.getReqWeight());
        awbIn.setUnitPrice(seg.getPrice() != null && seg.getPrice().compareTo(BigDecimal.ZERO) > 0
                ? seg.getPrice() : (res.getRatePrice() != null ? res.getRatePrice() : new BigDecimal("20.0000")));
        createReq.setAwbs(new ArrayList<>(List.of(awbIn)));
        return createManualStock(createReq);
    }

    private BookingDownstreamDtos.CargoStockUldVO toVO(BkgCargoStockUld uld) {
        List<BookingDownstreamDtos.StockAwbVO> awbs = stockAwbMapper.selectList(
                        new LambdaQueryWrapper<BkgCargoStockAwb>()
                                .eq(BkgCargoStockAwb::getStockUldId, uld.getId())
                                .orderByAsc(BkgCargoStockAwb::getId))
                .stream()
                .map(a -> new BookingDownstreamDtos.StockAwbVO(
                        a.getId(), a.getStockUldId(), a.getResId(), a.getAwbPrefix(), a.getAwbNo(),
                        a.getCarrierCode(), a.getFlightNo(), a.getFlightDate(),
                        a.getDepAirportCode(), a.getArrAirportCode(), a.getStockPieces(),
                        a.getStockWeight().setScale(3, RoundingMode.HALF_UP).toPlainString(),
                        a.getUnitPrice() != null ? a.getUnitPrice().setScale(4, RoundingMode.HALF_UP).toPlainString() : "0.0000"))
                .toList();
        return new BookingDownstreamDtos.CargoStockUldVO(
                uld.getId(), uld.getBoardNo(), uld.getUldType(), uld.getDepAirportCode(), uld.getArrAirportCode(),
                uld.getBoardWeight().setScale(3, RoundingMode.HALF_UP).toPlainString(), uld.getStatus(), awbs);
    }
}
