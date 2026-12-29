package com.omni.booking.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgCbaMsgLog;
import com.omni.booking.entity.BkgCbaPublish;
import com.omni.booking.entity.BkgCbaPublishContent;
import com.omni.booking.entity.BkgCbaPublishLeg;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgCbaFlightRemarkMapper;
import com.omni.booking.mapper.BkgCbaMsgLogMapper;
import com.omni.booking.mapper.BkgCbaPublishContentMapper;
import com.omni.booking.mapper.BkgCbaPublishLegMapper;
import com.omni.booking.mapper.BkgCbaPublishMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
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
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-08 Step 8.1 CBA 装机计划、预配载仿真与 IATA FBL 报文生成器单元测试。
 */
@ExtendWith(MockitoExtension.class)
class CbaPreloadingAndFblTest {

    @Mock private FlightInternalClient flightInternalClient;
    @Mock private BkgSegmentMapper segmentMapper;
    @Mock private BkgReservationMapper reservationMapper;
    @Mock private BkgPullGoodsItemMapper pullGoodsItemMapper;
    @Mock private BkgCbaFlightRemarkMapper flightRemarkMapper;
    @Mock private BkgCbaPublishMapper publishMapper;
    @Mock private BkgCbaPublishLegMapper publishLegMapper;
    @Mock private BkgCbaPublishContentMapper publishContentMapper;
    @Mock private BkgCbaMsgLogMapper msgLogMapper;
    @Mock private ReliableMessageRelay reliableMessageRelay;

    private PreloadingSimulatorServiceImpl preloadingService;
    private FblMessageSimulator fblSimulator;
    private CbaPublishServiceImpl cbaService;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "controller"));
        preloadingService = new PreloadingSimulatorServiceImpl(flightInternalClient);
        fblSimulator = new FblMessageSimulator();
        cbaService = new CbaPublishServiceImpl(
                segmentMapper, reservationMapper, pullGoodsItemMapper, flightRemarkMapper,
                publishMapper, publishLegMapper, publishContentMapper, msgLogMapper,
                preloadingService, fblSimulator, reliableMessageRelay, new ObjectMapper().findAndRegisterModules());
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void preloadingSimulatorShouldDetectOverloadWarningAtBoundary() {
        LocalDate d = LocalDate.of(2026, 9, 15);
        InternalServiceContracts.DynamicLegDTO leg = new InternalServiceContracts.DynamicLegDTO();
        leg.setId(9L);
        leg.setCarrierCode("MU");
        leg.setFlightNo("587");
        when(flightInternalClient.listDynamicsByDateRange(1L, 1L, d, d, "PVG", null, true))
                .thenReturn(R.ok(List.of(leg)));
        InternalServiceContracts.PayloadResolveDTO payload = new InternalServiceContracts.PayloadResolveDTO();
        payload.setMaxWeight("10000.000");
        payload.setMaxVolume("60.000");
        when(flightInternalClient.resolvePayload(1L, 1L, 9L)).thenReturn(R.ok(payload));

        BookingDownstreamDtos.PreloadingPlanStatusVO ok = preloadingService.evaluate(
                1L, "MU", "587", d, "PVG", new BigDecimal("8000"), new BigDecimal("40"), 4);
        assertThat(ok.overloadWarning()).isFalse();
        assertThat(ok.loadRatePct()).isEqualTo("80.00");

        BookingDownstreamDtos.PreloadingPlanStatusVO over = preloadingService.evaluate(
                1L, "MU", "587", d, "PVG", new BigDecimal("10500"), new BigDecimal("40"), 6);
        assertThat(over.overloadWarning()).isTrue();
        assertThat(over.loadRatePct()).isEqualTo("105.00");
        assertThat(over.uldBalanceAdvice()).contains("超载预警");
    }

    @Test
    void fblSimulatorShouldProduceStandardCargoImpFbl4Message() {
        BkgCbaPublish pub = new BkgCbaPublish();
        pub.setPublishCount(2);
        pub.setCarrierCode("MU");
        pub.setFlightNo("587");
        pub.setFlightDate(LocalDate.of(2026, 9, 15));
        pub.setAirportCode("PVG");
        pub.setActype("B77F");
        pub.setFlightRemark("KEEP DRY");

        BkgCbaPublishLeg leg = new BkgCbaPublishLeg();
        leg.setId(1L);
        leg.setOriAirportCode("PVG");
        leg.setDestiAirportCode("LAX");

        BkgCbaPublishContent content = new BkgCbaPublishContent();
        content.setLegId(1L);
        content.setAwbPrefix("112");
        content.setAwbNo("10000012");
        content.setOrigin("PVG");
        content.setDest("LAX");
        content.setCfmPieces(12);
        content.setCfmWeight(new BigDecimal("450.500"));
        content.setCfmVolume(new BigDecimal("2.750"));
        content.setCargoDesc("ELECTRONICS");
        content.setSphcd("ELM,PER");

        String fbl = fblSimulator.buildFblMessage(pub, List.of(leg), List.of(content));
        assertThat(fbl).startsWith("FBL/4\n2/MU587/15SEP/PVG/B77F\nLAX\n");
        assertThat(fbl).contains("112-10000012PVGLAX/T12K450.5MC2.75/ELECTRONICS/ELM/PER");
        assertThat(fbl).contains("OSI/KEEP DRY");
        assertThat(fbl).endsWith("LAST");
    }

    @Test
    void publishCbaShouldExcludeParentWithConfirmedChildrenAndSendOutbox() {
        LocalDate d = LocalDate.of(2026, 9, 15);
        BkgSegment parentSeg = new BkgSegment();
        parentSeg.setId(10L);
        parentSeg.setResId(100L);
        parentSeg.setDepAirportCode("PVG");
        parentSeg.setArrAirportCode("LAX");
        parentSeg.setCfmPieces(50);
        parentSeg.setCfmWeight(new BigDecimal("500.000"));
        parentSeg.setCfmVolume(new BigDecimal("3.000"));
        parentSeg.setStatus("SS");

        BkgSegment childSeg = new BkgSegment();
        childSeg.setId(11L);
        childSeg.setResId(101L);
        childSeg.setParentSegmentId(10L);
        childSeg.setDepAirportCode("PVG");
        childSeg.setArrAirportCode("LAX");
        childSeg.setCfmPieces(20);
        childSeg.setCfmWeight(new BigDecimal("220.000"));
        childSeg.setCfmVolume(new BigDecimal("1.200"));
        childSeg.setStatus("SS");

        BkgReservation parentRes = new BkgReservation();
        parentRes.setId(100L);
        parentRes.setCargoDesc("PARENT BLOCK");
        BkgReservation childRes = new BkgReservation();
        childRes.setId(101L);
        childRes.setParentResId(100L);
        childRes.setAwbPrefix("112");
        childRes.setAwbNo("10000012");
        childRes.setCargoDesc("CHILD CARGO");

        when(segmentMapper.selectList(any())).thenReturn(List.of(parentSeg, childSeg));
        when(reservationMapper.selectBatchIds(any())).thenReturn(List.of(parentRes, childRes));
        when(pullGoodsItemMapper.selectList(any())).thenReturn(List.of());
        when(flightRemarkMapper.selectOne(any())).thenReturn(null);
        when(publishMapper.selectOne(any())).thenReturn(null);
        when(flightInternalClient.listDynamicsByDateRange(any(), any(), any(), any(), any(), any(), eq(true)))
                .thenReturn(R.ok(List.of()));

        AtomicLong seq = new AtomicLong(1000L);
        doAnswer(inv -> { ((BkgCbaPublish) inv.getArgument(0)).setId(seq.incrementAndGet()); return 1; })
                .when(publishMapper).insert(any(BkgCbaPublish.class));
        doAnswer(inv -> { ((BkgCbaPublishLeg) inv.getArgument(0)).setId(seq.incrementAndGet()); return 1; })
                .when(publishLegMapper).insert(any(BkgCbaPublishLeg.class));
        doAnswer(inv -> { ((BkgCbaPublishContent) inv.getArgument(0)).setId(seq.incrementAndGet()); return 1; })
                .when(publishContentMapper).insert(any(BkgCbaPublishContent.class));
        doAnswer(inv -> { ((BkgCbaMsgLog) inv.getArgument(0)).setId(seq.incrementAndGet()); return 1; })
                .when(msgLogMapper).insert(any(BkgCbaMsgLog.class));

        BookingDownstreamDtos.CbaPublishRequest req = new BookingDownstreamDtos.CbaPublishRequest();
        req.setCarrierCode("MU");
        req.setFlightNo("587");
        req.setFlightDate(d);
        req.setAirportCode("PVG");

        BookingDownstreamDtos.CbaPublishVO vo = cbaService.publishCba(req);

        assertThat(vo.publishCount()).isEqualTo(1);
        assertThat(vo.totalPcs()).isEqualTo(20);
        assertThat(vo.totalWeight()).isEqualTo("220.000");
        assertThat(vo.fblText()).contains("112-10000012");
        verify(reliableMessageRelay, times(2))
                .send(eq(CbaPublishServiceImpl.CBA_OUTBOX_BINDING), any(), eq(1L), any());
    }
}
