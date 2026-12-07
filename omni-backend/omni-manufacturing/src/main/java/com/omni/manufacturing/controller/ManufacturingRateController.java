package com.omni.manufacturing.controller;

import com.omni.common.core.result.R;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos;
import com.omni.manufacturing.service.ManufacturingExecutionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 工作中心费率控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/manufacturing/work-center-rates")
@RequiredArgsConstructor
public class ManufacturingRateController {

    private final ManufacturingExecutionService executionService;

    /**
     * 登记工作中心批准费率。
     *
     * @param request 费率请求
     * @return 费率视图
     */
    @PostMapping
    @PreAuthorize("hasAuthority('manufacturing:work-center:create')")
    public R<ManufacturingExecutionDtos.RateView> saveRate(
            @Valid @RequestBody ManufacturingExecutionDtos.RateRequest request) {
        return R.ok(executionService.saveRate(request));
    }

    /**
     * 查询工作中心费率。
     *
     * @param workCenterId 工作中心 ID，可空
     * @return 费率列表
     */
    @GetMapping
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<List<ManufacturingExecutionDtos.RateView>> rates(
            @RequestParam(required = false) Long workCenterId) {
        return R.ok(executionService.rates(workCenterId));
    }
}
