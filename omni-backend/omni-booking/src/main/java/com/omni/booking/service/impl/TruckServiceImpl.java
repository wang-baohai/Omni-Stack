package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.entity.BkgTruck;
import com.omni.booking.entity.BkgTruckDetail;
import com.omni.booking.entity.BkgTruckWaybill;
import com.omni.booking.mapper.BkgTruckDetailMapper;
import com.omni.booking.mapper.BkgTruckMapper;
import com.omni.booking.mapper.BkgTruckWaybillMapper;
import com.omni.booking.service.TruckService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 卡车包车调度管理服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class TruckServiceImpl implements TruckService {

    private final BkgTruckMapper truckMapper;
    private final BkgTruckDetailMapper detailMapper;
    private final BkgTruckWaybillMapper waybillMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingExecutionDtos.TruckVO> pageTrucks(int pageNum, int pageSize,
                                                               String truckNo, String flightNo,
                                                               LocalDate flightDate, String status) {
        LambdaQueryWrapper<BkgTruck> w = new LambdaQueryWrapper<BkgTruck>()
                .orderByDesc(BkgTruck::getId);
        if (StringUtils.hasText(truckNo)) {
            w.like(BkgTruck::getTruckNo, truckNo.trim());
        }
        if (StringUtils.hasText(flightNo)) {
            w.like(BkgTruck::getFlightNo, flightNo.trim());
        }
        if (flightDate != null) {
            w.eq(BkgTruck::getFlightDate, flightDate);
        }
        if (StringUtils.hasText(status)) {
            w.eq(BkgTruck::getStatus, upper(status));
        }
        Page<BkgTruck> page = truckMapper.selectPage(new Page<>(pageNum, pageSize), w);
        List<BookingExecutionDtos.TruckVO> rows = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public BookingExecutionDtos.TruckVO getTruckDetail(Long id) {
        BkgTruck entity = truckMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "包车调度单不存在: " + id);
        }
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingExecutionDtos.TruckVO saveTruck(Long id, BookingExecutionDtos.TruckSaveRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BkgTruck entity = id != null ? truckMapper.selectById(id) : new BkgTruck();
        if (entity == null) {
            throw new BusinessException(404, "包车调度单不存在: " + id);
        }
        if (id == null) {
            entity.setTenantId(tenantId);
            entity.setTruckNo(StringUtils.hasText(req.getTruckNo())
                    ? req.getTruckNo().trim().toUpperCase(Locale.ROOT)
                    : "TRK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        } else if (StringUtils.hasText(req.getTruckNo())) {
            entity.setTruckNo(req.getTruckNo().trim().toUpperCase(Locale.ROOT));
        }

        int total = req.getDetails().stream()
                .mapToInt(d -> d.getTruckNum() != null ? d.getTruckNum() : 0)
                .sum();
        entity.setCarrierCode(upper(req.getCarrierCode()));
        entity.setFlightNo(req.getFlightNo().trim());
        entity.setFlightDate(req.getFlightDate());
        entity.setDepAirportCode(upper(req.getDepAirportCode()));
        entity.setArrAirportCode(upper(req.getArrAirportCode()));
        entity.setTruckTotal(total);
        entity.setDispatchTime(req.getDispatchTime());
        entity.setStatus(StringUtils.hasText(req.getStatus()) ? upper(req.getStatus()) : "SCHEDULED");
        entity.setRemark(req.getRemark());

        if (id != null) {
            truckMapper.updateById(entity);
            detailMapper.delete(new LambdaQueryWrapper<BkgTruckDetail>().eq(BkgTruckDetail::getTruckId, id));
            waybillMapper.delete(new LambdaQueryWrapper<BkgTruckWaybill>().eq(BkgTruckWaybill::getTruckId, id));
        } else {
            truckMapper.insert(entity);
        }

        for (BookingExecutionDtos.TruckDetailItem d : req.getDetails()) {
            BkgTruckDetail row = new BkgTruckDetail();
            row.setTenantId(tenantId);
            row.setTruckId(entity.getId());
            row.setTruckType(upper(d.getTruckType()));
            row.setTruckNum(d.getTruckNum());
            detailMapper.insert(row);
        }
        if (req.getWaybills() != null) {
            for (BookingExecutionDtos.TruckWaybillItem wb : req.getWaybills()) {
                BkgTruckWaybill row = new BkgTruckWaybill();
                row.setTenantId(tenantId);
                row.setTruckId(entity.getId());
                row.setAwbPrefix(wb.getAwbPrefix().trim());
                row.setAwbNo(wb.getAwbNo().trim());
                row.setResId(wb.getResId());
                row.setAwbUpdateTime(LocalDateTime.now());
                waybillMapper.insert(row);
            }
        }
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTruck(Long id) {
        if (truckMapper.selectById(id) == null) {
            throw new BusinessException(404, "包车调度单不存在: " + id);
        }
        detailMapper.delete(new LambdaQueryWrapper<BkgTruckDetail>().eq(BkgTruckDetail::getTruckId, id));
        waybillMapper.delete(new LambdaQueryWrapper<BkgTruckWaybill>().eq(BkgTruckWaybill::getTruckId, id));
        truckMapper.deleteById(id);
    }

    private BookingExecutionDtos.TruckVO toVO(BkgTruck t) {
        List<BookingExecutionDtos.TruckDetailItem> details = detailMapper.selectList(
                        new LambdaQueryWrapper<BkgTruckDetail>().eq(BkgTruckDetail::getTruckId, t.getId()))
                .stream().map(d -> {
                    BookingExecutionDtos.TruckDetailItem item = new BookingExecutionDtos.TruckDetailItem();
                    item.setTruckType(d.getTruckType());
                    item.setTruckNum(d.getTruckNum());
                    return item;
                }).toList();
        List<BookingExecutionDtos.TruckWaybillItem> waybills = waybillMapper.selectList(
                        new LambdaQueryWrapper<BkgTruckWaybill>().eq(BkgTruckWaybill::getTruckId, t.getId()))
                .stream().map(w -> {
                    BookingExecutionDtos.TruckWaybillItem item = new BookingExecutionDtos.TruckWaybillItem();
                    item.setAwbPrefix(w.getAwbPrefix());
                    item.setAwbNo(w.getAwbNo());
                    item.setResId(w.getResId());
                    return item;
                }).toList();
        return new BookingExecutionDtos.TruckVO(
                t.getId(), t.getTruckNo(), t.getCarrierCode(), t.getFlightNo(), t.getFlightDate(),
                t.getDepAirportCode(), t.getArrAirportCode(), t.getTruckTotal(), t.getDispatchTime(),
                t.getStatus(), t.getRemark(), details, waybills);
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
