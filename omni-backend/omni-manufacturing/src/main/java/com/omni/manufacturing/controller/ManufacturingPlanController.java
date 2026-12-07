package com.omni.manufacturing.controller;

import com.omni.common.core.result.R;
import com.omni.manufacturing.dto.ManufacturingDtos;
import com.omni.manufacturing.service.ManufacturingPlanService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 物料计划控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/manufacturing/plans")
@RequiredArgsConstructor
public class ManufacturingPlanController {

    private final ManufacturingPlanService planService;

    /**
     * 查询计划。
     *
     * @return 计划列表
     */
    @GetMapping
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<List<ManufacturingDtos.PlanView>> plans() {
        return R.ok(planService.plans());
    }

    /**
     * 运行物料计划。
     *
     * @param request 计划请求
     * @return 计划视图
     */
    @PostMapping
    @PreAuthorize("hasAuthority('manufacturing:plan:create')")
    public R<ManufacturingDtos.PlanView> run(
            @Valid @RequestBody ManufacturingDtos.PlanRunRequest request) {
        return R.ok(planService.run(request));
    }

    /**
     * 确认计划建议。
     *
     * @param id 计划 ID
     * @param request 确认请求
     * @return 计划视图
     */
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('manufacturing:plan:create')")
    public R<ManufacturingDtos.PlanView> confirm(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManufacturingDtos.PlanConfirmRequest request) {
        return R.ok(planService.confirm(id, request));
    }
}
