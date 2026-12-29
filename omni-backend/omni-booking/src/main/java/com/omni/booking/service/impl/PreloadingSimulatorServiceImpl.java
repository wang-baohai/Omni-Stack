package com.omni.booking.service.impl;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.service.PreloadingSimulatorService;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * 预配载仿真计算服务实现：实时对接 omni-flight 业载计算载重率、体积率、ULD 配平建议与超载预警。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PreloadingSimulatorServiceImpl implements PreloadingSimulatorService {

    private static final BigDecimal DEFAULT_MAX_WEIGHT = new BigDecimal("25000.000");
    private static final BigDecimal DEFAULT_MAX_VOLUME = new BigDecimal("150.000");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal WARN_THRESHOLD = new BigDecimal("95.00");

    private final FlightInternalClient flightInternalClient;

    /** {@inheritDoc} */
    @Override
    public BookingDownstreamDtos.PreloadingPlanStatusVO evaluate(
            Long tenantId,
            String carrierCode,
            String flightNo,
            LocalDate flightDate,
            String airportCode,
            BigDecimal plannedWeight,
            BigDecimal plannedVolume,
            int uldCount) {
        BigDecimal maxW = DEFAULT_MAX_WEIGHT;
        BigDecimal maxV = DEFAULT_MAX_VOLUME;

        try {
            R<List<InternalServiceContracts.DynamicLegDTO>> legsResp = flightInternalClient.listDynamicsByDateRange(
                    tenantId, tenantId, flightDate, flightDate, airportCode, null, true);
            if (legsResp != null && legsResp.getCode() == 200 && legsResp.getData() != null) {
                InternalServiceContracts.DynamicLegDTO matched = legsResp.getData().stream()
                        .filter(l -> carrierCode.equalsIgnoreCase(l.getCarrierCode())
                                && flightNo.equalsIgnoreCase(l.getFlightNo()))
                        .findFirst().orElse(null);
                if (matched != null && matched.getId() != null) {
                    R<InternalServiceContracts.PayloadResolveDTO> payloadResp =
                            flightInternalClient.resolvePayload(tenantId, tenantId, matched.getId());
                    if (payloadResp != null && payloadResp.getCode() == 200 && payloadResp.getData() != null) {
                        BigDecimal w = parsePositive(payloadResp.getData().getMaxWeight());
                        BigDecimal v = parsePositive(payloadResp.getData().getMaxVolume());
                        if (w != null) {
                            maxW = w;
                        }
                        if (v != null) {
                            maxV = v;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("预配载仿真获取航班业载失败，降级使用默认上限: {}{}/{} err={}",
                    carrierCode, flightNo, flightDate, ex.getMessage());
        }

        BigDecimal pw = plannedWeight != null ? plannedWeight : BigDecimal.ZERO;
        BigDecimal pv = plannedVolume != null ? plannedVolume : BigDecimal.ZERO;

        BigDecimal loadRate = pw.multiply(HUNDRED).divide(maxW, 2, RoundingMode.HALF_UP);
        BigDecimal volRate = pv.multiply(HUNDRED).divide(maxV, 2, RoundingMode.HALF_UP);
        boolean overload = loadRate.compareTo(HUNDRED) > 0 || volRate.compareTo(HUNDRED) > 0;

        String advice;
        if (overload) {
            advice = "超载预警：当前规划货量已超过业载上限，建议优先拉下低优先级散货或调整至后续航班";
        } else if (loadRate.compareTo(WARN_THRESHOLD) >= 0 || volRate.compareTo(WARN_THRESHOLD) >= 0) {
            advice = "接近满载（≥95%）：请复核前/后货舱重心配平并预留最后时刻拉货缓冲，当前 ULD 项=" + uldCount;
        } else {
            advice = "载量均衡正常：建议前舱 45% / 后舱 55% 均衡装载，当前 ULD 项=" + uldCount;
        }

        return new BookingDownstreamDtos.PreloadingPlanStatusVO(
                maxW.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                maxV.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                pw.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                pv.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                loadRate.toPlainString(),
                volRate.toPlainString(),
                overload,
                advice);
    }

    private BigDecimal parsePositive(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            BigDecimal v = new BigDecimal(raw.trim());
            return v.compareTo(BigDecimal.ZERO) > 0 ? v : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
