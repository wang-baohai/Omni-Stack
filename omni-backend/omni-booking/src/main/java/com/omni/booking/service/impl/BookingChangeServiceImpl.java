package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.change.BookingChangeStrategy;
import com.omni.booking.change.BookingChangeStrategyFactory;
import com.omni.booking.change.FlightEditChangeStrategy;
import com.omni.booking.change.FlightTransferChangeStrategy;
import com.omni.booking.change.FlightUuChangeStrategy;
import com.omni.booking.change.SalesPolicyChangeStrategy;
import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgChangeDetail;
import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgChangeDetailMapper;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.service.BookingChangeService;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.booking.validation.SkipRule;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 订舱变更四策略协调引擎实现（以新换旧重构为 BookingChangeStrategyFactory + 4 策略类 + fail-closed 起飞守卫 + 8 字段并发互斥）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
public class BookingChangeServiceImpl implements BookingChangeService {

    /** 订舱级并发互斥 8 字段（在 segment_id IS NULL 维度校验） */
    public static final Set<String> BOOKING_LEVEL_MUTEX_FIELDS = Set.of(
            "limitFlag", "remarks", "sphcd", "pieces", "weight", "chargeWeight", "volume", "density", "salesPolicyCode");

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BkgChangeRequestMapper changeRequestMapper;
    private final BkgChangeDetailMapper changeDetailMapper;
    private final BookingConfigFlagService configFlagService;
    private final BookingApproveService approveService;
    private final BookingWorkflowCoordinator workflowCoordinator;
    private final BookingChangeFailureRecorder failureRecorder;
    private final BookingChangeTxRunner txRunner;
    private final ObjectMapper objectMapper;
    private final BookingChangeStrategyFactory strategyFactory;
    private final FlightEditChangeStrategy editChangeStrategy;
    private final FlightDepartureGuard departureGuard;

    /** 兼容既有单测/IT 的 10 参构造（自动装配内置 4 策略实例） */
    public BookingChangeServiceImpl(
            BkgReservationMapper reservationMapper,
            BkgSegmentMapper segmentMapper,
            BkgChangeRequestMapper changeRequestMapper,
            BkgChangeDetailMapper changeDetailMapper,
            BookingConfigFlagService configFlagService,
            BookingApproveService approveService,
            BookingWorkflowCoordinator workflowCoordinator,
            BookingChangeFailureRecorder failureRecorder,
            BookingChangeTxRunner txRunner,
            ObjectMapper objectMapper) {
        this(reservationMapper, segmentMapper, changeRequestMapper, changeDetailMapper,
                configFlagService, approveService, workflowCoordinator, failureRecorder,
                txRunner, objectMapper, null, null, null);
    }

    @Autowired
    public BookingChangeServiceImpl(
            BkgReservationMapper reservationMapper,
            BkgSegmentMapper segmentMapper,
            BkgChangeRequestMapper changeRequestMapper,
            BkgChangeDetailMapper changeDetailMapper,
            BookingConfigFlagService configFlagService,
            BookingApproveService approveService,
            BookingWorkflowCoordinator workflowCoordinator,
            BookingChangeFailureRecorder failureRecorder,
            BookingChangeTxRunner txRunner,
            ObjectMapper objectMapper,
            BookingChangeStrategyFactory strategyFactory,
            FlightDepartureGuard departureGuard,
            ReliableMessageRelay reliableMessageRelay) {
        this.reservationMapper = reservationMapper;
        this.segmentMapper = segmentMapper;
        this.changeRequestMapper = changeRequestMapper;
        this.changeDetailMapper = changeDetailMapper;
        this.configFlagService = configFlagService;
        this.approveService = approveService;
        this.workflowCoordinator = workflowCoordinator;
        this.failureRecorder = failureRecorder;
        this.txRunner = txRunner;
        this.objectMapper = objectMapper;
        this.departureGuard = departureGuard;
        FlightEditChangeStrategy fallbackEdit = new FlightEditChangeStrategy(reservationMapper, segmentMapper, approveService);
        if (strategyFactory != null) {
            this.strategyFactory = strategyFactory;
            this.editChangeStrategy = (FlightEditChangeStrategy) strategyFactory.require(BookingChangeDtos.TYPE_FLIGHT_EDIT);
        } else {
            this.editChangeStrategy = fallbackEdit;
            this.strategyFactory = new BookingChangeStrategyFactory(List.of(
                    new FlightUuChangeStrategy(approveService),
                    fallbackEdit,
                    new FlightTransferChangeStrategy(approveService),
                    new SalesPolicyChangeStrategy(reservationMapper, segmentMapper, reliableMessageRelay, objectMapper)));
        }
    }

    private record PersistedSubmission(
            BkgChangeRequest directChange,
            BkgChangeRequest approvalChange,
            boolean needStartWorkflow,
            String message) {
    }

    /** {@inheritDoc} */
    @Override
    public BookingChangeDtos.SubmitChangeResponse submitChange(BookingChangeDtos.SubmitChangeRequest req) {
        PersistedSubmission persisted = txRunner.runInTx(() -> persistSubmissionInTx(req));

        BkgChangeRequest approvalRow = persisted.approvalChange();
        if (approvalRow != null && persisted.needStartWorkflow()) {
            approvalRow = workflowCoordinator.startWorkflow(approvalRow);
        }

        BookingChangeDtos.ChangeRequestVO directVo = persisted.directChange() != null
                ? toVO(persisted.directChange()) : null;
        BookingChangeDtos.ChangeRequestVO approvalVo = approvalRow != null
                ? toVO(approvalRow) : null;
        return new BookingChangeDtos.SubmitChangeResponse(directVo, approvalVo, persisted.message());
    }

    private PersistedSubmission persistSubmissionInTx(BookingChangeDtos.SubmitChangeRequest req) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();

        BkgReservation res = reservationMapper.selectById(req.getResId());
        if (res == null) {
            throw new BusinessException(404, "订舱记录不存在: " + req.getResId());
        }
        List<BkgSegment> allResSegs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getResId, res.getId())
                .orderByAsc(BkgSegment::getId));
        List<BkgSegment> targetSegs = resolveTargetSegments(allResSegs, req.getSegmentIds());

        // 提交前严格 fail-closed 起飞校验（涉及原航段与目标选中航段）
        validatePreSubmitNotDeparted(tenantId, targetSegs);

        if (BookingChangeDtos.TYPE_FLIGHT_EDIT.equals(req.getChangeType())) {
            return handleFlightEditSplit(tenantId, res, allResSegs, targetSegs, req);
        }

        BookingChangeStrategy strategy = strategyFactory.require(req.getChangeType());
        List<BkgSegment> affectedSegs = expandWithChildrenIfNoAwb(res, targetSegs);
        List<BkgChangeDetail> details = strategy.buildDetails(tenantId, res, affectedSegs, req);
        if (details.isEmpty()) {
            throw new BusinessException(400, "未检测到任何实际字段变更，无需提交变更申请");
        }
        assertNoInFlightConflict(res.getId(), affectedSegs, details);

        Long headerSegId = strategy.forceNullHeaderSegmentId()
                ? null : (affectedSegs.isEmpty() ? null : affectedSegs.getFirst().getId());
        BkgChangeRequest change = insertChangeAndDetails(
                tenantId, res, headerSegId, req, details, "APPLYING", null);

        boolean needStart = prepareDispatchInTx(change, req);
        boolean directAgreed = "AGREED".equals(change.getStatus());
        return new PersistedSubmission(
                directAgreed ? change : null,
                directAgreed ? null : change,
                needStart,
                directAgreed ? "变更已直接生效" : "变更申请已提交审批");
    }

    /** 改单提交前严格 fail-closed 航班起飞检查 */
    private void validatePreSubmitNotDeparted(Long tenantId, List<BkgSegment> targetSegs) {
        if (departureGuard == null || targetSegs == null) {
            return;
        }
        for (BkgSegment seg : targetSegs) {
            if ("UU".equalsIgnoreCase(seg.getStatus())) {
                continue;
            }
            if (departureGuard.isFlightDepartedFailClosed(tenantId, seg.getCarrierCode(), seg.getFlightNo(),
                    seg.getFlightDate(), seg.getDepAirportCode(), seg.getArrAirportCode())) {
                throw new BusinessException(400, "航段航班已起飞或动态缺失且已过航班日期，禁止提交改单: "
                        + seg.getCarrierCode() + seg.getFlightNo() + " " + seg.getFlightDate());
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public BookingChangeDtos.ChangeRequestVO retryStartWorkflow(Long changeId) {
        BkgChangeRequest change = changeRequestMapper.selectById(changeId);
        if (change == null) {
            throw new BusinessException(404, "变更申请单不存在");
        }
        if ("AGREED".equals(change.getStatus()) || "REJECTED".equals(change.getStatus())) {
            throw new BusinessException(409, "终态变更单不允许重试启动审批流");
        }
        if ("STARTED".equals(change.getWorkflowStartStatus())) {
            return toVO(change);
        }
        return toVO(workflowCoordinator.startWorkflow(change));
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingChangeDtos.ChangeRequestVO> pageChanges(int pageNum, int pageSize,
                                                                     Long resId, String changeType, String status) {
        LambdaQueryWrapper<BkgChangeRequest> wrapper = new LambdaQueryWrapper<BkgChangeRequest>()
                .orderByDesc(BkgChangeRequest::getId);
        if (resId != null) {
            wrapper.eq(BkgChangeRequest::getResId, resId);
        }
        if (StringUtils.hasText(changeType)) {
            wrapper.eq(BkgChangeRequest::getChangeType, changeType.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(BkgChangeRequest::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        Page<BkgChangeRequest> page = changeRequestMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingChangeDtos.ChangeRequestVO> rows = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public BookingChangeDtos.ChangeRequestVO getDetail(Long changeId) {
        BkgChangeRequest row = changeRequestMapper.selectById(changeId);
        if (row == null) {
            throw new BusinessException(404, "变更申请单不存在");
        }
        return toVO(row);
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingChangeDtos.ChangeRequestVO> listLatestByResId(Long resId) {
        return changeRequestMapper.selectList(new LambdaQueryWrapper<BkgChangeRequest>()
                        .eq(BkgChangeRequest::getResId, resId)
                        .orderByDesc(BkgChangeRequest::getId)
                        .last("LIMIT 20"))
                .stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public BookingChangeDtos.ChangeRequestVO getApprovalView(Long changeId, String taskId) {
        BkgChangeRequest row = changeRequestMapper.selectById(changeId);
        if (row == null) {
            throw new BusinessException(404, "变更申请单不存在");
        }
        workflowCoordinator.validateTaskAssignment(row, taskId);
        return toVO(row);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleWorkflowCompleted(Long changeId, int attempt, String result, String reply) {
        BkgChangeRequest change = changeRequestMapper.selectById(changeId);
        if (change == null) {
            log.warn("订舱变更回调未找到申请单: changeId={}", changeId);
            return;
        }
        if ("AGREED".equals(change.getStatus()) && Integer.valueOf(1).equals(change.getExecuteSuccess())) {
            log.info("订舱变更已成功执行，重复回调幂等忽略: changeId={}", changeId);
            return;
        }
        if ("PENDING".equals(change.getWorkflowStartStatus())) {
            throw new IllegalStateException("变更单尚处于 PENDING 启动未确认，等待重试: changeId=" + changeId);
        }

        if (!"APPROVED".equalsIgnoreCase(result)) {
            change.setStatus("REJECTED");
            change.setChangeReply(StringUtils.hasText(reply) ? reply : "审批驳回");
            changeRequestMapper.updateById(change);
            return;
        }

        try {
            BookingChangeDtos.SubmitChangeRequest snapshot =
                    objectMapper.readValue(change.getRequestSnapshotJson(), BookingChangeDtos.SubmitChangeRequest.class);
            executeStrategyAction(change.getTenantId(), change.getResId(), snapshot, SkipRule.ALL_TIME_AND_PERMISSION);
            change.setStatus("AGREED");
            change.setExecuteSuccess(1);
            change.setExecuteRemark("审批通过并已执行生效");
            change.setChangeReply(StringUtils.hasText(reply) ? reply : "同意变更");
            changeRequestMapper.updateById(change);
        } catch (Exception ex) {
            failureRecorder.recordFailure(changeId, ex.getMessage());
            throw (ex instanceof BusinessException be) ? be : new BusinessException(400, "变更回调执行失败: " + ex.getMessage());
        }
    }

    // ==================== FLIGHT_EDIT 混合拆分 ====================

    private PersistedSubmission handleFlightEditSplit(
            Long tenantId, BkgReservation res, List<BkgSegment> allResSegs, List<BkgSegment> targetSegs,
            BookingChangeDtos.SubmitChangeRequest req) {

        List<BkgChangeDetail> directDetails = new ArrayList<>();
        List<BkgChangeDetail> approvalDetails = new ArrayList<>();

        if (req.getNewPieces() != null && !Objects.equals(req.getNewPieces(), res.getPieces())) {
            directDetails.add(detail(tenantId, res.getId(), null, "pieces",
                    str(res.getPieces()), str(req.getNewPieces())));
        }
        if (req.getNewWeight() != null && !sameDecimal(req.getNewWeight(), res.getWeight())) {
            directDetails.add(detail(tenantId, res.getId(), null, "weight",
                    fmt3(res.getWeight()), fmt3(req.getNewWeight())));
        }
        if (req.getNewChargeWeight() != null && !sameDecimal(req.getNewChargeWeight(), res.getChargeWeight())) {
            directDetails.add(detail(tenantId, res.getId(), null, "chargeWeight",
                    fmt3(res.getChargeWeight()), fmt3(req.getNewChargeWeight())));
        }
        if (req.getNewVolume() != null && !sameDecimal(req.getNewVolume(), res.getVolume())) {
            directDetails.add(detail(tenantId, res.getId(), null, "volume",
                    fmt3(res.getVolume()), fmt3(req.getNewVolume())));
        }
        if (req.getNewDensity() != null && !sameTrim(req.getNewDensity(), res.getDensity())) {
            directDetails.add(detail(tenantId, res.getId(), null, "density",
                    res.getDensity(), req.getNewDensity().trim()));
        }

        if (req.getNewRemarks() != null && !sameTrim(req.getNewRemarks(), res.getRemarks())) {
            approvalDetails.add(detail(tenantId, res.getId(), null, "remarks",
                    res.getRemarks(), req.getNewRemarks().trim()));
        }
        if (req.getNewSphcd() != null && !FlightEditChangeStrategy.normalizeSphSet(req.getNewSphcd())
                .equals(FlightEditChangeStrategy.normalizeSphSet(res.getSphcd()))) {
            approvalDetails.add(detail(tenantId, res.getId(), null, "sphcd",
                    res.getSphcd(), FlightEditChangeStrategy.normalizeSphCsv(req.getNewSphcd())));
        }
        for (BkgSegment seg : targetSegs) {
            if (req.getNewSegRemarks() != null && !sameTrim(req.getNewSegRemarks(), seg.getSegRemarks())) {
                approvalDetails.add(detail(tenantId, res.getId(), seg.getId(), "segRemarks",
                        seg.getSegRemarks(), req.getNewSegRemarks().trim()));
            }
            if (req.getNewUldRemarks() != null && !sameTrim(req.getNewUldRemarks(), seg.getUldRemarks())) {
                approvalDetails.add(detail(tenantId, res.getId(), seg.getId(), "uldRemarks",
                        seg.getUldRemarks(), req.getNewUldRemarks().trim()));
            }
        }

        if (directDetails.isEmpty() && approvalDetails.isEmpty()) {
            throw new BusinessException(400, "未检测到实际字段变更（空白或特货顺序调整不构成变更）");
        }

        BkgChangeRequest directRow = null;
        if (!directDetails.isEmpty()) {
            // 仅修改有效航段 req* 与主单量，严禁覆写 cfm*！
            editChangeStrategy.applyQuantityEditDirectly(res, allResSegs, req);
            directRow = insertChangeAndDetails(
                    tenantId, res, targetSegs.isEmpty() ? null : targetSegs.getFirst().getId(),
                    req, directDetails, "AGREED", 1);
            directRow.setExecuteRemark("数量/密度修改已直接生效并留痕（未改已确认 cfm*）");
            changeRequestMapper.updateById(directRow);
        }

        BkgChangeRequest approvalRow = null;
        boolean needStartWorkflow = false;
        if (!approvalDetails.isEmpty()) {
            assertNoInFlightConflict(res.getId(), targetSegs, approvalDetails);
            approvalRow = insertChangeAndDetails(
                    tenantId, res, targetSegs.isEmpty() ? null : targetSegs.getFirst().getId(),
                    req, approvalDetails, "APPLYING", null);
            needStartWorkflow = prepareDispatchInTx(approvalRow, req);
        }

        String msg = (directRow != null && approvalRow != null)
                ? "数量/密度变更已直接生效，备注/特货变更已拆分提交审批"
                : (directRow != null ? "数量/密度变更已直接生效" : "备注/特货变更已提交审批");
        return new PersistedSubmission(directRow, approvalRow, needStartWorkflow, msg);
    }

    private boolean prepareDispatchInTx(BkgChangeRequest change,
                                        BookingChangeDtos.SubmitChangeRequest req) {
        if (configFlagService.isEnabled(BookingSpaceDtos.FLAG_CHANGE_DIRECT_APPROVE)) {
            executeStrategyAction(change.getTenantId(), change.getResId(), req, SkipRule.ALL_TIME_AND_PERMISSION);
            change.setStatus("AGREED");
            change.setExecuteSuccess(1);
            change.setExecuteRemark("跳过工作流直接生效");
            changeRequestMapper.updateById(change);
            return false;
        }
        if (configFlagService.isEnabled(BookingSpaceDtos.FLAG_CHANGE_SKIP_WORKFLOW)) {
            return false;
        }
        return true;
    }

    private void executeStrategyAction(Long tenantId, Long resId, BookingChangeDtos.SubmitChangeRequest req,
                                       Predicate<BookingValidationHandler> skipRule) {
        BkgReservation res = reservationMapper.selectById(resId);
        if (res == null) {
            throw new BusinessException(404, "订舱记录不存在: " + resId);
        }
        List<BkgSegment> all = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getResId, res.getId())
                .orderByAsc(BkgSegment::getId));
        List<BkgSegment> targetSegs = resolveTargetSegments(all, req.getSegmentIds());
        strategyFactory.require(req.getChangeType()).execute(tenantId, res, targetSegs, req, skipRule);
    }

    private void assertNoInFlightConflict(Long resId, List<BkgSegment> affectedSegs, List<BkgChangeDetail> details) {
        List<BkgChangeRequest> active = changeRequestMapper.selectList(new LambdaQueryWrapper<BkgChangeRequest>()
                .eq(BkgChangeRequest::getResId, resId)
                .in(BkgChangeRequest::getStatus, List.of("APPLYING", "APPROVING")));
        if (active.isEmpty()) {
            return;
        }
        Set<Long> activeChangeIds = active.stream().map(BkgChangeRequest::getId).collect(Collectors.toSet());
        List<BkgChangeDetail> activeDetails = changeDetailMapper.selectList(new LambdaQueryWrapper<BkgChangeDetail>()
                .in(BkgChangeDetail::getChangeId, activeChangeIds));

        Set<Long> targetSegIds = affectedSegs.stream().map(BkgSegment::getId).collect(Collectors.toSet());
        Set<String> targetBookingFields = details.stream()
                .filter(d -> d.getSegmentId() == null)
                .map(BkgChangeDetail::getFieldName)
                .filter(BOOKING_LEVEL_MUTEX_FIELDS::contains)
                .collect(Collectors.toSet());

        for (BkgChangeRequest req : active) {
            if (req.getSegmentId() != null && targetSegIds.contains(req.getSegmentId())) {
                throw new BusinessException(409, "航段存在审批中的变更单(" + req.getChangeNo() + ")，禁止重复提交");
            }
        }
        for (BkgChangeDetail d : activeDetails) {
            if (d.getSegmentId() != null && targetSegIds.contains(d.getSegmentId())) {
                throw new BusinessException(409, "航段 ID=" + d.getSegmentId() + " 存在在审变更冲突");
            }
            if (d.getSegmentId() == null && targetBookingFields.contains(d.getFieldName())) {
                throw new BusinessException(409, "订舱字段 [" + d.getFieldName() + "] 存在在审变更冲突");
            }
        }
    }

    private List<BkgSegment> resolveTargetSegments(List<BkgSegment> all, List<Long> segmentIds) {
        if (segmentIds == null || segmentIds.isEmpty()) {
            return all;
        }
        Set<Long> allowed = all.stream().map(BkgSegment::getId).collect(Collectors.toSet());
        for (Long id : segmentIds) {
            if (!allowed.contains(id)) {
                throw new BusinessException(400, "变更航段不属于同一订舱票，禁止跨票变更: segmentId=" + id);
            }
        }
        Set<Long> reqSet = new LinkedHashSet<>(segmentIds);
        return all.stream().filter(s -> reqSet.contains(s.getId())).toList();
    }

    private List<BkgSegment> expandWithChildrenIfNoAwb(BkgReservation res, List<BkgSegment> targetSegs) {
        List<BkgSegment> result = new ArrayList<>(targetSegs);
        if (!StringUtils.hasText(res.getAwbNo())) {
            for (BkgSegment parentSeg : targetSegs) {
                List<BkgSegment> children = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                        .eq(BkgSegment::getParentSegmentId, parentSeg.getId()));
                result.addAll(children);
            }
        }
        return result;
    }

    private BkgChangeRequest insertChangeAndDetails(Long tenantId, BkgReservation res, Long primarySegId,
                                                    BookingChangeDtos.SubmitChangeRequest req,
                                                    List<BkgChangeDetail> details, String status,
                                                    Integer executeSuccess) {
        BkgChangeRequest row = new BkgChangeRequest();
        row.setTenantId(tenantId);
        row.setChangeNo("CHG-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase(Locale.ROOT));
        row.setResId(res.getId());
        row.setSegmentId(primarySegId);
        row.setOwnParticipantCode(res.getOwnParticipantCode());
        row.setChangeType(req.getChangeType());
        row.setChangeSource(StringUtils.hasText(req.getChangeSource()) ? req.getChangeSource() : "WEB");
        row.setChangeReason(req.getChangeReason());
        row.setStatus(status);
        row.setApprovalAttempt(1);
        row.setRequestSnapshotJson(toJson(req));
        row.setExecuteSuccess(executeSuccess);
        changeRequestMapper.insert(row);

        for (BkgChangeDetail d : details) {
            d.setChangeId(row.getId());
            changeDetailMapper.insert(d);
        }
        return row;
    }

    private BkgChangeDetail detail(Long tenantId, Long resId, Long segId, String field, String oldVal, String newVal) {
        BkgChangeDetail d = new BkgChangeDetail();
        d.setTenantId(tenantId);
        d.setResId(resId);
        d.setSegmentId(segId);
        d.setFieldName(field);
        d.setOldValue(oldVal);
        d.setNewValue(newVal);
        return d;
    }

    private BookingChangeDtos.ChangeRequestVO toVO(BkgChangeRequest r) {
        List<BookingChangeDtos.ChangeDetailVO> details = changeDetailMapper.selectList(
                        new LambdaQueryWrapper<BkgChangeDetail>().eq(BkgChangeDetail::getChangeId, r.getId()))
                .stream()
                .map(d -> new BookingChangeDtos.ChangeDetailVO(
                        d.getId(), d.getSegmentId(), d.getFieldName(), d.getOldValue(), d.getNewValue()))
                .toList();
        return new BookingChangeDtos.ChangeRequestVO(
                r.getId(), r.getChangeNo(), r.getResId(), r.getSegmentId(),
                r.getOwnParticipantCode(), r.getChangeType(), r.getChangeSource(),
                r.getChangeReason(), r.getChangeReply(), r.getStatus(), r.getApprovalAttempt(),
                r.getWorkflowStartStatus(), r.getProcessInstanceId(), r.getExecuteSuccess(),
                r.getExecuteRemark(), r.getCreateTime(), details);
    }

    private boolean sameDecimal(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.compareTo(b) == 0;
    }

    private boolean sameTrim(String a, String b) {
        String na = a == null ? "" : a.trim();
        String nb = b == null ? "" : b.trim();
        return na.equals(nb);
    }

    private String fmt3(BigDecimal v) {
        return v != null ? v.setScale(3, RoundingMode.HALF_UP).toPlainString() : null;
    }

    private String str(Object o) {
        return o != null ? String.valueOf(o) : null;
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }
}
