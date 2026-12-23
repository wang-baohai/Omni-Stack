package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartnerChangeRequest;
import com.omni.master.metrics.MasterPartnerMetrics;
import com.omni.master.service.PartnerGovernanceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客商变更审批控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partner-changes")
@RequiredArgsConstructor
public class PartnerGovernanceController {

    private final PartnerGovernanceService governanceService;
    private final MasterPartnerMetrics metrics;

    /**
     * 提交客商变更（敏感字段或准入触发审批，否则直接生效）。
     *
     * @param partnerId 伙伴 ID
     * @param request   变更请求
     * @return 提交结果
     */
    @ServiceDataScope(permissionCode = "master:partner:change:submit")
    @PostMapping("/partners/{partnerId}")
    @PreAuthorize("hasAuthority('master:partner:change:submit')")
    @OperLog(module = "主数据-客商变更", operType = OperType.CREATE,
            entityClass = MdPartnerChangeRequest.class,
            idExpr = "#result.data.changeRequest != null ? #result.data.changeRequest.id : null")
    public R<MasterViews.PartnerChangeSubmitVO> submit(@PathVariable @Positive Long partnerId,
                                                        @Valid @RequestBody MasterRequests.PartnerChangeSubmitRequest request) {
        MasterViews.PartnerChangeSubmitVO result = governanceService.submitChange(partnerId, request);
        metrics.change(result.getAction() != null && result.getAction().contains("APPROVAL")
                ? "APPROVAL" : "DIRECT", "SUBMITTED");
        return R.ok(result);
    }

    /** 查询变更单列表。 */
    @ServiceDataScope(permissionCode = "master:partner:list")
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<List<MasterViews.PartnerChangeRequestVO>> list(@RequestParam(required = false) Long partnerId) {
        return R.ok(governanceService.listRequests(partnerId));
    }

    /** 查询变更单详情。 */
    @ServiceDataScope(permissionCode = "master:partner:list")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<MasterViews.PartnerChangeRequestVO> get(@PathVariable @Positive Long id) {
        return R.ok(governanceService.getRequest(id));
    }

    /**
     * 财务审阶段补录财务核算码、付款条件与客商类型。
     *
     * @param id      变更单 ID
     * @param request 补录请求
     * @return 更新后的变更单
     */
    @ServiceDataScope(permissionCode = "master:partner:finance-approve")
    @PutMapping("/{id}/finance-supplement")
    @PreAuthorize("hasAuthority('master:partner:finance-approve')")
    @OperLog(module = "主数据-客商变更", operType = OperType.UPDATE,
            entityClass = MdPartnerChangeRequest.class, idExpr = "#id")
    public R<MasterViews.PartnerChangeRequestVO> financeSupplement(
            @PathVariable @Positive Long id,
            @Valid @RequestBody MasterRequests.PartnerFinanceSupplementRequest request) {
        MasterViews.PartnerChangeRequestVO result = governanceService.financeSupplement(id, request);
        return R.ok(result);
    }

    /**
     * 撤回/取消待审批或草稿态变更单。
     *
     * @param id     变更单 ID
     * @param reason 撤回原因
     * @return 更新后的变更单
     */
    @ServiceDataScope(permissionCode = "master:partner:change:submit")
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('master:partner:change:submit')")
    @OperLog(module = "主数据-客商变更", operType = OperType.UPDATE,
            entityClass = MdPartnerChangeRequest.class, idExpr = "#id")
    public R<MasterViews.PartnerChangeRequestVO> cancel(
            @PathVariable @Positive Long id,
            @RequestParam(required = false) String reason) {
        MasterViews.PartnerChangeRequestVO result = governanceService.cancel(id, reason);
        metrics.change("APPROVAL", "CANCELLED");
        return R.ok(result);
    }

    /**
     * 查询客商字段级变更审计日志（敏感字段按 master:pii:view 脱敏）。
     *
     * @param partnerId 伙伴 ID
     * @return 变更日志列表
     */
    @GetMapping("/partners/{partnerId}/change-logs")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<List<MasterViews.PartnerChangeLogVO>> listChangeLogs(@PathVariable @Positive Long partnerId) {
        return R.ok(governanceService.listChangeLogs(partnerId));
    }
}
