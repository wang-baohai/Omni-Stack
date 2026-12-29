package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltAircraftMaintenance;
import com.omni.flight.entity.FltAirportWorkConfig;
import com.omni.flight.entity.FltCapacityAircraft;
import com.omni.flight.entity.FltCapacityIncomeVersion;
import com.omni.flight.entity.FltCapacityPlan;
import com.omni.flight.entity.FltCapacityPlanFlight;
import com.omni.flight.entity.FltCapacityPlanMaintenance;
import com.omni.flight.entity.FltCapacityPublishFlight;
import com.omni.flight.entity.FltCapacityPublishFlightId;
import com.omni.flight.entity.FltSeasonPool;
import com.omni.flight.mapper.FltAircraftMaintenanceMapper;
import com.omni.flight.mapper.FltAirportWorkConfigMapper;
import com.omni.flight.mapper.FltCapacityAircraftMapper;
import com.omni.flight.mapper.FltCapacityIncomeVersionMapper;
import com.omni.flight.mapper.FltCapacityPlanFlightMapper;
import com.omni.flight.mapper.FltCapacityPlanMaintenanceMapper;
import com.omni.flight.mapper.FltCapacityPlanMapper;
import com.omni.flight.mapper.FltCapacityPublishFlightIdMapper;
import com.omni.flight.mapper.FltCapacityPublishFlightMapper;
import com.omni.flight.mapper.FltSeasonPoolMapper;
import com.omni.flight.planning.AircraftSlotConstraintChecker;
import com.omni.flight.planning.CapacityPlanningEngine;
import com.omni.flight.service.FlightCapacityPlanService;
import com.omni.flight.service.FlightIngestService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 机队、维修、5 模式周/月网络运力编排计划保存、发布与排班包导出服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightCapacityPlanServiceImpl implements FlightCapacityPlanService {

    /** 运力发布 Outbox 事件类型 */
    public static final String EVENT_CAPACITY_PUBLISHED = "flight.capacity.published.v1";

    private static final DateTimeFormatter MMDD = DateTimeFormatter.ofPattern("MMdd");

    private final FltCapacityAircraftMapper aircraftMapper;
    private final FltAircraftMaintenanceMapper maintenanceMapper;
    private final FltAirportWorkConfigMapper workConfigMapper;
    private final FltCapacityIncomeVersionMapper incomeVersionMapper;
    private final FltSeasonPoolMapper poolMapper;
    private final FltCapacityPlanMapper planMapper;
    private final FltCapacityPlanFlightMapper planFlightMapper;
    private final FltCapacityPlanMaintenanceMapper planMaintMapper;
    private final FltCapacityPublishFlightMapper publishFlightMapper;
    private final FltCapacityPublishFlightIdMapper publishFlightIdMapper;
    private final CapacityPlanningEngine planningEngine;
    private final AircraftSlotConstraintChecker constraintChecker;
    private final FlightIngestService flightIngestService;
    private final ReliableMessageRelay reliableMessageRelay;

    /** {@inheritDoc} */
    @Override
    public List<FltCapacityAircraft> listAircrafts() {
        return aircraftMapper.selectList(new LambdaQueryWrapper<FltCapacityAircraft>()
                .orderByAsc(FltCapacityAircraft::getPlanPriority, FltCapacityAircraft::getAcNo));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltCapacityAircraft saveAircraft(Long id, FlightPlanningDtos.CapacityAircraftSaveRequest request) {
        String acNo = upper(request.getAcNo());
        Long dup = aircraftMapper.selectCount(new LambdaQueryWrapper<FltCapacityAircraft>()
                .eq(FltCapacityAircraft::getAcNo, acNo)
                .ne(id != null, FltCapacityAircraft::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "飞机注册号已存在: " + acNo);
        }
        FltCapacityAircraft entity;
        if (id != null) {
            entity = aircraftMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "飞机记录不存在");
            }
        } else {
            entity = new FltCapacityAircraft();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAcNo(acNo);
        entity.setAcType(upper(request.getAcType()));
        entity.setPlanPriority(request.getPlanPriority() != null ? request.getPlanPriority() : 1);
        entity.setIsValid(request.getIsValid() != null ? request.getIsValid() : 1);
        entity.setMaxDayHours(request.getMaxDayHours() != null ? request.getMaxDayHours() : 18);
        entity.setDefaultAirport(upper(request.getDefaultAirport()));
        entity.setRemarks(request.getRemarks());
        if (id != null) {
            aircraftMapper.updateById(entity);
        } else {
            aircraftMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAircraft(Long id) {
        if (aircraftMapper.selectById(id) == null) {
            throw new BusinessException(404, "飞机记录不存在");
        }
        aircraftMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<FltAircraftMaintenance> listMaintenances(String acNo) {
        LambdaQueryWrapper<FltAircraftMaintenance> w = new LambdaQueryWrapper<FltAircraftMaintenance>()
                .orderByAsc(FltAircraftMaintenance::getStartTime);
        if (StringUtils.hasText(acNo)) {
            w.eq(FltAircraftMaintenance::getAcNo, upper(acNo));
        }
        return maintenanceMapper.selectList(w);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltAircraftMaintenance saveMaintenance(Long id, FlightPlanningDtos.AircraftMaintenanceSaveRequest request) {
        if (!request.getEndTime().isAfter(request.getStartTime())) {
            throw new BusinessException(400, "维修结束时间必须晚于开始时间");
        }
        FltAircraftMaintenance entity;
        if (id != null) {
            entity = maintenanceMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "维修计划不存在");
            }
        } else {
            entity = new FltAircraftMaintenance();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAcNo(upper(request.getAcNo()));
        entity.setMaintenanceType(upper(request.getMaintenanceType()));
        entity.setStartTime(request.getStartTime());
        entity.setEndTime(request.getEndTime());
        entity.setDataSource(StringUtils.hasText(request.getDataSource()) ? upper(request.getDataSource()) : "MANUAL");
        entity.setDNo(request.getDNo());
        entity.setOpeTime(LocalDateTime.now());
        entity.setRemarks(request.getRemarks());
        if (id != null) {
            maintenanceMapper.updateById(entity);
        } else {
            maintenanceMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMaintenance(Long id) {
        if (maintenanceMapper.selectById(id) == null) {
            throw new BusinessException(404, "维修计划不存在");
        }
        maintenanceMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<FltCapacityIncomeVersion> listIncomeVersions(Integer planYear) {
        LambdaQueryWrapper<FltCapacityIncomeVersion> w = new LambdaQueryWrapper<FltCapacityIncomeVersion>()
                .orderByDesc(FltCapacityIncomeVersion::getPublishTime);
        if (planYear != null) {
            w.eq(FltCapacityIncomeVersion::getPlanYear, planYear);
        }
        return incomeVersionMapper.selectList(w);
    }

    /** {@inheritDoc} */
    @Override
    public FlightPlanningDtos.CapacityScheduleResultVO runAutoSchedule(FlightPlanningDtos.CapacityScheduleRequest request) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessException(400, "编排结束日期不能早于开始日期");
        }
        List<FltCapacityAircraft> fleet = listAircrafts();
        List<FltSeasonPool> pools = poolMapper.selectList(new LambdaQueryWrapper<FltSeasonPool>()
                .eq(FltSeasonPool::getFlightSession, upper(request.getFlightSession()))
                .ge(FltSeasonPool::getFlightDate, request.getStartDate())
                .le(FltSeasonPool::getFlightDate, request.getEndDate())
                .orderByAsc(FltSeasonPool::getDepTimeBj, FltSeasonPool::getSerialNo));
        List<FltAircraftMaintenance> maintenances = maintenanceMapper.selectList(
                new LambdaQueryWrapper<FltAircraftMaintenance>()
                        .le(FltAircraftMaintenance::getStartTime, request.getEndDate().plusDays(1).atTime(23, 59))
                        .ge(FltAircraftMaintenance::getEndTime, request.getStartDate().minusDays(1).atStartOfDay()));
        List<FltAirportWorkConfig> curfews = workConfigMapper.selectList(
                new LambdaQueryWrapper<FltAirportWorkConfig>().eq(FltAirportWorkConfig::getValid, 1));
        FltCapacityIncomeVersion incomeVer = incomeVersionMapper.selectOne(
                new LambdaQueryWrapper<FltCapacityIncomeVersion>()
                        .eq(FltCapacityIncomeVersion::getPlanYear, request.getStartDate().getYear())
                        .orderByDesc(FltCapacityIncomeVersion::getPublishTime)
                        .last("LIMIT 1"));

        return planningEngine.schedule(request, fleet, pools, maintenances, curfews, incomeVer);
    }

    /** {@inheritDoc} */
    @Override
    public FlightPlanningDtos.DragValidateResultVO validateDrag(FlightPlanningDtos.DragValidateRequest request) {
        String targetAcNo = upper(request.getTargetAcNo());
        boolean isVirtual = targetAcNo.startsWith("虚拟飞机");
        FltCapacityAircraft ac = isVirtual ? null : aircraftMapper.selectOne(
                new LambdaQueryWrapper<FltCapacityAircraft>().eq(FltCapacityAircraft::getAcNo, targetAcNo).last("LIMIT 1"));
        if (!isVirtual && ac == null) {
            return new FlightPlanningDtos.DragValidateResultVO(false, "目标飞机不存在: " + targetAcNo);
        }
        List<FltAircraftMaintenance> maint = isVirtual ? List.of() : listMaintenances(targetAcNo);
        List<FltAirportWorkConfig> curfews = workConfigMapper.selectList(
                new LambdaQueryWrapper<FltAirportWorkConfig>().eq(FltAirportWorkConfig::getValid, 1));
        AircraftSlotConstraintChecker.CheckResult check = constraintChecker.checkGroupPlacement(
                ac, isVirtual, request.getGroupLegs(), request.getExistingAircraftFlights(), maint, curfews);
        return new FlightPlanningDtos.DragValidateResultVO(check.valid(), check.reason());
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<FltCapacityPlan> pagePlans(int pageNum, int pageSize, String planSeason, String planType) {
        LambdaQueryWrapper<FltCapacityPlan> w = new LambdaQueryWrapper<FltCapacityPlan>()
                .orderByDesc(FltCapacityPlan::getId);
        if (StringUtils.hasText(planSeason)) {
            w.eq(FltCapacityPlan::getPlanSeason, upper(planSeason));
        }
        if (StringUtils.hasText(planType)) {
            w.eq(FltCapacityPlan::getPlanType, upper(planType));
        }
        Page<FltCapacityPlan> page = planMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<FltCapacityPlanFlight> listPlanFlights(Long planId) {
        return planFlightMapper.selectList(new LambdaQueryWrapper<FltCapacityPlanFlight>()
                .eq(FltCapacityPlanFlight::getPlanId, planId)
                .orderByAsc(FltCapacityPlanFlight::getAcNo, FltCapacityPlanFlight::getDepTimeBj));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltCapacityPlan savePlanDraft(FlightPlanningDtos.CapacityPlanSaveRequest request) {
        // 1. 强校验航班航段唯一性 & 每架飞机过站衔接连续
        Set<String> uniqueKeys = new HashSet<>();
        Map<String, List<FlightPlanningDtos.GanttFlightItem>> byAc = new HashMap<>();
        for (FlightPlanningDtos.GanttFlightItem f : request.getFlights()) {
            if (f.isPredict() || (f.getAcNo() != null && f.getAcNo().startsWith("虚拟飞机"))) {
                throw new BusinessException(400, "预测虚拟飞机班次不可直接保存为正式计划，请先替换为真实机号");
            }
            String key = f.getCarrierCode() + f.getFlightNo() + "|" + f.getFlightDate()
                    + "|" + f.getDepAirportCode() + "|" + f.getArrAirportCode();
            if (!uniqueKeys.add(key)) {
                throw new BusinessException(409, "编排计划中存在重复航班航段: " + key);
            }
            byAc.computeIfAbsent(f.getAcNo(), k -> new ArrayList<>()).add(f);
        }
        for (Map.Entry<String, List<FlightPlanningDtos.GanttFlightItem>> e : byAc.entrySet()) {
            List<FlightPlanningDtos.GanttFlightItem> sorted = e.getValue().stream()
                    .sorted(Comparator.comparing(FlightPlanningDtos.GanttFlightItem::getDepTimeBj))
                    .toList();
            for (int i = 1; i < sorted.size(); i++) {
                FlightPlanningDtos.GanttFlightItem prev = sorted.get(i - 1);
                FlightPlanningDtos.GanttFlightItem curr = sorted.get(i);
                if (!prev.getArrAirportCode().equals(curr.getDepAirportCode())) {
                    throw new BusinessException(400, "飞机 " + e.getKey() + " 航站不衔接: "
                            + prev.getArrAirportCode() + " != " + curr.getDepAirportCode());
                }
            }
        }

        Long tenantId = ServiceIdentityContext.requireTenantId();
        String season = upper(request.getPlanSeason());
        String planType = upper(request.getPlanType());
        // 清理同区间未发布旧草稿
        List<FltCapacityPlan> oldDrafts = planMapper.selectList(new LambdaQueryWrapper<FltCapacityPlan>()
                .eq(FltCapacityPlan::getPlanSeason, season)
                .eq(FltCapacityPlan::getPlanType, planType)
                .eq(FltCapacityPlan::getPlanStartDate, request.getPlanStartDate())
                .eq(FltCapacityPlan::getPlanEndDate, request.getPlanEndDate())
                .eq(FltCapacityPlan::getIsPublish, "N"));
        for (FltCapacityPlan draft : oldDrafts) {
            planFlightMapper.delete(new LambdaQueryWrapper<FltCapacityPlanFlight>().eq(FltCapacityPlanFlight::getPlanId, draft.getId()));
            planMaintMapper.delete(new LambdaQueryWrapper<FltCapacityPlanMaintenance>().eq(FltCapacityPlanMaintenance::getPlanId, draft.getId()));
            planMapper.deleteById(draft.getId());
        }

        FltCapacityPlan plan = new FltCapacityPlan();
        plan.setTenantId(tenantId);
        plan.setPlanNo(season + "-" + MMDD.format(request.getPlanStartDate()) + "-" + MMDD.format(request.getPlanEndDate()));
        plan.setPlanName(request.getPlanName().trim());
        plan.setPlanType(planType);
        plan.setPlanSeason(season);
        plan.setPlanVersion(0);
        plan.setPlanStartDate(request.getPlanStartDate());
        plan.setPlanEndDate(request.getPlanEndDate());
        plan.setScheduleMode(request.getScheduleMode());
        plan.setTotalFlight(request.getTotalFlight() > 0 ? request.getTotalFlight() : request.getFlights().size());
        plan.setPlanFlight(request.getFlights().size());
        plan.setIsPublish("N");
        planMapper.insert(plan);

        for (FlightPlanningDtos.GanttFlightItem f : request.getFlights()) {
            FltCapacityPlanFlight row = new FltCapacityPlanFlight();
            row.setTenantId(tenantId);
            row.setPlanId(plan.getId());
            row.setAcNo(upper(f.getAcNo()));
            row.setAcType(upper(f.getAcType()));
            row.setCarrierCode(upper(f.getCarrierCode()));
            row.setFlightNo(f.getFlightNo().trim());
            row.setFlightDate(f.getFlightDate());
            row.setFlightSegDate(f.getFlightSegDate() != null ? f.getFlightSegDate() : f.getFlightDate());
            row.setDepAirportCode(upper(f.getDepAirportCode()));
            row.setArrAirportCode(upper(f.getArrAirportCode()));
            row.setDri(StringUtils.hasText(f.getDri()) ? upper(f.getDri()) : "I");
            row.setDepTimeBj(f.getDepTimeBj());
            row.setArrTimeBj(f.getArrTimeBj());
            row.setDepTimeUtc(f.getDepTimeUtc() != null ? f.getDepTimeUtc() : f.getDepTimeBj().minusHours(8));
            row.setArrTimeUtc(f.getArrTimeUtc() != null ? f.getArrTimeUtc() : f.getArrTimeBj().minusHours(8));
            row.setDepTimeLc(f.getDepTimeLc() != null ? f.getDepTimeLc() : f.getDepTimeBj());
            row.setArrTimeLc(f.getArrTimeLc() != null ? f.getArrTimeLc() : f.getArrTimeBj());
            row.setServiceType("F");
            row.setAdjustType("4");
            row.setSerialNo(f.getSerialNo() != null ? f.getSerialNo() : 1);
            row.setFlightLoopInfo(f.getFlightLoopInfo());
            row.setFltRoute(f.getFltRoute());
            row.setIsPredict(0);
            planFlightMapper.insert(row);
        }

        // 固化同期维修快照
        List<FltAircraftMaintenance> maints = maintenanceMapper.selectList(
                new LambdaQueryWrapper<FltAircraftMaintenance>()
                        .le(FltAircraftMaintenance::getStartTime, request.getPlanEndDate().plusDays(1).atTime(23, 59))
                        .ge(FltAircraftMaintenance::getEndTime, request.getPlanStartDate().atStartOfDay()));
        for (FltAircraftMaintenance m : maints) {
            FltCapacityPlanMaintenance pm = new FltCapacityPlanMaintenance();
            pm.setTenantId(tenantId);
            pm.setPlanId(plan.getId());
            pm.setAcNo(m.getAcNo());
            pm.setMaintenanceType(m.getMaintenanceType());
            pm.setStartTime(m.getStartTime());
            pm.setEndTime(m.getEndTime());
            pm.setDNo(m.getDNo());
            pm.setRemarks(m.getRemarks());
            planMaintMapper.insert(pm);
        }
        return plan;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightPlanningDtos.CapacityPlanPublishResultVO publishPlan(Long planId, boolean syncToDynamics) {
        FltCapacityPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw new BusinessException(404, "编排计划不存在");
        }
        List<FltCapacityPlanFlight> newFlights = listPlanFlights(planId);
        if (newFlights.isEmpty()) {
            throw new BusinessException(400, "计划下无航班明细，无法发布");
        }

        // 查找同区间上一次已发布版本，计算版本号递增与增量 diff (TIME / RECOVER / CANCEL)
        FltCapacityPlan prevPublished = planMapper.selectOne(new LambdaQueryWrapper<FltCapacityPlan>()
                .eq(FltCapacityPlan::getPlanSeason, plan.getPlanSeason())
                .eq(FltCapacityPlan::getPlanType, plan.getPlanType())
                .eq(FltCapacityPlan::getPlanStartDate, plan.getPlanStartDate())
                .eq(FltCapacityPlan::getPlanEndDate, plan.getPlanEndDate())
                .eq(FltCapacityPlan::getIsPublish, "Y")
                .orderByDesc(FltCapacityPlan::getPlanVersion)
                .last("LIMIT 1"));

        int nextVersion = prevPublished != null ? prevPublished.getPlanVersion() + 1 : 1;
        Map<String, FltCapacityPublishFlight> prevPubMap = new LinkedHashMap<>();
        if (prevPublished != null) {
            List<FltCapacityPublishFlight> prevRows = publishFlightMapper.selectList(
                    new LambdaQueryWrapper<FltCapacityPublishFlight>()
                            .eq(FltCapacityPublishFlight::getPlanId, prevPublished.getId()));
            for (FltCapacityPublishFlight r : prevRows) {
                prevPubMap.put(pubKey(r.getCarrierCode(), r.getFlightNo(), r.getFlightDate(),
                        r.getDepAirportCode(), r.getArrAirportCode()), r);
            }
        }

        plan.setPlanVersion(nextVersion);
        plan.setIsPublish("Y");
        plan.setPublishTime(LocalDateTime.now());
        planMapper.updateById(plan);

        int timeAdjusted = 0;
        int recovered = 0;
        int cancelled = 0;
        int syncedDynamics = 0;
        Set<String> seenKeys = new HashSet<>();

        for (FltCapacityPlanFlight f : newFlights) {
            String key = pubKey(f.getCarrierCode(), f.getFlightNo(), f.getFlightDate(),
                    f.getDepAirportCode(), f.getArrAirportCode());
            seenKeys.add(key);
            Long wbId = resolveOrCreateFlightIdWb(plan.getTenantId(), f.getCarrierCode(), f.getFlightNo(),
                    f.getFlightDate(), f.getDepAirportCode(), f.getArrAirportCode());

            FltCapacityPublishFlight prev = prevPubMap.get(key);
            String adjustType;
            int publishCount;
            if (prev == null) {
                adjustType = "TIME";
                publishCount = 1;
                timeAdjusted++;
            } else if ("CANCEL".equals(prev.getAdjustType())) {
                adjustType = "RECOVER";
                publishCount = prev.getPublishCount() + 1;
                recovered++;
            } else {
                adjustType = "TIME";
                publishCount = prev.getPublishCount() + 1;
                timeAdjusted++;
            }

            FltCapacityPublishFlight pub = new FltCapacityPublishFlight();
            pub.setTenantId(plan.getTenantId());
            pub.setPlanId(plan.getId());
            pub.setFlightIdWb(wbId);
            pub.setAcNo(f.getAcNo());
            pub.setAcType(f.getAcType());
            pub.setCarrierCode(f.getCarrierCode());
            pub.setFlightNo(f.getFlightNo());
            pub.setFlightDate(f.getFlightDate());
            pub.setFlightSegDate(f.getFlightSegDate());
            pub.setDepAirportCode(f.getDepAirportCode());
            pub.setArrAirportCode(f.getArrAirportCode());
            pub.setDri(f.getDri());
            pub.setDepTimeBj(f.getDepTimeBj());
            pub.setArrTimeBj(f.getArrTimeBj());
            pub.setDepTimeUtc(f.getDepTimeUtc());
            pub.setArrTimeUtc(f.getArrTimeUtc());
            pub.setDepTimeLc(f.getDepTimeLc());
            pub.setArrTimeLc(f.getArrTimeLc());
            pub.setAdjustType(adjustType);
            pub.setPublishCount(publishCount);
            pub.setFltRoute(f.getFltRoute());
            pub.setBaseAirport(f.getDepAirportCode());
            pub.setPublishResult(1);
            pub.setPublishResultReason("OK (Local FOC/Outbox Adapter)");
            publishFlightMapper.insert(pub);

            if (syncToDynamics && flightIngestService != null) {
                FlightSsotDtos.StandardFlightSegmentDTO seg = new FlightSsotDtos.StandardFlightSegmentDTO();
                seg.setSourceSystem("PLAN");
                seg.setSourceSegmentId("WB-" + wbId + "-V" + nextVersion);
                seg.setCarrierCode(f.getCarrierCode());
                seg.setFlightNo(f.getFlightNo());
                seg.setFlightDate(f.getFlightDate());
                seg.setDepAirportCode(f.getDepAirportCode());
                seg.setArrAirportCode(f.getArrAirportCode());
                seg.setActype(f.getAcType());
                seg.setAircraftNo(f.getAcNo());
                seg.setFlightCategory("C");
                seg.setRawDi(f.getDri());
                seg.setFlightStatus("NORMAL");
                seg.setPlanDepTimeLc(f.getDepTimeLc());
                seg.setPlanArrTimeLc(f.getArrTimeLc());
                flightIngestService.ingestSegment(seg);
                syncedDynamics++;
            }
        }

        // 前版存在但本版移除的航班 -> 标记 CANCEL 发布，保持 FOC 同步一致
        for (Map.Entry<String, FltCapacityPublishFlight> entry : prevPubMap.entrySet()) {
            if (!seenKeys.contains(entry.getKey()) && !"CANCEL".equals(entry.getValue().getAdjustType())) {
                FltCapacityPublishFlight old = entry.getValue();
                FltCapacityPublishFlight cancelRow = new FltCapacityPublishFlight();
                cancelRow.setTenantId(plan.getTenantId());
                cancelRow.setPlanId(plan.getId());
                cancelRow.setFlightIdWb(old.getFlightIdWb());
                cancelRow.setAcNo(old.getAcNo());
                cancelRow.setAcType(old.getAcType());
                cancelRow.setCarrierCode(old.getCarrierCode());
                cancelRow.setFlightNo(old.getFlightNo());
                cancelRow.setFlightDate(old.getFlightDate());
                cancelRow.setFlightSegDate(old.getFlightSegDate());
                cancelRow.setDepAirportCode(old.getDepAirportCode());
                cancelRow.setArrAirportCode(old.getArrAirportCode());
                cancelRow.setDri(old.getDri());
                cancelRow.setDepTimeBj(old.getDepTimeBj());
                cancelRow.setArrTimeBj(old.getArrTimeBj());
                cancelRow.setDepTimeUtc(old.getDepTimeUtc());
                cancelRow.setArrTimeUtc(old.getArrTimeUtc());
                cancelRow.setDepTimeLc(old.getDepTimeLc());
                cancelRow.setArrTimeLc(old.getArrTimeLc());
                cancelRow.setAdjustType("CANCEL");
                cancelRow.setPublishCount(old.getPublishCount() + 1);
                cancelRow.setFltRoute(old.getFltRoute());
                cancelRow.setBaseAirport(old.getBaseAirport());
                cancelRow.setPublishResult(1);
                cancelRow.setPublishResultReason("CANCELLED_IN_NEW_VERSION");
                publishFlightMapper.insert(cancelRow);
                cancelled++;
            }
        }

        // 同事务写入 Outbox 通知下游收益/订舱域
        if (reliableMessageRelay != null) {
            String msgKey = "cap-pub-" + plan.getId() + "-v" + nextVersion + "-" + UUID.randomUUID();
            Map<String, Object> payload = Map.of(
                    "eventType", EVENT_CAPACITY_PUBLISHED,
                    "planId", plan.getId(),
                    "planNo", plan.getPlanNo(),
                    "planVersion", nextVersion,
                    "planType", plan.getPlanType(),
                    "publishedCount", timeAdjusted + recovered + cancelled);
            reliableMessageRelay.send(FlightDynamicServiceImpl.FLIGHT_DOMAIN_BINDING, payload, plan.getTenantId(), msgKey);
        }

        return new FlightPlanningDtos.CapacityPlanPublishResultVO(
                plan.getId(), plan.getPlanNo(), nextVersion,
                timeAdjusted + recovered + cancelled, timeAdjusted, recovered, cancelled, syncedDynamics);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<FltCapacityPublishFlight> pagePublishedFlights(int pageNum, int pageSize,
                                                                     LocalDate startDate, LocalDate endDate,
                                                                     String flightNo, String adjustType) {
        LambdaQueryWrapper<FltCapacityPublishFlight> w = new LambdaQueryWrapper<FltCapacityPublishFlight>()
                .orderByDesc(FltCapacityPublishFlight::getId);
        if (startDate != null) {
            w.ge(FltCapacityPublishFlight::getFlightDate, startDate);
        }
        if (endDate != null) {
            w.le(FltCapacityPublishFlight::getFlightDate, endDate);
        }
        if (StringUtils.hasText(flightNo)) {
            w.like(FltCapacityPublishFlight::getFlightNo, flightNo.trim());
        }
        if (StringUtils.hasText(adjustType)) {
            w.eq(FltCapacityPublishFlight::getAdjustType, upper(adjustType));
        }
        Page<FltCapacityPublishFlight> page = publishFlightMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public byte[] exportPlanZip(Long planId) {
        FltCapacityPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw new BusinessException(404, "编排计划不存在");
        }
        List<FltCapacityPlanFlight> flights = listPlanFlights(planId);
        List<FltCapacityPlanMaintenance> maints = planMaintMapper.selectList(
                new LambdaQueryWrapper<FltCapacityPlanMaintenance>().eq(FltCapacityPlanMaintenance::getPlanId, planId));

        StringBuilder bjSchedule = new StringBuilder("机号,机型,航班号,航班日期,起飞站,到达站,起飞(BJ),到达(BJ),航线\n");
        StringBuilder utcSchedule = new StringBuilder("机号,机型,航班号,航班日期,起飞站,到达站,起飞(UTC),到达(UTC),航线\n");
        StringBuilder connectSheet = new StringBuilder("类型,机号,事件,起始(BJ),截止(BJ),备注\n");
        for (FltCapacityPlanFlight f : flights) {
            bjSchedule.append(String.format("%s,%s,%s%s,%s,%s,%s,%s,%s,%s\n",
                    f.getAcNo(), f.getAcType(), f.getCarrierCode(), f.getFlightNo(),
                    f.getFlightDate(), f.getDepAirportCode(), f.getArrAirportCode(),
                    f.getDepTimeBj(), f.getArrTimeBj(), f.getFltRoute()));
            utcSchedule.append(String.format("%s,%s,%s%s,%s,%s,%s,%s,%s,%s\n",
                    f.getAcNo(), f.getAcType(), f.getCarrierCode(), f.getFlightNo(),
                    f.getFlightDate(), f.getDepAirportCode(), f.getArrAirportCode(),
                    f.getDepTimeUtc(), f.getArrTimeUtc(), f.getFltRoute()));
            connectSheet.append(String.format("FLIGHT,%s,%s%s %s-%s,%s,%s,\n",
                    f.getAcNo(), f.getCarrierCode(), f.getFlightNo(),
                    f.getDepAirportCode(), f.getArrAirportCode(), f.getDepTimeBj(), f.getArrTimeBj()));
        }
        for (FltCapacityPlanMaintenance m : maints) {
            connectSheet.append(String.format("MAINTENANCE,%s,%s检,%s,%s,%s\n",
                    m.getAcNo(), m.getMaintenanceType(), m.getStartTime(), m.getEndTime(),
                    m.getRemarks() != null ? m.getRemarks() : ""));
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            writeZipEntry(zos, plan.getPlanNo() + "-BJ-schedule.csv", bjSchedule.toString());
            writeZipEntry(zos, plan.getPlanNo() + "-UTC-schedule.csv", utcSchedule.toString());
            writeZipEntry(zos, plan.getPlanNo() + "-aircraft-connect.csv", connectSheet.toString());
            zos.finish();
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new BusinessException(500, "导出排班 ZIP 失败: " + ex.getMessage());
        }
    }

    private void writeZipEntry(ZipOutputStream zos, String name, String content) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private Long resolveOrCreateFlightIdWb(Long tenantId, String carrier, String flightNo,
                                           LocalDate date, String dep, String arr) {
        FltCapacityPublishFlightId existing = publishFlightIdMapper.selectOne(
                new LambdaQueryWrapper<FltCapacityPublishFlightId>()
                        .eq(FltCapacityPublishFlightId::getCarrierCode, carrier)
                        .eq(FltCapacityPublishFlightId::getFlightNo, flightNo)
                        .eq(FltCapacityPublishFlightId::getFlightDate, date)
                        .eq(FltCapacityPublishFlightId::getDepAirportCode, dep)
                        .eq(FltCapacityPublishFlightId::getArrAirportCode, arr)
                        .last("LIMIT 1"));
        if (existing != null) {
            return existing.getFlightIdWb();
        }
        FltCapacityPublishFlightId created = new FltCapacityPublishFlightId();
        created.setTenantId(tenantId);
        created.setCarrierCode(carrier);
        created.setFlightNo(flightNo);
        created.setFlightDate(date);
        created.setDepAirportCode(dep);
        created.setArrAirportCode(arr);
        publishFlightIdMapper.insert(created);
        return created.getFlightIdWb();
    }

    private String pubKey(String cc, String fn, LocalDate d, String dep, String arr) {
        return cc + fn + "|" + d + "|" + dep + "|" + arr;
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
