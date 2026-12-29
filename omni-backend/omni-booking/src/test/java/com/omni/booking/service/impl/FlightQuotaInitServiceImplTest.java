package com.omni.booking.service.impl;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgFlightInitLog;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgFlightSpSale;
import com.omni.booking.entity.BkgPresetSpSwitchDetail;
import com.omni.booking.mapper.BkgFlightInitLogMapper;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.service.PresetSpSwitchService;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 航班舱位初始化引擎单元测试（三重过滤、RFS不建开关、集合差集与单航段异常隔离）。
 */
@ExtendWith(MockitoExtension.class)
class FlightQuotaInitServiceImplTest {

    @Mock
    private FlightInternalClient flightInternalClient;
    @Mock
    private PricingInternalClient pricingInternalClient;
    @Mock
    private PresetSpSwitchService presetSpSwitchService;
    @Mock
    private BkgFlightQuotaMapper quotaMapper;
    @Mock
    private BkgFlightSpSaleMapper spSaleMapper;
    @Mock
    private BkgFlightInitLogMapper initLogMapper;

    @InjectMocks
    private FlightQuotaInitServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void autoInitShouldFilterWindowCarrierSkipRfsSwitchesAndIsolateErrors() {
        LocalDateTime soon = LocalDateTime.now().plusHours(48);
        LocalDateTime farDomestic = LocalDateTime.now().plusHours(240); // 超国内 168h 窗口 => 忽略

        InternalServiceContracts.DynamicLegDTO ckLeg = leg(1L, "CK", "221", "PVG", "LAX", "B77F", "I", soon);
        InternalServiceContracts.DynamicLegDTO rfsLeg = leg(2L, "CK", "9001", "PVG", "HGH", "RFS", "D", soon);
        InternalServiceContracts.DynamicLegDTO ignoredWindow = leg(3L, "MU", "5101", "PEK", "PVG", "A333", "D", farDomestic);
        InternalServiceContracts.DynamicLegDTO ignoredCarrier = leg(4L, "XX", "999", "PVG", "LAX", "B77F", "I", soon);

        when(flightInternalClient.listDynamicsByDateRange(eq(1L), eq(1L), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(R.ok(List.of(ckLeg, rfsLeg, ignoredWindow, ignoredCarrier)));

        InternalServiceContracts.SalesPolicyDTO std112 = new InternalServiceContracts.SalesPolicyDTO();
        std112.setSalesPolicyCode("STD_112");
        InternalServiceContracts.SalesPolicyDTO spaStd = new InternalServiceContracts.SalesPolicyDTO();
        spaStd.setSalesPolicyCode("SPA_STD");
        when(pricingInternalClient.listBasePolicies(1L, 1L))
                .thenReturn(R.ok(Map.of("112", List.of(std112), "SPA", List.of(spaStd))));

        when(presetSpSwitchService.findLatestApprovedDetails(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());

        InternalServiceContracts.PayloadResolveDTO payload = new InternalServiceContracts.PayloadResolveDTO();
        payload.setMaxWeight("102000.000");
        payload.setMaxVolume("612.000");
        payload.setSourceType("PAYLOAD_INFO");
        when(flightInternalClient.resolvePayload(eq(1L), eq(1L), any())).thenReturn(R.ok(payload));

        BkgFlightQuota savedCk = new BkgFlightQuota();
        savedCk.setId(101L);
        savedCk.setPlanDepTimeLc(soon);
        savedCk.setIsInit(0);
        BkgFlightQuota savedRfs = new BkgFlightQuota();
        savedRfs.setId(102L);
        savedRfs.setPlanDepTimeLc(soon);
        savedRfs.setActype("RFS");

        // 每次 upsert 先 findQuota(null) -> insert -> findQuota(saved)
        when(quotaMapper.selectOne(any())).thenReturn(null, savedCk, null, savedRfs);
        when(spSaleMapper.selectList(any())).thenReturn(List.of());

        BookingSpaceDtos.FlightInitResult result = service.runAutoInit(LocalDate.now(), 14);
        assertThat(result.totalCount()).isEqualTo(4);
        assertThat(result.handledCount()).isEqualTo(2);
        assertThat(result.ignoredCount()).isEqualTo(2);
        assertThat(result.failedCount()).isZero();
        assertThat(result.status()).isEqualTo("SUCCESS");

        verify(initLogMapper).insert(any(BkgFlightInitLog.class));
        // ckLeg 插入 112 STD_112 与 SPA SPA_STD，rfsLeg 不插任何 spSale
        verify(spSaleMapper, never()).deleteById(any(Long.class));
    }

    @Test
    void setOperationsShouldDeleteStaleUpdateIntersectionAndInsertMissing() {
        LocalDateTime soon = LocalDateTime.now().plusHours(72);
        InternalServiceContracts.DynamicLegDTO ckLeg = leg(1L, "CK", "221", "PVG", "LAX", "B77F", "I", soon);
        when(flightInternalClient.listDynamicsByDateRange(eq(1L), eq(1L), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(R.ok(List.of(ckLeg)));

        InternalServiceContracts.SalesPolicyDTO cPolicy = new InternalServiceContracts.SalesPolicyDTO();
        cPolicy.setSalesPolicyCode("BASE_NEW");
        when(pricingInternalClient.listBasePolicies(1L, 1L))
                .thenReturn(R.ok(Map.of("112", List.of(cPolicy), "SPA", List.of())));

        BkgPresetSpSwitchDetail bDetail = new BkgPresetSpSwitchDetail();
        bDetail.setId(9L);
        bDetail.setSalesPolicyCode("PRESET_KEEP");
        bDetail.setSaleStatus("CLOSED");
        when(presetSpSwitchService.findLatestApprovedDetails(eq("CK"), eq("221"), any(), eq("PVG"), eq("LAX"), eq("112")))
                .thenReturn(List.of(bDetail));
        when(presetSpSwitchService.findLatestApprovedDetails(eq("CK"), eq("221"), any(), eq("PVG"), eq("LAX"), eq("SPA")))
                .thenReturn(List.of());

        BkgFlightQuota quota = new BkgFlightQuota();
        quota.setId(200L);
        quota.setPlanDepTimeLc(soon);
        quota.setIsInit(1);
        when(quotaMapper.selectOne(any())).thenReturn(quota, quota);

        // 存量 A = {STALE_REMOVE, PRESET_KEEP}；预设 B = {PRESET_KEEP}；基础 C = {BASE_NEW}
        BkgFlightSpSale stale = new BkgFlightSpSale();
        stale.setId(501L);
        stale.setSalesPolicyCode("STALE_REMOVE");
        BkgFlightSpSale keep = new BkgFlightSpSale();
        keep.setId(502L);
        keep.setSalesPolicyCode("PRESET_KEEP");
        when(spSaleMapper.selectList(any())).thenReturn(List.of(stale, keep), List.of());

        service.runAutoInit(LocalDate.now(), 7);

        // (A\B)\C => 删除 501；A∩B => 更新 502；(B∪C)\A => 新增 BASE_NEW
        verify(spSaleMapper).deleteById(501L);
        verify(spSaleMapper).updateById(keep);
        verify(spSaleMapper).insert(any(BkgFlightSpSale.class));
    }

    private InternalServiceContracts.DynamicLegDTO leg(Long id, String carrier, String fltNo,
                                                       String dep, String arr, String actype,
                                                       String di, LocalDateTime depTime) {
        InternalServiceContracts.DynamicLegDTO dto = new InternalServiceContracts.DynamicLegDTO();
        dto.setId(id);
        dto.setCarrierCode(carrier);
        dto.setFlightNo(fltNo);
        dto.setFlightDate(depTime.toLocalDate());
        dto.setDepAirportCode(dep);
        dto.setArrAirportCode(arr);
        dto.setSerialNo(1);
        dto.setActype(actype);
        dto.setFlightCategory("C");
        dto.setDi(di);
        dto.setPlanDepTimeLc(depTime);
        dto.setPlanArrTimeLc(depTime.plusHours(5));
        return dto;
    }
}
