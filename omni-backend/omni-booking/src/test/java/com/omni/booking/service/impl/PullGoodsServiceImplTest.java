package com.omni.booking.service.impl;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgCargoStockAwb;
import com.omni.booking.entity.BkgCargoStockUld;
import com.omni.booking.entity.BkgPullGoodsUld;
import com.omni.booking.mapper.BkgCargoStockAwbMapper;
import com.omni.booking.mapper.BkgCargoStockUldMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgPullGoodsUldMapper;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

/**
 * WP-08 Step 8.2 拉货补运业务规则单元测试（日期倒挂、目标已起飞、非 BULK 航班一致、超库存、整板航段一致）。
 */
@ExtendWith(MockitoExtension.class)
class PullGoodsServiceImplTest {

    @Mock private BkgCargoStockUldMapper stockUldMapper;
    @Mock private BkgCargoStockAwbMapper stockAwbMapper;
    @Mock private BkgPullGoodsUldMapper pullGoodsUldMapper;
    @Mock private BkgPullGoodsItemMapper pullGoodsItemMapper;
    @Mock private FlightDepartureGuard flightDepartureGuard;

    private PullGoodsServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "ops"));
        service = new PullGoodsServiceImpl(
                stockUldMapper, stockAwbMapper, pullGoodsUldMapper, pullGoodsItemMapper,
                flightDepartureGuard);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void earlierRepFlightDateShouldBeRejected() {
        stubStock("PMC001", "PMC", LocalDate.of(2026, 9, 10), 10, "200.000");

        BookingDownstreamDtos.SavePullGoodsRequest req = singleReq(1L, 10L, "MU", "587",
                LocalDate.of(2026, 9, 9), 5, "100.000");

        assertThatThrownBy(() -> service.savePullGoods(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可早于原航班日期");
    }

    @Test
    void departedTargetFlightShouldBeRejected() {
        stubStock("PMC001", "BULK", LocalDate.of(2026, 9, 10), 10, "200.000");
        when(flightDepartureGuard.isFlightDeparted(1L, "MU", "587", LocalDate.of(2026, 9, 11), "PVG", "LAX"))
                .thenReturn(true);

        BookingDownstreamDtos.SavePullGoodsRequest req = singleReq(1L, 10L, "MU", "587",
                LocalDate.of(2026, 9, 11), 5, "100.000");

        assertThatThrownBy(() -> service.savePullGoods(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已起飞");
    }

    @Test
    void nonBulkBoardDifferentRepFlightsForSameAwbShouldBeRejected() {
        stubStock("PMC001", "PMC", LocalDate.of(2026, 9, 10), 10, "200.000");
        when(flightDepartureGuard.isFlightDeparted(any(), any(), any(), any(), any(), any())).thenReturn(false);
        when(pullGoodsItemMapper.selectList(any())).thenReturn(List.of());

        BookingDownstreamDtos.PullGoodsItemInput i1 = item(10L, "MU", "587", LocalDate.of(2026, 9, 11), 4, "80.000");
        BookingDownstreamDtos.PullGoodsItemInput i2 = item(10L, "MU", "589", LocalDate.of(2026, 9, 11), 4, "80.000");
        BookingDownstreamDtos.SavePullGoodsRequest req = new BookingDownstreamDtos.SavePullGoodsRequest();
        req.setStockUldId(1L);
        req.setItems(List.of(i1, i2));

        assertThatThrownBy(() -> service.savePullGoods(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("补运目标航班必须一致");
    }

    @Test
    void exceedingStockQuantityShouldBeRejected() {
        stubStock("BULK-1", "BULK", LocalDate.of(2026, 9, 10), 10, "200.000");
        when(flightDepartureGuard.isFlightDeparted(any(), any(), any(), any(), any(), any())).thenReturn(false);
        when(pullGoodsItemMapper.selectList(any())).thenReturn(List.of());

        BookingDownstreamDtos.SavePullGoodsRequest req = singleReq(1L, 10L, "MU", "587",
                LocalDate.of(2026, 9, 11), 12, "210.000");

        assertThatThrownBy(() -> service.savePullGoods(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("超出库存上限");
    }

    @Test
    void wholeBoardMixedRoutesShouldBeRejected() {
        BkgCargoStockUld uld = new BkgCargoStockUld();
        uld.setId(1L);
        uld.setBoardNo("PMC999");
        uld.setUldType("PMC");
        uld.setDepAirportCode("PVG");
        uld.setArrAirportCode("LAX");
        uld.setBoardWeight(new BigDecimal("300.000"));
        when(stockUldMapper.selectById(1L)).thenReturn(uld);

        BkgCargoStockAwb a1 = awb(10L, "10000012", "PVG", "LAX", LocalDate.of(2026, 9, 10), 5, "100.000");
        BkgCargoStockAwb a2 = awb(11L, "10000001", "PVG", "FRA", LocalDate.of(2026, 9, 10), 5, "100.000");
        when(stockAwbMapper.selectList(any())).thenReturn(List.of(a1, a2));
        when(pullGoodsUldMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> { ((BkgPullGoodsUld) inv.getArgument(0)).setId(99L); return 1; })
                .when(pullGoodsUldMapper).insert(any(BkgPullGoodsUld.class));

        BookingDownstreamDtos.SavePullGoodsRequest req = new BookingDownstreamDtos.SavePullGoodsRequest();
        req.setStockUldId(1L);
        req.setWholeBoardMode(true);
        req.setItems(List.of(
                item(10L, "MU", "587", LocalDate.of(2026, 9, 11), 5, "100.000"),
                item(11L, "MU", "587", LocalDate.of(2026, 9, 11), 5, "100.000")));

        assertThatThrownBy(() -> service.savePullGoods(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("起降站完全一致");
    }

    private void stubStock(String boardNo, String uldType, LocalDate origDate, int pcs, String weight) {
        BkgCargoStockUld uld = new BkgCargoStockUld();
        uld.setId(1L);
        uld.setBoardNo(boardNo);
        uld.setUldType(uldType);
        uld.setDepAirportCode("PVG");
        uld.setArrAirportCode("LAX");
        uld.setBoardWeight(new BigDecimal(weight));
        when(stockUldMapper.selectById(1L)).thenReturn(uld);
        when(stockAwbMapper.selectList(any())).thenReturn(List.of(awb(10L, "10000012", "PVG", "LAX", origDate, pcs, weight)));
        when(pullGoodsUldMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> { ((BkgPullGoodsUld) inv.getArgument(0)).setId(99L); return 1; })
                .when(pullGoodsUldMapper).insert(any(BkgPullGoodsUld.class));
    }

    private BkgCargoStockAwb awb(Long id, String awbNo, String dep, String arr, LocalDate d, int pcs, String weight) {
        BkgCargoStockAwb a = new BkgCargoStockAwb();
        a.setId(id);
        a.setStockUldId(1L);
        a.setAwbPrefix("112");
        a.setAwbNo(awbNo);
        a.setCarrierCode("MU");
        a.setFlightNo("587");
        a.setFlightDate(d);
        a.setDepAirportCode(dep);
        a.setArrAirportCode(arr);
        a.setStockPieces(pcs);
        a.setStockWeight(new BigDecimal(weight));
        a.setUnitPrice(new BigDecimal("20.0000"));
        return a;
    }

    private BookingDownstreamDtos.SavePullGoodsRequest singleReq(Long uldId, Long awbId, String carrier, String flt,
                                                                 LocalDate date, int pcs, String w) {
        BookingDownstreamDtos.SavePullGoodsRequest req = new BookingDownstreamDtos.SavePullGoodsRequest();
        req.setStockUldId(uldId);
        req.setItems(List.of(item(awbId, carrier, flt, date, pcs, w)));
        return req;
    }

    private BookingDownstreamDtos.PullGoodsItemInput item(Long awbId, String carrier, String flt,
                                                          LocalDate date, int pcs, String w) {
        BookingDownstreamDtos.PullGoodsItemInput in = new BookingDownstreamDtos.PullGoodsItemInput();
        in.setStockAwbId(awbId);
        in.setRepCarrierCode(carrier);
        in.setRepFlightNo(flt);
        in.setRepFlightDate(date);
        in.setRepPieces(pcs);
        in.setRepWeight(new BigDecimal(w));
        return in;
    }
}
