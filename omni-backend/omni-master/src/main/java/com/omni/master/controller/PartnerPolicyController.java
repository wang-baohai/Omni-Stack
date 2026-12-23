package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartnerPolicy;
import com.omni.master.service.PartnerPolicyService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客商治理策略控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partner-policies")
@RequiredArgsConstructor
public class PartnerPolicyController {

    private final PartnerPolicyService policyService;

    /** 查询租户客商治理策略。 */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('master:policy:list')")
    public R<List<MasterViews.PartnerPolicyVO>> list() {
        return R.ok(policyService.list());
    }

    /** 新建客商治理策略。 */
    @PostMapping
    @PreAuthorize("hasAuthority('master:policy:manage')")
    @OperLog(module = "主数据-客商策略", operType = OperType.CREATE,
            entityClass = MdPartnerPolicy.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerPolicyVO> create(@Valid @RequestBody MasterRequests.PartnerPolicyRequest request) {
        return R.ok(policyService.create(request));
    }

    /** 更新客商治理策略。 */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('master:policy:manage')")
    @OperLog(module = "主数据-客商策略", operType = OperType.UPDATE,
            entityClass = MdPartnerPolicy.class, idExpr = "#id")
    public R<MasterViews.PartnerPolicyVO> update(@PathVariable @Positive Long id,
                                                 @Valid @RequestBody MasterRequests.PartnerPolicyRequest request) {
        return R.ok(policyService.update(id, request));
    }
}
