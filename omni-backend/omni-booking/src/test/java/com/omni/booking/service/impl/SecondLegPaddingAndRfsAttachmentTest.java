package com.omni.booking.service.impl;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.config.BookingProperties;
import com.omni.booking.entity.BkgAttachment;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgAttachmentMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingFileStorageService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 二程卡班自动补订、本地文件存储防路径穿越与 RFS 附件强校验单元测试。
 */
@ExtendWith(MockitoExtension.class)
class SecondLegPaddingAndRfsAttachmentTest {

    @Mock private FlightInternalClient flightClient;
    @Mock private BkgSegmentMapper segmentMapper;
    @Mock private BkgAttachmentMapper attachmentMapper;

    @TempDir
    Path tempDir;

    @Test
    void secondLegPaddingShouldAutoConfirmWhenPrevSsAndNoSphcd() {
        SecondLegPaddingServiceImpl padService = new SecondLegPaddingServiceImpl(flightClient, segmentMapper);

        BkgReservation res = new BkgReservation();
        res.setId(1L);
        res.setTenantId(1L);
        res.setAwbNo("10000012");
        res.setOrigin("PEK");
        res.setTransfer1("PVG");
        res.setDest("HGH");

        BkgSegment prev = new BkgSegment();
        prev.setDepAirportCode("PEK");
        prev.setArrAirportCode("PVG");
        prev.setCarrierCode("MU");
        prev.setFlightNo("5101");
        prev.setFlightDate(LocalDate.of(2026, 7, 1));
        prev.setStd(LocalDateTime.of(2026, 7, 1, 7, 30));
        prev.setStatus("SS");
        prev.setReqPieces(5);
        prev.setReqWeight(new BigDecimal("200.000"));
        prev.setReqChargeWeight(new BigDecimal("200.000"));
        prev.setReqVolume(new BigDecimal("1.000"));

        InternalServiceContracts.RfsRouteDTO route = new InternalServiceContracts.RfsRouteDTO();
        route.setTransHours(3);
        when(flightClient.matchRfsRoute(1L, 1L, "PVG", "HGH", prev.getFlightDate())).thenReturn(R.ok(route));

        InternalServiceContracts.DynamicLegDTO prevLeg = new InternalServiceContracts.DynamicLegDTO();
        prevLeg.setPlanArrTimeLc(LocalDateTime.of(2026, 7, 1, 9, 50));
        when(flightClient.getDynamicByKey(1L, 1L, "MU", "5101", prev.getFlightDate(), "PEK", "PVG"))
                .thenReturn(R.ok(prevLeg));

        InternalServiceContracts.DynamicLegDTO rfsLeg = new InternalServiceContracts.DynamicLegDTO();
        rfsLeg.setCarrierCode("CK");
        rfsLeg.setFlightNo("9001");
        rfsLeg.setFlightDate(LocalDate.of(2026, 7, 1));
        rfsLeg.setDepAirportCode("PVG");
        rfsLeg.setArrAirportCode("HGH");
        rfsLeg.setActype("RFS");
        rfsLeg.setPlanDepTimeLc(LocalDateTime.of(2026, 7, 1, 15, 0));
        when(flightClient.listActiveRfs(eq(1L), any())).thenReturn(R.ok(List.of(rfsLeg)));

        BkgSegment padded = padService.padIfNeeded(res, List.of(prev));
        assertThat(padded).isNotNull();
        assertThat(padded.getActype()).isEqualTo("RFS");
        assertThat(padded.getStatus()).isEqualTo("SS");

        // 有特货时二程置 NN
        res.setSphcd("PER");
        BkgSegment paddedWithSph = padService.padIfNeeded(res, List.of(prev));
        assertThat(paddedWithSph.getStatus()).isEqualTo("NN");
    }

    @Test
    void fileStorageShouldBlockPathTraversalAndInvalidExtensions() {
        BookingProperties props = new BookingProperties();
        props.setAttachmentStorageDir(tempDir.toString());
        BookingFileStorageServiceImpl storage = new BookingFileStorageServiceImpl(props);

        MockMultipartFile badExt = new MockMultipartFile("file", "hack.sh", "text/plain", "echo 1".getBytes());
        assertThatThrownBy(() -> storage.store(badExt))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不支持");

        assertThatThrownBy(() -> storage.resolveSafePath("../../etc/passwd"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("非法");

        MockMultipartFile pdf = new MockMultipartFile("file", "rfs-confirm.pdf", "application/pdf", "PDF-DATA".getBytes());
        BookingFileStorageService.StoredFile saved = storage.store(pdf);
        assertThat(Files.exists(storage.resolveSafePath(saved.storagePath()))).isTrue();
    }

    @Test
    void rfsAttachmentShouldBlockMissingOrForeignBoundAndExemptUu() {
        BookingProperties props = new BookingProperties();
        props.setAttachmentStorageDir(tempDir.toString());
        RfsAttachmentServiceImpl rfsService = new RfsAttachmentServiceImpl(
                new BookingFileStorageServiceImpl(props), attachmentMapper, segmentMapper);

        BkgSegment rfsActive = new BkgSegment();
        rfsActive.setActype("RFS");
        rfsActive.setStatus("NN");

        // 缺少 RFS 附件报错
        when(attachmentMapper.selectCount(any())).thenReturn(0L);
        assertThatThrownBy(() -> rfsService.bindAndVerifyMandatoryRfsAttachments(10L, List.of(), List.of(rfsActive)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("RFS");

        // 已被他人占用的附件报错 409
        BkgAttachment other = new BkgAttachment();
        other.setUploadId("ATT-OTHER");
        other.setResId(999L);
        when(attachmentMapper.selectOne(any())).thenReturn(other);
        assertThatThrownBy(() -> rfsService.bindAndVerifyMandatoryRfsAttachments(10L, List.of("ATT-OTHER"), List.of(rfsActive)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("占用");

        // UU 状态的 RFS 航段免传附件
        rfsActive.setStatus("UU");
        assertThatCode(() -> rfsService.bindAndVerifyMandatoryRfsAttachments(10L, List.of(), List.of(rfsActive)))
                .doesNotThrowAnyException();
    }
}
