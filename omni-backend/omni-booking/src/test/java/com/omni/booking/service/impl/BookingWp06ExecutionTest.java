package com.omni.booking.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.entity.BkgAttachment;
import com.omni.booking.entity.BkgCargoStockAwb;
import com.omni.booking.entity.BkgCargoStockUld;
import com.omni.booking.entity.BkgCbaFlightOperation;
import com.omni.booking.entity.BkgCbaFlightRemark;
import com.omni.booking.entity.BkgCbaFlightRemarkLog;
import com.omni.booking.entity.BkgCbaMsgLog;
import com.omni.booking.entity.BkgCbaPublish;
import com.omni.booking.entity.BkgCbaPublishContent;
import com.omni.booking.entity.BkgCbaPublishLeg;
import com.omni.booking.entity.BkgExceedGoods;
import com.omni.booking.entity.BkgPullGoodsItem;
import com.omni.booking.entity.BkgPullGoodsUld;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.entity.BkgTruck;
import com.omni.booking.entity.BkgTruckDetail;
import com.omni.booking.entity.BkgTruckWaybill;
import com.omni.booking.mapper.BkgAttachmentMapper;
import com.omni.booking.mapper.BkgCargoStockAwbMapper;
import com.omni.booking.mapper.BkgCargoStockUldMapper;
import com.omni.booking.mapper.BkgCbaFlightOperationMapper;
import com.omni.booking.mapper.BkgCbaFlightRemarkLogMapper;
import com.omni.booking.mapper.BkgCbaFlightRemarkMapper;
import com.omni.booking.mapper.BkgCbaMsgLogMapper;
import com.omni.booking.mapper.BkgCbaPublishContentMapper;
import com.omni.booking.mapper.BkgCbaPublishLegMapper;
import com.omni.booking.mapper.BkgCbaPublishMapper;
import com.omni.booking.mapper.BkgExceedGoodsMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgPullGoodsUldMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.mapper.BkgTruckDetailMapper;
import com.omni.booking.mapper.BkgTruckMapper;
import com.omni.booking.mapper.BkgTruckWaybillMapper;
import com.omni.booking.service.PreloadingSimulatorService;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.common.core.mq.ReliableMessageRelay;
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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-06 CBA 全模态/FBL 过滤/双粒度备注审计、拉货跨板与 BULK 置底分组、超限货物与包车调度单元测试。
 *
 * @author Omni-Stack Team
 */
@ExtendWith(MockitoExtension.class)
class BookingWp06ExecutionTest {

    @Mock private BkgSegmentMapper segmentMapper;
    @Mock private BkgReservationMapper reservationMapper;
    @Mock private BkgPullGoodsItemMapper pullGoodsItemMapper;
    @Mock private BkgPullGoodsUldMapper pullGoodsUldMapper;
    @Mock private BkgCargoStockUldMapper stockUldMapper;
    @Mock private BkgCargoStockAwbMapper stockAwbMapper;
    @Mock private BkgCbaFlightRemarkMapper flightRemarkMapper;
    @Mock private BkgCbaFlightRemarkLogMapper flightRemarkLogMapper;
    @Mock private BkgCbaFlightOperationMapper operationMapper;
    @Mock private BkgCbaPublishMapper publishMapper;
    @Mock private BkgCbaPublishLegMapper publishLegMapper;
    @Mock private BkgCbaPublishContentMapper publishContentMapper;
    @Mock private BkgCbaMsgLogMapper msgLogMapper;
    @Mock private PreloadingSimulatorService preloadingService;
    @Mock private ReliableMessageRelay reliableMessageRelay;
    @Mock private FlightDepartureGuard flightDepartureGuard;
    @Mock private FlightInternalClient flightInternalClient;
    @Mock private BkgExceedGoodsMapper exceedGoodsMapper;
    @Mock private BkgAttachmentMapper attachmentMapper;
    @Mock private BkgTruckMapper truckMapper;
    @Mock private BkgTruckDetailMapper truckDetailMapper;
    @Mock private BkgTruckWaybillMapper truckWaybillMapper;

    private CbaPublishServiceImpl cbaService;
    private PullGoodsServiceImpl pullGoodsService;
    private ExceedGoodsServiceImpl exceedGoodsService;
    private TruckServiceImpl truckService;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "cargo_ctrl"));
        cbaService = new CbaPublishServiceImpl(
                segmentMapper, reservationMapper, pullGoodsItemMapper, flightRemarkMapper,
                publishMapper, publishLegMapper, publishContentMapper, msgLogMapper,
                preloadingService, new FblMessageSimulator(), reliableMessageRelay,
                new ObjectMapper().findAndRegisterModules(),
                operationMapper, flightRemarkLogMapper);
        pullGoodsService = new PullGoodsServiceImpl(
                stockUldMapper, stockAwbMapper, pullGoodsUldMapper, pullGoodsItemMapper,
                flightDepartureGuard, flightInternalClient);
        exceedGoodsService = new ExceedGoodsServiceImpl(
                exceedGoodsMapper, reservationMapper, segmentMapper, attachmentMapper, flightInternalClient);
        truckService = new TruckServiceImpl(truckMapper, truckDetailMapper, truckWaybillMapper);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void cbaShouldIncludeNoAwbPerPlaceholderExcludeGenAndSkipNoAwbInFbl() {
        LocalDate d = LocalDate.of(2026, 9, 20);
        // 1. 有单号正式票
        BkgSegment s1 = seg(1L, 10L, "PVG", "LAX", 10, "200.000", "1.200");
        BkgReservation r1 = res(10L, "112", "10000012", "GEN", "ELECTRONICS");
        // 2. 无单号但含 PER 特货 → 允许进 CBA 计划池，但 FBL/4 报文自动跳过
        BkgSegment s2 = seg(2L, 11L, "PVG", "LAX", 5, "100.000", "0.800");
        BkgReservation r2 = res(11L, null, null, "PER", "FRESH FRUIT");
        // 3. 无单号普货 GEN → 禁止进入 CBA 计划池
        BkgSegment s3 = seg(3L, 12L, "PVG", "LAX", 8, "150.000", "1.000");
        BkgReservation r3 = res(12L, null, null, "GEN", "PLAIN BOX");

        when(segmentMapper.selectList(any())).thenReturn(List.of(s1, s2, s3));
        when(reservationMapper.selectBatchIds(any())).thenReturn(List.of(r1, r2, r3));
        when(pullGoodsItemMapper.selectList(any())).thenReturn(List.of());
        when(publishMapper.selectOne(any())).thenReturn(null);
        when(preloadingService.evaluate(any(), any(), any(), any(), any(), any(), any(), any(int.class)))
                .thenReturn(new BookingDownstreamDtos.PreloadingPlanStatusVO("5000.000", "50.000", "300.000", "2.000", "6.00", "4.00", false, "OK"));

        AtomicLong seq = new AtomicLong(100L);
        doAnswer(inv -> { ((BkgCbaPublish) inv.getArgument(0)).setId(seq.incrementAndGet()); return 1; })
                .when(publishMapper).insert(any(BkgCbaPublish.class));
        doAnswer(inv -> { ((BkgCbaPublishLeg) inv.getArgument(0)).setId(seq.incrementAndGet()); return 1; })
                .when(publishLegMapper).insert(any(BkgCbaPublishLeg.class));
        doAnswer(inv -> { ((BkgCbaPublishContent) inv.getArgument(0)).setId(seq.incrementAndGet()); return 1; })
                .when(publishContentMapper).insert(any(BkgCbaPublishContent.class));

        BookingDownstreamDtos.CbaPublishRequest req = new BookingDownstreamDtos.CbaPublishRequest();
        req.setCarrierCode("MU");
        req.setFlightNo("587");
        req.setFlightDate(d);
        req.setAirportCode("PVG");

        BookingDownstreamDtos.CbaPublishVO vo = cbaService.publishCba(req);

        // s1 + s2 = 15 pcs / 300 kg (s3 excluded)
        assertThat(vo.totalPcs()).isEqualTo(15);
        assertThat(vo.totalWeight()).isEqualTo("300.000");
        // FBL contains 112-10000012 but skips no-AWB PER placeholder
        assertThat(vo.fblText()).contains("112-10000012");
        assertThat(vo.fblText()).doesNotContain("FRESH FRUIT");
        // Operation audit (PUB) + per-leg msg log persisted
        verify(operationMapper).insert(any(BkgCbaFlightOperation.class));
        verify(msgLogMapper, atLeastOnce()).insert(any(BkgCbaMsgLog.class));
    }

    @Test
    void cbaRemarkShouldPersistAuditLogAndExportValidPdfAndCsv() {
        LocalDate d = LocalDate.of(2026, 9, 20);
        when(flightRemarkMapper.selectOne(any())).thenReturn(null);
        BookingDownstreamDtos.CbaFlightRemarkRequest req = new BookingDownstreamDtos.CbaFlightRemarkRequest();
        req.setCarrierCode("MU");
        req.setFlightNo("587");
        req.setFlightDate(d);
        req.setOrigin("PVG");
        req.setDest("LAX");
        req.setRemark("KEEP COOL 2-8C");

        cbaService.saveFlightRemark(req);
        verify(flightRemarkMapper).insert(any(BkgCbaFlightRemark.class));
        verify(flightRemarkLogMapper).insert(any(BkgCbaFlightRemarkLog.class));

        // PDF & CSV export
        BkgCbaPublish pub = new BkgCbaPublish();
        pub.setId(500L);
        pub.setPublishCount(1);
        pub.setCarrierCode("MU");
        pub.setFlightNo("587");
        pub.setFlightDate(d);
        pub.setAirportCode("PVG");
        pub.setTotalPcs(10);
        pub.setTotalWeight(new BigDecimal("200.000"));
        pub.setTotalVol(new BigDecimal("1.200"));
        when(publishMapper.selectById(500L)).thenReturn(pub);
        BkgCbaPublishContent c = new BkgCbaPublishContent();
        c.setAwbPrefix("112");
        c.setAwbNo("10000012");
        c.setOrigin("PVG");
        c.setDest("LAX");
        c.setCfmPieces(10);
        c.setCfmWeight(new BigDecimal("200.000"));
        c.setCfmVolume(new BigDecimal("1.200"));
        when(publishContentMapper.selectList(any())).thenReturn(List.of(c));

        byte[] pdf = cbaService.exportCbaPdf(500L);
        assertThat(new String(pdf, 0, 8, StandardCharsets.US_ASCII)).startsWith("%PDF-1.4");
        verify(operationMapper, atLeastOnce()).insert(any(BkgCbaFlightOperation.class));

        byte[] csv = cbaService.exportCbaCsv(500L);
        assertThat(new String(csv, StandardCharsets.UTF_8)).contains("112-10000012");
    }

    @Test
    void pullGoodsShouldEnforceCrossBoardConsistencyWholeBoardRouteAndBulkLastGrouping() {
        // 1. 跨板非 BULK 同运单补运航班冲突
        BkgCargoStockUld uld = new BkgCargoStockUld();
        uld.setId(1L);
        uld.setBoardNo("PMC002");
        uld.setUldType("PMC");
        uld.setDepAirportCode("PVG");
        uld.setArrAirportCode("LAX");
        uld.setBoardWeight(new BigDecimal("300.000"));
        when(stockUldMapper.selectById(1L)).thenReturn(uld);

        BkgCargoStockAwb stockAwb = new BkgCargoStockAwb();
        stockAwb.setId(10L);
        stockAwb.setStockUldId(1L);
        stockAwb.setAwbPrefix("112");
        stockAwb.setAwbNo("10000012");
        stockAwb.setCarrierCode("MU");
        stockAwb.setFlightNo("587");
        stockAwb.setFlightDate(LocalDate.of(2026, 9, 10));
        stockAwb.setDepAirportCode("PVG");
        stockAwb.setArrAirportCode("LAX");
        stockAwb.setStockPieces(10);
        stockAwb.setStockWeight(new BigDecimal("200.000"));
        when(stockAwbMapper.selectList(any())).thenReturn(List.of(stockAwb));

        BkgPullGoodsUld existingPullUld = new BkgPullGoodsUld();
        existingPullUld.setId(50L);
        existingPullUld.setBoardNo("PMC001");
        existingPullUld.setUldType("PMC");
        BkgPullGoodsItem otherBoardItem = new BkgPullGoodsItem();
        otherBoardItem.setId(88L);
        otherBoardItem.setUldId(50L);
        otherBoardItem.setAwbPrefix("112");
        otherBoardItem.setAwbNo("10000012");
        otherBoardItem.setRepCarrierCode("MU");
        otherBoardItem.setRepFlightNo("589");
        otherBoardItem.setRepFlightDate(LocalDate.of(2026, 9, 11));

        when(pullGoodsUldMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> { ((BkgPullGoodsUld) inv.getArgument(0)).setId(51L); return 1; })
                .when(pullGoodsUldMapper).insert(any(BkgPullGoodsUld.class));
        when(flightDepartureGuard.isFlightDeparted(any(), any(), any(), any(), any(), any())).thenReturn(false);
        when(pullGoodsItemMapper.selectList(any())).thenReturn(List.of(otherBoardItem));
        when(pullGoodsUldMapper.selectBatchIds(any())).thenReturn(List.of(existingPullUld));

        BookingDownstreamDtos.PullGoodsItemInput in = new BookingDownstreamDtos.PullGoodsItemInput();
        in.setStockAwbId(10L);
        in.setRepCarrierCode("MU");
        in.setRepFlightNo("587");
        in.setRepFlightDate(LocalDate.of(2026, 9, 11));
        in.setRepPieces(5);
        in.setRepWeight(new BigDecimal("100.000"));
        BookingDownstreamDtos.SavePullGoodsRequest req = new BookingDownstreamDtos.SavePullGoodsRequest();
        req.setStockUldId(1L);
        req.setItems(List.of(in));

        assertThatThrownBy(() -> pullGoodsService.savePullGoods(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("跨板");

        // 2. listGroupedByUld 将 BULK 置底
        BkgPullGoodsUld bulkUld = new BkgPullGoodsUld();
        bulkUld.setId(1L);
        bulkUld.setBoardNo("BULK-1");
        bulkUld.setUldType("BULK");
        bulkUld.setDepAirportCode("PVG");
        bulkUld.setArrAirportCode("LAX");
        BkgPullGoodsUld pmcUld = new BkgPullGoodsUld();
        pmcUld.setId(2L);
        pmcUld.setBoardNo("PMC100");
        pmcUld.setUldType("PMC");
        pmcUld.setDepAirportCode("PVG");
        pmcUld.setArrAirportCode("LAX");
        BkgPullGoodsItem bulkItem = new BkgPullGoodsItem();
        bulkItem.setId(201L);
        bulkItem.setUldId(1L);
        bulkItem.setBoardNo("BULK-1");
        bulkItem.setAwbPrefix("112");
        bulkItem.setAwbNo("10000012");
        bulkItem.setRepPieces(3);
        bulkItem.setRepWeight(new BigDecimal("60.000"));
        bulkItem.setFee(new BigDecimal("120.00"));
        BkgPullGoodsItem pmcItem = new BkgPullGoodsItem();
        pmcItem.setId(202L);
        pmcItem.setUldId(2L);
        pmcItem.setBoardNo("PMC100");
        pmcItem.setAwbPrefix("112");
        pmcItem.setAwbNo("10000023");
        pmcItem.setRepPieces(5);
        pmcItem.setRepWeight(new BigDecimal("100.000"));
        pmcItem.setFee(new BigDecimal("200.00"));
        when(pullGoodsItemMapper.selectList(any())).thenReturn(List.of(bulkItem, pmcItem));
        when(pullGoodsUldMapper.selectBatchIds(any())).thenReturn(List.of(bulkUld, pmcUld));

        List<BookingExecutionDtos.PullGoodsUldGroupVO> groups = pullGoodsService.listGroupedByUld(null, null, null, null, null);
        assertThat(groups).hasSize(2);
        assertThat(groups.get(0).boardNo()).isEqualTo("PMC100");
        assertThat(groups.get(1).bulk()).isTrue();
    }

    @Test
    void exceedGoodsShouldLoadActypeConstraintsFlagDoorExceededAndExportPdf() {
        BkgReservation res = res(100L, "112", "10000012", "HEA", "TURBINE");
        res.setOrigin("PVG");
        res.setDest("LAX");
        res.setDimsDesc("400x350x220");
        BkgSegment seg = seg(200L, 100L, "PVG", "LAX", 1, "3200.000", "30.000");
        seg.setActype("B77F");
        seg.setCarrierCode("MU");
        seg.setFlightNo("587");
        seg.setFlightDate(LocalDate.of(2026, 9, 25));

        InternalServiceContracts.ActypeConstraintsDTO constraints = new InternalServiceContracts.ActypeConstraintsDTO();
        constraints.setActypeCode("B77F");
        constraints.setMaxDoorWidthCm("300.00");
        constraints.setMaxDoorHeightCm("250.00");
        constraints.setMaxFloorAffordability("5000.00");

        when(reservationMapper.selectOne(any())).thenReturn(res);
        when(segmentMapper.selectList(any())).thenReturn(List.of(seg));
        when(flightInternalClient.getActypeConstraints(1L, 1L, "B77F")).thenReturn(R.ok(constraints));

        BookingExecutionDtos.ExceedGoodsInitVO init = exceedGoodsService.loadInitByAwb("112", "10000012");
        assertThat(init.actype()).isEqualTo("B77F");
        assertThat(init.maxDoorWidthCm()).isEqualTo("300.00");

        // 保存超宽货物（width 350 > maxDoorWidth 300）→ 标门宽告警
        doAnswer(inv -> { ((BkgExceedGoods) inv.getArgument(0)).setId(77L); return 1; })
                .when(exceedGoodsMapper).insert(any(BkgExceedGoods.class));
        when(attachmentMapper.selectList(any())).thenReturn(List.of());

        BookingExecutionDtos.ExceedGoodsSaveRequest saveReq = new BookingExecutionDtos.ExceedGoodsSaveRequest();
        saveReq.setAwbPrefix("112");
        saveReq.setAwbNo("10000012");
        saveReq.setResId(100L);
        saveReq.setOrigin("PVG");
        saveReq.setDest("LAX");
        saveReq.setCarrierCode("MU");
        saveReq.setFlightNo("587");
        saveReq.setFlightDate(LocalDate.of(2026, 9, 25));
        saveReq.setActype("B77F");
        saveReq.setWidthCm(new BigDecimal("350.00"));
        saveReq.setHeightCm(new BigDecimal("220.00"));
        saveReq.setSingleMaxWeight(new BigDecimal("3200.00"));

        BookingExecutionDtos.ExceedGoodsVO saved = exceedGoodsService.saveExceedGoods(null, saveReq);
        assertThat(saved.doorCheckPassed()).isFalse();
        assertThat(saved.doorCheckMessage()).contains("舱门宽");

        BkgExceedGoods entity = new BkgExceedGoods();
        entity.setId(77L);
        entity.setAwbPrefix("112");
        entity.setAwbNo("10000012");
        entity.setCarrierCode("MU");
        entity.setFlightNo("587");
        entity.setFlightDate(LocalDate.of(2026, 9, 25));
        entity.setOrigin("PVG");
        entity.setDest("LAX");
        when(exceedGoodsMapper.selectById(77L)).thenReturn(entity);

        byte[] pdf = exceedGoodsService.exportExceedGoodsPdf(77L);
        assertThat(new String(pdf, 0, 8, StandardCharsets.US_ASCII)).startsWith("%PDF-1.4");
    }

    @Test
    void truckServiceShouldAggregateTotalAndPersistDetailsAndWaybills() {
        doAnswer(inv -> { ((BkgTruck) inv.getArgument(0)).setId(33L); return 1; })
                .when(truckMapper).insert(any(BkgTruck.class));
        BkgTruckDetail d1 = new BkgTruckDetail();
        d1.setTruckType("15T_VAN");
        d1.setTruckNum(2);
        BkgTruckDetail d2 = new BkgTruckDetail();
        d2.setTruckType("20T_FLAT");
        d2.setTruckNum(1);
        when(truckDetailMapper.selectList(any())).thenReturn(List.of(d1, d2));
        BkgTruckWaybill wb = new BkgTruckWaybill();
        wb.setAwbPrefix("112");
        wb.setAwbNo("10000012");
        when(truckWaybillMapper.selectList(any())).thenReturn(List.of(wb));

        BookingExecutionDtos.TruckDetailItem i1 = new BookingExecutionDtos.TruckDetailItem();
        i1.setTruckType("15T_VAN");
        i1.setTruckNum(2);
        BookingExecutionDtos.TruckDetailItem i2 = new BookingExecutionDtos.TruckDetailItem();
        i2.setTruckType("20T_FLAT");
        i2.setTruckNum(1);
        BookingExecutionDtos.TruckWaybillItem wbi = new BookingExecutionDtos.TruckWaybillItem();
        wbi.setAwbPrefix("112");
        wbi.setAwbNo("10000012");

        BookingExecutionDtos.TruckSaveRequest req = new BookingExecutionDtos.TruckSaveRequest();
        req.setCarrierCode("MU");
        req.setFlightNo("587");
        req.setFlightDate(LocalDate.of(2026, 9, 26));
        req.setDepAirportCode("PVG");
        req.setArrAirportCode("SHA");
        req.setDispatchTime(LocalDateTime.of(2026, 9, 26, 8, 30));
        req.setDetails(List.of(i1, i2));
        req.setWaybills(List.of(wbi));

        BookingExecutionDtos.TruckVO vo = truckService.saveTruck(null, req);
        assertThat(vo.truckTotal()).isEqualTo(3);
        assertThat(vo.details()).hasSize(2);
        assertThat(vo.waybills()).hasSize(1);
        verify(truckDetailMapper, atLeastOnce()).insert(any(BkgTruckDetail.class));
        verify(truckWaybillMapper).insert(any(BkgTruckWaybill.class));
    }

    private BkgSegment seg(Long id, Long resId, String dep, String arr, int pcs, String w, String v) {
        BkgSegment s = new BkgSegment();
        s.setId(id);
        s.setResId(resId);
        s.setDepAirportCode(dep);
        s.setArrAirportCode(arr);
        s.setCfmPieces(pcs);
        s.setCfmWeight(new BigDecimal(w));
        s.setCfmVolume(new BigDecimal(v));
        s.setStatus("SS");
        return s;
    }

    private BkgReservation res(Long id, String prefix, String awbNo, String sph, String desc) {
        BkgReservation r = new BkgReservation();
        r.setId(id);
        r.setAwbPrefix(prefix);
        r.setAwbNo(awbNo);
        r.setSphcd(sph);
        r.setCargoDesc(desc);
        return r;
    }
}
