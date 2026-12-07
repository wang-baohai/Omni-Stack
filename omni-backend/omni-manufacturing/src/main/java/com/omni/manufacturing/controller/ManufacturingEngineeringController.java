package com.omni.manufacturing.controller;

import com.omni.common.core.result.R;
import com.omni.manufacturing.dto.ManufacturingDtos;
import com.omni.manufacturing.service.ManufacturingEngineeringService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 制造工程数据控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/manufacturing")
@RequiredArgsConstructor
public class ManufacturingEngineeringController {

    private final ManufacturingEngineeringService engineeringService;

    /**
     * 查询工作中心。
     *
     * @return 工作中心列表
     */
    @GetMapping("/work-centers")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<List<ManufacturingDtos.WorkCenterView>> workCenters() {
        return R.ok(engineeringService.workCenters());
    }

    /**
     * 创建工作中心。
     *
     * @param request 创建请求
     * @return 工作中心视图
     */
    @PostMapping("/work-centers")
    @PreAuthorize("hasAuthority('manufacturing:work-center:create')")
    public R<ManufacturingDtos.WorkCenterView> createWorkCenter(
            @Valid @RequestBody ManufacturingDtos.WorkCenterCreateRequest request) {
        return R.ok(engineeringService.createWorkCenter(request));
    }

    /**
     * 查询 BOM 列表。
     *
     * @return BOM 列表
     */
    @GetMapping("/boms")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<List<ManufacturingDtos.BomView>> boms() {
        return R.ok(engineeringService.boms());
    }

    /**
     * 查询 BOM 版本。
     *
     * @param id BOM ID
     * @return BOM 视图
     */
    @GetMapping("/boms/{id}")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<ManufacturingDtos.BomView> bom(@PathVariable @Positive Long id) {
        return R.ok(engineeringService.bom(id));
    }

    /**
     * 创建 BOM 草稿。
     *
     * @param request 创建请求
     * @return BOM 视图
     */
    @PostMapping("/boms")
    @PreAuthorize("hasAuthority('manufacturing:bom:create')")
    public R<ManufacturingDtos.BomView> createBom(
            @Valid @RequestBody ManufacturingDtos.BomCreateRequest request) {
        return R.ok(engineeringService.createBom(request));
    }

    /**
     * 发布 BOM。
     *
     * @param id BOM ID
     * @param request 发布请求
     * @return BOM 视图
     */
    @PostMapping("/boms/{id}/publish")
    @PreAuthorize("hasAuthority('manufacturing:bom:publish')")
    public R<ManufacturingDtos.BomView> publish(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManufacturingDtos.PublishRequest request) {
        return R.ok(engineeringService.publish(id, request));
    }

    /**
     * 按日期展开 BOM。
     *
     * @param productSkuId 产品 SKU
     * @param businessDate 业务日期
     * @param quantity 数量
     * @return 展开结果
     */
    @GetMapping("/boms/expand")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<ManufacturingDtos.ExpansionView> expand(
            @RequestParam @Positive Long productSkuId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate businessDate,
            @RequestParam(required = false) BigDecimal quantity) {
        return R.ok(engineeringService.expand(productSkuId, businessDate, quantity));
    }
}
