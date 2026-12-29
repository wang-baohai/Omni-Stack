package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.WorkflowInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgPresetSpSwitch;
import com.omni.booking.entity.BkgPresetSpSwitchDetail;
import com.omni.booking.mapper.BkgPresetSpSwitchDetailMapper;
import com.omni.booking.mapper.BkgPresetSpSwitchMapper;
import com.omni.booking.service.PresetSpSwitchService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 预设销售开关与审批服务实现。
 * <p>
 * 规则：航班级（{@code flightNo != null}）优先于航段级；同级按 {@code approvedTime} 倒序取最新；
 * 最终明细按 {@code salesPolicyCode} 去重。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PresetSpSwitchServiceImpl implements PresetSpSwitchService {

    public static final String WORKFLOW_CATEGORY = "SPACE_PRESET_SWITCH";

    private final BkgPresetSpSwitchMapper switchMapper;
    private final BkgPresetSpSwitchDetailMapper detailMapper;
    private final WorkflowInternalClient workflowInternalClient;

    /** {@inheritDoc} */
    @Override
    public List<BookingSpaceDtos.PresetSpSwitchVO> listPresets(String depAirportCode, String status) {
        LambdaQueryWrapper<BkgPresetSpSwitch> wrapper = new LambdaQueryWrapper<BkgPresetSpSwitch>()
                .orderByDesc(BkgPresetSpSwitch::getCreateTime);
        if (StringUtils.hasText(depAirportCode)) {
            wrapper.eq(BkgPresetSpSwitch::getDepAirportCode, upper(depAirportCode));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(BkgPresetSpSwitch::getStatus, upper(status));
        }
        return switchMapper.selectList(wrapper).stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingSpaceDtos.PresetSpSwitchVO savePreset(Long id, BookingSpaceDtos.PresetSpSwitchSaveRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BkgPresetSpSwitch header;
        if (id != null) {
            header = switchMapper.selectById(id);
            if (header == null) {
                throw new BusinessException(404, "预设销售开关不存在");
            }
            if ("APPROVING".equals(header.getStatus())) {
                throw new BusinessException(409, "审批中的预设开关禁止修改");
            }
        } else {
            header = new BkgPresetSpSwitch();
            header.setTenantId(tenantId);
            header.setSwitchNo("PSW-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
            header.setStatus("DRAFT");
            header.setApprovalAttempt(0);
        }
        header.setDepAirportCode(upper(req.getDepAirportCode()));
        header.setArrAirportCode(StringUtils.hasText(req.getArrAirportCode()) ? upper(req.getArrAirportCode()) : null);
        header.setCarrierCodes(upper(req.getCarrierCodes()));
        header.setFlightNo(StringUtils.hasText(req.getFlightNo()) ? req.getFlightNo().trim() : null);
        header.setWeekdays(StringUtils.hasText(req.getWeekdays()) ? req.getWeekdays().trim() : "1,2,3,4,5,6,7");
        header.setEffectiveDate(req.getEffectiveDate());
        header.setExpireDate(req.getExpireDate());
        header.setApplyType(StringUtils.hasText(req.getApplyType()) ? upper(req.getApplyType()) : "112");
        header.setDi(StringUtils.hasText(req.getDi()) ? upper(req.getDi()) : "D");

        if (id != null) {
            switchMapper.updateById(header);
            detailMapper.delete(new LambdaQueryWrapper<BkgPresetSpSwitchDetail>()
                    .eq(BkgPresetSpSwitchDetail::getPresetSwitchId, header.getId()));
        } else {
            switchMapper.insert(header);
        }

        for (BookingSpaceDtos.PresetSpSwitchDetailItem item : req.getDetails()) {
            BkgPresetSpSwitchDetail detail = new BkgPresetSpSwitchDetail();
            detail.setTenantId(tenantId);
            detail.setPresetSwitchId(header.getId());
            detail.setSalesPolicyCode(upper(item.getSalesPolicyCode()));
            detail.setSaleStatus(StringUtils.hasText(item.getSaleStatus()) ? upper(item.getSaleStatus()) : "OPEN");
            detail.setSaleStartHours(item.getSaleStartHours());
            detail.setBookingBeginDays(item.getBookingBeginDays());
            detailMapper.insert(detail);
        }
        return toVO(header);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePreset(Long id) {
        BkgPresetSpSwitch header = switchMapper.selectById(id);
        if (header == null) {
            throw new BusinessException(404, "预设销售开关不存在");
        }
        if ("APPROVING".equals(header.getStatus())) {
            throw new BusinessException(409, "审批中的预设开关禁止删除");
        }
        detailMapper.delete(new LambdaQueryWrapper<BkgPresetSpSwitchDetail>()
                .eq(BkgPresetSpSwitchDetail::getPresetSwitchId, id));
        switchMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingSpaceDtos.PresetSpSwitchVO submitApproval(Long id) {
        BkgPresetSpSwitch header = switchMapper.selectById(id);
        if (header == null) {
            throw new BusinessException(404, "预设销售开关不存在");
        }
        if ("APPROVING".equals(header.getStatus())) {
            throw new BusinessException(409, "预设开关已在审批中");
        }
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        int nextAttempt = (header.getApprovalAttempt() != null ? header.getApprovalAttempt() : 0) + 1;
        String requestId = "preset-" + header.getId() + "-v" + nextAttempt;
        String businessKey = "SPACE_PRESET:" + header.getId();

        header.setApprovalAttempt(nextAttempt);
        header.setWorkflowRequestId(requestId);
        header.setWorkflowBusinessKey(businessKey);
        header.setWorkflowStartStatus("PENDING");
        header.setStatus("APPROVING");
        switchMapper.updateById(header);

        try {
            R<InternalServiceContracts.WorkflowModelVersionDTO> modelResp =
                    workflowInternalClient.getCurrentPublishedModelVersion(tenantId, WORKFLOW_CATEGORY);
            if (modelResp == null || modelResp.getCode() != 200 || modelResp.getData() == null) {
                // 未发布流程模型时标记启动失败，支持运维重试或直接发布模型后重提
                header.setWorkflowStartStatus("FAILED");
                switchMapper.updateById(header);
                throw new BusinessException(409, "工作流模型未发布: " + WORKFLOW_CATEGORY);
            }
            Long modelVersionId = modelResp.getData().getId();
            header.setWorkflowModelVersionId(modelVersionId);

            InternalServiceContracts.WorkflowStartRequest startReq = new InternalServiceContracts.WorkflowStartRequest();
            startReq.setRequestId(requestId);
            startReq.setTenantId(tenantId);
            startReq.setModelVersionId(modelVersionId);
            startReq.setBusinessType(WORKFLOW_CATEGORY);
            startReq.setBusinessKey(businessKey);
            startReq.setStartUserId(identity.userId());
            startReq.setStartUserName(identity.username());
            startReq.setTitle("舱位预设销售开关审批: " + header.getSwitchNo());
            startReq.setVariables(Map.of(
                    "presetSwitchId", header.getId(),
                    "depAirportCode", header.getDepAirportCode(),
                    "applyType", header.getApplyType()));

            R<InternalServiceContracts.WorkflowStartResponse> startResp = workflowInternalClient.start(tenantId, startReq);
            if (startResp == null || startResp.getCode() != 200 || startResp.getData() == null) {
                header.setWorkflowStartStatus("FAILED");
                switchMapper.updateById(header);
                throw new BusinessException(502, "工作流启动失败");
            }
            header.setWorkflowStartStatus("STARTED");
            header.setProcessInstanceId(startResp.getData().getProcessInstanceId());
            switchMapper.updateById(header);
            return toVO(header);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            header.setWorkflowStartStatus("FAILED");
            switchMapper.updateById(header);
            log.error("启动预设开关审批流异常: presetId={}, err={}", id, ex.getMessage(), ex);
            throw new BusinessException(502, "调用工作流服务异常: " + ex.getMessage());
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleWorkflowCompleted(Long presetId, String result) {
        BkgPresetSpSwitch header = switchMapper.selectById(presetId);
        if (header == null) {
            log.warn("预设开关审批回调未找到记录: presetId={}", presetId);
            return;
        }
        if ("APPROVED".equalsIgnoreCase(result)) {
            header.setStatus("APPROVED");
            header.setApprovedTime(LocalDateTime.now());
        } else {
            header.setStatus("REJECTED");
        }
        switchMapper.updateById(header);
    }

    /** {@inheritDoc} */
    @Override
    public List<BkgPresetSpSwitchDetail> findLatestApprovedDetails(String carrierCode, String flightNo,
                                                                   LocalDate flightDate, String depAirportCode,
                                                                   String arrAirportCode, String applyType) {
        String normCarrier = upper(carrierCode);
        String normDep = upper(depAirportCode);
        String normArr = upper(arrAirportCode);
        String normApply = upper(applyType);
        String weekDay = String.valueOf(flightDate.getDayOfWeek().getValue());

        List<BkgPresetSpSwitch> approved = switchMapper.selectList(new LambdaQueryWrapper<BkgPresetSpSwitch>()
                .eq(BkgPresetSpSwitch::getDepAirportCode, normDep)
                .eq(BkgPresetSpSwitch::getApplyType, normApply)
                .eq(BkgPresetSpSwitch::getStatus, "APPROVED")
                .le(BkgPresetSpSwitch::getEffectiveDate, flightDate)
                .and(w -> w.isNull(BkgPresetSpSwitch::getExpireDate).or().ge(BkgPresetSpSwitch::getExpireDate, flightDate)));

        List<BkgPresetSpSwitch> matched = approved.stream()
                .filter(p -> !StringUtils.hasText(p.getArrAirportCode()) || normArr.equalsIgnoreCase(p.getArrAirportCode()))
                .filter(p -> csvContains(p.getCarrierCodes(), normCarrier))
                .filter(p -> csvContains(p.getWeekdays(), weekDay))
                .filter(p -> !StringUtils.hasText(p.getFlightNo()) || flightNo.trim().equalsIgnoreCase(p.getFlightNo().trim()))
                .sorted(Comparator
                        // 航班级（flightNo 非空）优先于航段级（flightNo 为空）
                        .comparing((BkgPresetSpSwitch p) -> StringUtils.hasText(p.getFlightNo()) ? 0 : 1)
                        // 同级按审批时间倒序取最新
                        .thenComparing(BkgPresetSpSwitch::getApprovedTime,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(BkgPresetSpSwitch::getId, Comparator.reverseOrder()))
                .toList();

        if (matched.isEmpty()) {
            return List.of();
        }

        // 按销售政策去重（高优先级配置覆盖低优先级）
        Map<String, BkgPresetSpSwitchDetail> deduplicated = new LinkedHashMap<>();
        for (BkgPresetSpSwitch preset : matched) {
            List<BkgPresetSpSwitchDetail> details = detailMapper.selectList(
                    new LambdaQueryWrapper<BkgPresetSpSwitchDetail>()
                            .eq(BkgPresetSpSwitchDetail::getPresetSwitchId, preset.getId()));
            for (BkgPresetSpSwitchDetail d : details) {
                deduplicated.putIfAbsent(upper(d.getSalesPolicyCode()), d);
            }
        }
        return List.copyOf(deduplicated.values());
    }

    private BookingSpaceDtos.PresetSpSwitchVO toVO(BkgPresetSpSwitch h) {
        List<BookingSpaceDtos.PresetSpSwitchDetailVO> details = detailMapper.selectList(
                        new LambdaQueryWrapper<BkgPresetSpSwitchDetail>()
                                .eq(BkgPresetSpSwitchDetail::getPresetSwitchId, h.getId()))
                .stream()
                .map(d -> new BookingSpaceDtos.PresetSpSwitchDetailVO(
                        d.getId(), d.getSalesPolicyCode(), d.getSaleStatus(),
                        d.getSaleStartHours(), d.getBookingBeginDays()))
                .toList();
        return new BookingSpaceDtos.PresetSpSwitchVO(
                h.getId(), h.getSwitchNo(), h.getDepAirportCode(), h.getArrAirportCode(),
                h.getCarrierCodes(), h.getFlightNo(), h.getWeekdays(),
                h.getEffectiveDate(), h.getExpireDate(), h.getApplyType(), h.getDi(),
                h.getStatus(), h.getProcessInstanceId(), h.getApprovedTime(), details);
    }

    private boolean csvContains(String csv, String target) {
        if (!StringUtils.hasText(csv)) {
            return false;
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .anyMatch(s -> s.equalsIgnoreCase(target));
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
