package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.entity.BkgFlightInitLog;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgFlightQuotaLog;
import com.omni.booking.entity.BkgFlightSpSale;
import com.omni.booking.entity.BkgPresetSpSwitchDetail;
import com.omni.booking.mapper.BkgFlightInitLogMapper;
import com.omni.booking.mapper.BkgFlightQuotaLogMapper;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.service.FlightQuotaInitService;
import com.omni.booking.service.PresetSpSwitchService;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 航班舱位与销售开关初始化引擎实现（自动日批 + 整航班/指定航站人工重建 + 实时动态事件同步 + 航段明细日志）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightQuotaInitServiceImpl implements FlightQuotaInitService {

    private static final Set<String> NORMAL_CARRIERS = Set.of("MU", "CK", "FM", "KN");
    private static final Set<String> SPA_ONLY_CARRIERS = Set.of("JL", "AF", "DL", "KL");
    private static final int DOMESTIC_SALE_WINDOW_HOURS = 168;
    private static final int INTER_SALE_WINDOW_HOURS = 336;
    private static final int DEFAULT_ORIGIN_SALE_HOURS = 120;
    private static final int DEFAULT_TRANSFER_SALE_HOURS = 168;
    private static final int DEFAULT_BOOKING_BEGIN_DAYS = 7;
    private static final int MAX_REMARK_LEN = 4000;

    private final FlightInternalClient flightInternalClient;
    private final PricingInternalClient pricingInternalClient;
    private final PresetSpSwitchService presetSpSwitchService;
    private final BkgFlightQuotaMapper quotaMapper;
    private final BkgFlightSpSaleMapper spSaleMapper;
    private final BkgFlightInitLogMapper initLogMapper;
    private final BkgFlightQuotaLogMapper quotaLogMapper;

    /** {@inheritDoc} */
    @Override
    public BookingSpaceDtos.FlightInitResult runAutoInit(LocalDate startDate, int days) {
        LocalDate start = startDate != null ? startDate : LocalDate.now();
        int safeDays = Math.max(1, Math.min(days > 0 ? days : 14, 30));
        LocalDate end = start.plusDays(safeDays - 1L);
        Long tenantId = ServiceIdentityContext.requireTenantId();

        R<List<InternalServiceContracts.DynamicLegDTO>> legsResp =
                flightInternalClient.listDynamicsByDateRange(tenantId, tenantId, start, end, null, null, true);
        List<InternalServiceContracts.DynamicLegDTO> legs =
                (legsResp != null && legsResp.getCode() == 200 && legsResp.getData() != null) ? legsResp.getData() : List.of();
        return executeBatch(tenantId, "AUTO", start, end, legs, false, null);
    }

    /** {@inheritDoc} */
    @Override
    public BookingSpaceDtos.FlightInitResult rebuildFlight(BookingSpaceDtos.ManualRebuildFlightRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String carrier = req.getCarrierCode().trim().toUpperCase(Locale.ROOT);
        String flightNo = req.getFlightNo().trim();
        String targetDep = StringUtils.hasText(req.getDepAirportCode())
                ? req.getDepAirportCode().trim().toUpperCase(Locale.ROOT) : null;

        R<List<InternalServiceContracts.DynamicLegDTO>> legsResp = flightInternalClient.listDynamicsByDateRange(
                tenantId, tenantId, req.getFlightDate(), req.getFlightDate(), null, null, true);
        List<InternalServiceContracts.DynamicLegDTO> legs =
                (legsResp != null && legsResp.getCode() == 200 && legsResp.getData() != null) ? legsResp.getData() : List.of();
        List<InternalServiceContracts.DynamicLegDTO> filtered = legs.stream()
                .filter(l -> carrier.equalsIgnoreCase(l.getCarrierCode()) && flightNo.equalsIgnoreCase(l.getFlightNo()))
                .filter(l -> targetDep == null || targetDep.equalsIgnoreCase(l.getDepAirportCode()))
                .toList();

        return executeBatch(tenantId, "MANUAL_FLIGHT", req.getFlightDate(), req.getFlightDate(),
                filtered, true, targetDep);
    }

    /** {@inheritDoc} */
    @Override
    public BookingSpaceDtos.FlightInitResult rebuildAirport(BookingSpaceDtos.ManualRebuildAirportRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String dep = req.getDepAirportCode().trim().toUpperCase(Locale.ROOT);
        R<List<InternalServiceContracts.DynamicLegDTO>> legsResp = flightInternalClient.listDynamicsByDateRange(
                tenantId, tenantId, req.getStartDate(), req.getEndDate(), dep, null, true);
        List<InternalServiceContracts.DynamicLegDTO> legs =
                (legsResp != null && legsResp.getCode() == 200 && legsResp.getData() != null) ? legsResp.getData() : List.of();
        return executeBatch(tenantId, "MANUAL_AIRPORT", req.getStartDate(), req.getEndDate(),
                legs, true, dep);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleDynamicChangedEvent(BookingSpaceEnhanceDtos.FlightDynamicChangedEvent event) {
        if (event == null || !StringUtils.hasText(event.getCarrierCode()) || !StringUtils.hasText(event.getFlightNo())
                || event.getFlightDate() == null || !StringUtils.hasText(event.getDepAirportCode())
                || !StringUtils.hasText(event.getArrAirportCode())) {
            return;
        }
        Long tenantId = event.getTenantId();
        String batchNo = "EVT-" + (event.getEventId() != null
                ? event.getEventId().substring(0, Math.min(24, event.getEventId().length())) : "SYNC");

        InternalServiceContracts.DynamicLegDTO leg = toDynamicLeg(event);
        BkgFlightQuota existing = findQuota(leg);
        boolean isCancel = "CANCEL".equalsIgnoreCase(event.getFlightStatus())
                || "CANCEL".equalsIgnoreCase(event.getChangeAction())
                || (event.getChangeCodes() != null && event.getChangeCodes().contains("CANCEL"));

        if (isCancel) {
            if (existing != null) {
                existing.setStatus("CANCEL");
                quotaMapper.updateById(existing);
                recordLegLog(tenantId, batchNo, leg, "DELETE", "航班动态取消，已标记舱位为 CANCEL");
            } else {
                recordLegLog(tenantId, batchNo, leg, "IGNORE", "收到未初始化航班取消事件，忽略");
            }
            return;
        }

        CarrierMode mode = resolveCarrierMode(leg);
        if (mode == CarrierMode.IGNORE) {
            recordLegLog(tenantId, batchNo, leg, "IGNORE", "承运人不在可售配置范围内");
            return;
        }

        boolean isActypeChange = event.getChangeCodes() != null && event.getChangeCodes().contains("ACTYPE_CHANGE");
        if (existing != null && Integer.valueOf(1).equals(existing.getIsManualLock()) && isActypeChange) {
            log.info("航班舱位已人工锁定业载，仅刷新机型与时刻: legId={}", event.getLegId());
            existing.setActype(leg.getActype());
            existing.setAircraftNo(leg.getAircraftNo());
            if (leg.getPlanDepTimeLc() != null) {
                existing.setPlanDepTimeLc(leg.getPlanDepTimeLc());
            }
            if (leg.getPlanArrTimeLc() != null) {
                existing.setPlanArrTimeLc(leg.getPlanArrTimeLc());
            }
            existing.setStatus("NORMAL");
            quotaMapper.updateById(existing);
            recordLegLog(tenantId, batchNo, leg, "SUCCESS", "人工锁定业载：已同步机型与时刻变更");
            return;
        }

        upsertFlightQuota(tenantId, leg);
        BkgFlightQuota quota = findQuota(leg);
        if (quota != null && !"RFS".equalsIgnoreCase(leg.getActype())) {
            Map<String, List<InternalServiceContracts.SalesPolicyDTO>> basePolicies = loadBasePolicies(tenantId);
            syncSpSalesForLeg(tenantId, quota, leg, mode, basePolicies, false, LocalDateTime.now());
        }
        recordLegLog(tenantId, batchNo, leg, "SUCCESS",
                "动态事件实时同步成功: codes=" + (event.getChangeCodes() != null ? event.getChangeCodes() : List.of()));
    }

    /** {@inheritDoc} */
    @Override
    public List<BkgFlightInitLog> listInitLogs(int limit) {
        int safeLimit = Math.max(1, Math.min(limit > 0 ? limit : 30, 200));
        return initLogMapper.selectList(new LambdaQueryWrapper<BkgFlightInitLog>()
                .orderByDesc(BkgFlightInitLog::getCreateTime)
                .last("LIMIT " + safeLimit));
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BkgFlightQuotaLog> pageQuotaLogs(int pageNum, int pageSize, String batchNo,
                                                       String status, LocalDate flightDate) {
        LambdaQueryWrapper<BkgFlightQuotaLog> w = new LambdaQueryWrapper<BkgFlightQuotaLog>()
                .orderByDesc(BkgFlightQuotaLog::getId);
        if (StringUtils.hasText(batchNo)) {
            w.eq(BkgFlightQuotaLog::getBatchNo, batchNo.trim());
        }
        if (StringUtils.hasText(status)) {
            w.eq(BkgFlightQuotaLog::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        if (flightDate != null) {
            w.eq(BkgFlightQuotaLog::getFlightDate, flightDate);
        }
        Page<BkgFlightQuotaLog> page = quotaLogMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    private BookingSpaceDtos.FlightInitResult executeBatch(Long tenantId,
                                                           String triggerMode,
                                                           LocalDate startDate,
                                                           LocalDate endDate,
                                                           List<InternalServiceContracts.DynamicLegDTO> legs,
                                                           boolean refreshData,
                                                           String rebuildAirportCode) {
        String batchNo = "INIT-" + triggerMode + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        BkgFlightInitLog logRow = new BkgFlightInitLog();
        logRow.setTenantId(tenantId);
        logRow.setBatchNo(batchNo);
        logRow.setTriggerMode(triggerMode);
        logRow.setStartDate(startDate);
        logRow.setEndDate(endDate);
        logRow.setTotalCount(legs.size());
        logRow.setHandledCount(0);
        logRow.setCreatedCount(0);
        logRow.setUpdatedCount(0);
        logRow.setIgnoredCount(0);
        logRow.setFailedCount(0);
        logRow.setStatus("PROCESS");
        initLogMapper.insert(logRow);

        Map<String, List<InternalServiceContracts.SalesPolicyDTO>> basePolicies = loadBasePolicies(tenantId);
        int handled = 0;
        int created = 0;
        int updated = 0;
        int ignored = 0;
        int failed = 0;
        StringBuilder errorBuf = new StringBuilder();
        LocalDateTime now = LocalDateTime.now();

        for (InternalServiceContracts.DynamicLegDTO leg : legs) {
            try {
                // 人工指定航站重建：跳过目的站等于指定航站的回程段
                if (refreshData && StringUtils.hasText(rebuildAirportCode)
                        && rebuildAirportCode.equalsIgnoreCase(leg.getArrAirportCode())) {
                    ignored++;
                    recordLegLog(tenantId, batchNo, leg, "IGNORE", "人工航站重建跳过回程到达段");
                    continue;
                }

                // 自动模式三重过滤 - 第 1 层：可售时间窗口（国内 168h / 国际 336h）
                if (!refreshData && !isWithinSaleWindow(leg, now)) {
                    ignored++;
                    recordLegLog(tenantId, batchNo, leg, "IGNORE", "超出可售时间窗口");
                    continue;
                }

                // 自动模式三重过滤 - 第 2 层：承运人分类
                CarrierMode carrierMode = resolveCarrierMode(leg);
                if (carrierMode == CarrierMode.IGNORE) {
                    ignored++;
                    recordLegLog(tenantId, batchNo, leg, "IGNORE", "非自营且无预设开关的外航");
                    continue;
                }

                boolean isNewQuota = upsertFlightQuota(tenantId, leg);
                BkgFlightQuota quota = findQuota(leg);
                if (isNewQuota) {
                    created++;
                } else {
                    updated++;
                }

                // RFS 卡班航段幂等建舱位配额，不建销售开关
                if (!"RFS".equalsIgnoreCase(leg.getActype())) {
                    syncSpSalesForLeg(tenantId, quota, leg, carrierMode, basePolicies, refreshData, now);
                }
                handled++;
                String legStatus = Integer.valueOf(1).equals(leg.getIsSharedLeg()) ? "SHARE" : "SUCCESS";
                recordLegLog(tenantId, batchNo, leg, legStatus,
                        isNewQuota ? "新建舱位配额并完成销售开关同步" : "更新舱位配额并完成销售开关同步");
            } catch (Exception ex) {
                failed++;
                log.warn("单航段舱位初始化失败（隔离跳过）: legId={}, flight={}{}, err={}",
                        leg.getId(), leg.getCarrierCode(), leg.getFlightNo(), ex.getMessage());
                recordLegLog(tenantId, batchNo, leg, "FAIL", ex.getMessage());
                if (errorBuf.length() < MAX_REMARK_LEN) {
                    errorBuf.append(String.format("[%s%s %s %s-%s: %s]; ",
                            leg.getCarrierCode(), leg.getFlightNo(), leg.getFlightDate(),
                            leg.getDepAirportCode(), leg.getArrAirportCode(), ex.getMessage()));
                }
            }
        }

        String finalStatus = failed == 0 ? "SUCCESS" : (handled > 0 ? "PARTIAL" : "FAILED");
        String remark = errorBuf.length() > MAX_REMARK_LEN
                ? errorBuf.substring(0, MAX_REMARK_LEN)
                : (errorBuf.isEmpty() ? "全部航段初始化完成" : errorBuf.toString());

        logRow.setHandledCount(handled);
        logRow.setCreatedCount(created);
        logRow.setUpdatedCount(updated);
        logRow.setIgnoredCount(ignored);
        logRow.setFailedCount(failed);
        logRow.setStatus(finalStatus);
        logRow.setRemark(remark);
        initLogMapper.updateById(logRow);

        return new BookingSpaceDtos.FlightInitResult(
                batchNo, triggerMode, legs.size(), handled, created, updated, ignored, failed, finalStatus, remark);
    }

    private void recordLegLog(Long tenantId, String batchNo, InternalServiceContracts.DynamicLegDTO leg,
                              String status, String remark) {
        if (quotaLogMapper == null || leg == null) {
            return;
        }
        BkgFlightQuotaLog row = new BkgFlightQuotaLog();
        row.setTenantId(tenantId);
        row.setBatchNo(batchNo);
        row.setCarrierCode(leg.getCarrierCode() != null ? leg.getCarrierCode().toUpperCase(Locale.ROOT) : "");
        row.setFlightNo(leg.getFlightNo() != null ? leg.getFlightNo().trim() : "");
        row.setFlightDate(leg.getFlightDate() != null ? leg.getFlightDate() : LocalDate.now());
        row.setDepAirportCode(leg.getDepAirportCode() != null ? leg.getDepAirportCode().toUpperCase(Locale.ROOT) : "");
        row.setArrAirportCode(leg.getArrAirportCode() != null ? leg.getArrAirportCode().toUpperCase(Locale.ROOT) : "");
        row.setLogType("LEG");
        row.setStatus(status);
        row.setRemark(remark != null && remark.length() > 1000 ? remark.substring(0, 1000) : remark);
        quotaLogMapper.insert(row);
    }

    private InternalServiceContracts.DynamicLegDTO toDynamicLeg(BookingSpaceEnhanceDtos.FlightDynamicChangedEvent e) {
        InternalServiceContracts.DynamicLegDTO leg = new InternalServiceContracts.DynamicLegDTO();
        leg.setId(e.getLegId() != null ? e.getLegId() : 0L);
        leg.setCarrierCode(e.getCarrierCode());
        leg.setFlightNo(e.getFlightNo());
        leg.setFlightDate(e.getFlightDate());
        leg.setDepAirportCode(e.getDepAirportCode());
        leg.setArrAirportCode(e.getArrAirportCode());
        leg.setActype(StringUtils.hasText(e.getActype()) ? e.getActype() : "77F");
        leg.setAircraftNo(e.getAircraftNo());
        leg.setFlightCategory(StringUtils.hasText(e.getFlightCategory()) ? e.getFlightCategory() : "P");
        leg.setDi(StringUtils.hasText(e.getDi()) ? e.getDi() : "D");
        leg.setPlanDepTimeLc(e.getPlanDepTimeLc() != null ? e.getPlanDepTimeLc() : e.getFlightDate().atTime(10, 0));
        leg.setPlanArrTimeLc(e.getPlanArrTimeLc() != null ? e.getPlanArrTimeLc() : leg.getPlanDepTimeLc().plusHours(2));
        leg.setSerialNo(1);
        return leg;
    }

    private boolean isWithinSaleWindow(InternalServiceContracts.DynamicLegDTO leg, LocalDateTime now) {
        if (leg.getPlanDepTimeLc() == null) {
            return false;
        }
        long hoursUntilDep = Duration.between(now, leg.getPlanDepTimeLc()).toHours();
        int maxWindow = "I".equalsIgnoreCase(leg.getDi()) ? INTER_SALE_WINDOW_HOURS : DOMESTIC_SALE_WINDOW_HOURS;
        return hoursUntilDep >= -24 && hoursUntilDep <= maxWindow;
    }

    private CarrierMode resolveCarrierMode(InternalServiceContracts.DynamicLegDTO leg) {
        String carrier = leg.getCarrierCode() != null ? leg.getCarrierCode().trim().toUpperCase(Locale.ROOT) : "";
        if (NORMAL_CARRIERS.contains(carrier)) {
            return CarrierMode.NORMAL;
        }
        if (SPA_ONLY_CARRIERS.contains(carrier)) {
            return CarrierMode.SPA_ONLY;
        }
        List<BkgPresetSpSwitchDetail> preset112 = presetSpSwitchService.findLatestApprovedDetails(
                carrier, leg.getFlightNo(), leg.getFlightDate(), leg.getDepAirportCode(), leg.getArrAirportCode(), "112");
        List<BkgPresetSpSwitchDetail> presetSpa = presetSpSwitchService.findLatestApprovedDetails(
                carrier, leg.getFlightNo(), leg.getFlightDate(), leg.getDepAirportCode(), leg.getArrAirportCode(), "SPA");
        if (!preset112.isEmpty() || !presetSpa.isEmpty()) {
            return CarrierMode.PRESET_ONLY;
        }
        return CarrierMode.IGNORE;
    }

    private boolean upsertFlightQuota(Long tenantId, InternalServiceContracts.DynamicLegDTO leg) {
        BkgFlightQuota existing = findQuota(leg);
        InternalServiceContracts.PayloadResolveDTO payload = resolvePayloadSafely(tenantId, leg.getId());

        BkgFlightQuota entity = existing != null ? existing : new BkgFlightQuota();
        if (existing == null) {
            entity.setTenantId(tenantId);
            entity.setIsInit(0);
            entity.setIsUsedSp(0);
            entity.setCbaSent(0);
            entity.setIsManualLock(0);
        }
        entity.setDynamicLegId(leg.getId());
        entity.setCarrierCode(leg.getCarrierCode().toUpperCase(Locale.ROOT));
        entity.setFlightNo(leg.getFlightNo().trim());
        entity.setFlightDate(leg.getFlightDate());
        entity.setDepAirportCode(leg.getDepAirportCode().toUpperCase(Locale.ROOT));
        entity.setArrAirportCode(leg.getArrAirportCode().toUpperCase(Locale.ROOT));
        if (!StringUtils.hasText(entity.getVoyage())) {
            entity.setVoyage(entity.getDepAirportCode() + "-" + entity.getArrAirportCode());
        }
        entity.setSerialNo(leg.getSerialNo() != null ? leg.getSerialNo() : 1);
        entity.setIsTransfer(entity.getSerialNo() > 1 ? 1 : 0);
        entity.setActype(leg.getActype().toUpperCase(Locale.ROOT));
        entity.setAircraftNo(leg.getAircraftNo());
        entity.setFlightCategory(StringUtils.hasText(leg.getFlightCategory()) ? leg.getFlightCategory() : "P");
        entity.setDi(StringUtils.hasText(leg.getDi()) ? leg.getDi() : "D");
        entity.setPlanDepTimeLc(leg.getPlanDepTimeLc());
        entity.setPlanArrTimeLc(leg.getPlanArrTimeLc());
        if (payload != null && !Integer.valueOf(1).equals(entity.getIsManualLock())) {
            if (StringUtils.hasText(payload.getMaxWeight())) {
                entity.setMaxWeight(new BigDecimal(payload.getMaxWeight()).setScale(3, RoundingMode.HALF_UP));
            }
            if (StringUtils.hasText(payload.getMaxVolume())) {
                entity.setMaxVolume(new BigDecimal(payload.getMaxVolume()).setScale(3, RoundingMode.HALF_UP));
            }
            entity.setMaxSource(payload.getSourceType());
            if (payload.getPassengerNum() != null) {
                entity.setPassengerNum(payload.getPassengerNum());
            }
            if (StringUtils.hasText(payload.getBaggageWeight())) {
                entity.setBaggageWeight(new BigDecimal(payload.getBaggageWeight()).setScale(3, RoundingMode.HALF_UP));
            }
            if (StringUtils.hasText(payload.getBaggageVolume())) {
                entity.setBaggageVolume(new BigDecimal(payload.getBaggageVolume()).setScale(3, RoundingMode.HALF_UP));
            }
        }
        entity.setStatus("NORMAL");

        if (existing == null) {
            quotaMapper.insert(entity);
            return true;
        }
        quotaMapper.updateById(entity);
        return false;
    }

    private void syncSpSalesForLeg(Long tenantId,
                                   BkgFlightQuota quota,
                                   InternalServiceContracts.DynamicLegDTO leg,
                                   CarrierMode mode,
                                   Map<String, List<InternalServiceContracts.SalesPolicyDTO>> basePolicies,
                                   boolean refreshData,
                                   LocalDateTime now) {
        if (refreshData) {
            spSaleMapper.delete(new LambdaQueryWrapper<BkgFlightSpSale>()
                    .eq(BkgFlightSpSale::getFlightQuotaId, quota.getId()));
        }

        boolean supplementalOnly = !refreshData
                && Integer.valueOf(1).equals(quota.getIsInit())
                && leg.getPlanDepTimeLc() != null
                && Duration.between(now, leg.getPlanDepTimeLc()).toHours() <= 24;

        List<String> applyTypes = switch (mode) {
            case NORMAL -> List.of("112", "SPA");
            case SPA_ONLY -> List.of("SPA");
            case PRESET_ONLY -> List.of("112", "SPA");
            case IGNORE -> List.of();
        };

        for (String applyType : applyTypes) {
            List<BkgFlightSpSale> existingList = spSaleMapper.selectList(new LambdaQueryWrapper<BkgFlightSpSale>()
                    .eq(BkgFlightSpSale::getFlightQuotaId, quota.getId())
                    .eq(BkgFlightSpSale::getApplyType, applyType));
            Map<String, BkgFlightSpSale> mapA = new LinkedHashMap<>();
            for (BkgFlightSpSale s : existingList) {
                mapA.put(s.getSalesPolicyCode().toUpperCase(Locale.ROOT), s);
            }

            List<BkgPresetSpSwitchDetail> presetDetails = presetSpSwitchService.findLatestApprovedDetails(
                    leg.getCarrierCode(), leg.getFlightNo(), leg.getFlightDate(),
                    leg.getDepAirportCode(), leg.getArrAirportCode(), applyType);
            Map<String, BkgPresetSpSwitchDetail> mapB = new LinkedHashMap<>();
            for (BkgPresetSpSwitchDetail d : presetDetails) {
                mapB.put(d.getSalesPolicyCode().toUpperCase(Locale.ROOT), d);
            }

            Set<String> setC = new LinkedHashSet<>();
            if (mode != CarrierMode.PRESET_ONLY) {
                List<InternalServiceContracts.SalesPolicyDTO> baseList = basePolicies.getOrDefault(applyType, List.of());
                for (InternalServiceContracts.SalesPolicyDTO p : baseList) {
                    setC.add(p.getSalesPolicyCode().toUpperCase(Locale.ROOT));
                }
            }

            // 1. 删除 (A \ B) \ C
            if (!supplementalOnly) {
                for (Map.Entry<String, BkgFlightSpSale> entry : mapA.entrySet()) {
                    String code = entry.getKey();
                    if (!mapB.containsKey(code) && !setC.contains(code)) {
                        spSaleMapper.deleteById(entry.getValue().getId());
                    }
                }
            }

            // 2. 更新 A ∩ B
            for (Map.Entry<String, BkgPresetSpSwitchDetail> entry : mapB.entrySet()) {
                String code = entry.getKey();
                if (mapA.containsKey(code)) {
                    BkgFlightSpSale current = mapA.get(code);
                    applyTimesAndStatus(current, quota, entry.getValue());
                    spSaleMapper.updateById(current);
                }
            }

            // 3. 新增 (B ∪ C) \ A
            Set<String> unionBC = new LinkedHashSet<>(mapB.keySet());
            unionBC.addAll(setC);
            for (String code : unionBC) {
                if (!mapA.containsKey(code)) {
                    BkgFlightSpSale inserted = new BkgFlightSpSale();
                    inserted.setTenantId(tenantId);
                    inserted.setFlightQuotaId(quota.getId());
                    inserted.setApplyType(applyType);
                    inserted.setSalesPolicyCode(code);
                    applyTimesAndStatus(inserted, quota, mapB.get(code));
                    spSaleMapper.insert(inserted);
                }
            }
        }

        quota.setIsInit(1);
        quota.setIsUsedSp(1);
        quotaMapper.updateById(quota);
    }

    private void applyTimesAndStatus(BkgFlightSpSale spSale, BkgFlightQuota quota, BkgPresetSpSwitchDetail preset) {
        boolean isOrigin = !Integer.valueOf(1).equals(quota.getIsTransfer());
        int saleHours = (preset != null && preset.getSaleStartHours() != null)
                ? preset.getSaleStartHours()
                : (isOrigin ? DEFAULT_ORIGIN_SALE_HOURS : DEFAULT_TRANSFER_SALE_HOURS);
        int beginDays = (preset != null && preset.getBookingBeginDays() != null)
                ? preset.getBookingBeginDays()
                : DEFAULT_BOOKING_BEGIN_DAYS;

        LocalDateTime dep = quota.getPlanDepTimeLc();
        spSale.setPresetDetailId(preset != null ? preset.getId() : null);
        spSale.setIsOriginStation(isOrigin ? 1 : 0);
        spSale.setSaleStartTime(dep.minusHours(saleHours));
        spSale.setBookingEffective(dep.minusDays(beginDays));
        spSale.setBookingDeadline(dep);
        spSale.setStatus(preset != null && StringUtils.hasText(preset.getSaleStatus()) ? preset.getSaleStatus() : "OPEN");
    }

    private BkgFlightQuota findQuota(InternalServiceContracts.DynamicLegDTO leg) {
        return quotaMapper.selectOne(new LambdaQueryWrapper<BkgFlightQuota>()
                .eq(BkgFlightQuota::getCarrierCode, leg.getCarrierCode().toUpperCase(Locale.ROOT))
                .eq(BkgFlightQuota::getFlightNo, leg.getFlightNo().trim())
                .eq(BkgFlightQuota::getFlightDate, leg.getFlightDate())
                .eq(BkgFlightQuota::getDepAirportCode, leg.getDepAirportCode().toUpperCase(Locale.ROOT))
                .eq(BkgFlightQuota::getArrAirportCode, leg.getArrAirportCode().toUpperCase(Locale.ROOT))
                .last("LIMIT 1"));
    }

    private InternalServiceContracts.PayloadResolveDTO resolvePayloadSafely(Long tenantId, Long legId) {
        if (legId == null || legId <= 0) {
            return null;
        }
        try {
            R<InternalServiceContracts.PayloadResolveDTO> resp =
                    flightInternalClient.resolvePayload(tenantId, tenantId, legId);
            return (resp != null && resp.getCode() == 200) ? resp.getData() : null;
        } catch (Exception ex) {
            log.warn("解析航班业载回退为空: legId={}, err={}", legId, ex.getMessage());
            return null;
        }
    }

    private Map<String, List<InternalServiceContracts.SalesPolicyDTO>> loadBasePolicies(Long tenantId) {
        R<Map<String, List<InternalServiceContracts.SalesPolicyDTO>>> resp =
                pricingInternalClient.listBasePolicies(tenantId, tenantId);
        return (resp != null && resp.getCode() == 200 && resp.getData() != null) ? resp.getData() : Map.of();
    }

    private enum CarrierMode {
        NORMAL, SPA_ONLY, PRESET_ONLY, IGNORE
    }
}
