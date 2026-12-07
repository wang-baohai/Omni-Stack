package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdSku;
import com.omni.master.service.MasterDataService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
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

/**
 * SKU 与单位换算控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/skus")
@RequiredArgsConstructor
public class SkuController {

    private final MasterDataService masterDataService;

    /**
     * 分页查询 SKU。
     *
     * @param query 查询条件
     * @return SKU 分页
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('master:sku:list')")
    public R<PageResult<MasterViews.SkuVO>> list(@Valid MasterRequests.SkuQuery query) {
        return R.ok(masterDataService.pageSkus(query));
    }

    /**
     * 查询 SKU 详情。
     *
     * @param id SKU ID
     * @return SKU 详情
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('master:sku:list')")
    public R<MasterViews.SkuVO> get(@PathVariable @Positive Long id) {
        return R.ok(masterDataService.getSku(id));
    }

    /**
     * 新建 SKU。
     *
     * @param request 新建请求
     * @return SKU 详情
     */
    @PostMapping
    @PreAuthorize("hasAuthority('master:sku:create')")
    @OperLog(module = "主数据-SKU", operType = OperType.CREATE,
            entityClass = MdSku.class, idExpr = "#result.data.id")
    public R<MasterViews.SkuVO> create(@Valid @RequestBody MasterRequests.SkuCreateRequest request) {
        return R.ok(masterDataService.createSku(request));
    }

    /**
     * 修改 SKU。
     *
     * @param id      SKU ID
     * @param request 修改请求
     * @return SKU 详情
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('master:sku:update')")
    @OperLog(module = "主数据-SKU", operType = OperType.UPDATE,
            entityClass = MdSku.class, idExpr = "#id")
    public R<MasterViews.SkuVO> update(@PathVariable @Positive Long id,
                                       @Valid @RequestBody MasterRequests.SkuUpdateRequest request) {
        return R.ok(masterDataService.updateSku(id, request));
    }

    /**
     * 停用 SKU。
     *
     * @param id      SKU ID
     * @param version 乐观锁版本
     * @return SKU 详情
     */
    @PostMapping("/{id}/disable")
    @PreAuthorize("hasAuthority('master:sku:disable')")
    @OperLog(module = "主数据-SKU", operType = OperType.UPDATE,
            entityClass = MdSku.class, idExpr = "#id")
    public R<MasterViews.SkuVO> disable(@PathVariable @Positive Long id,
                                        @RequestParam @Min(0) Integer version) {
        return R.ok(masterDataService.disableSku(id, version));
    }

    /**
     * 新增单位换算。
     *
     * @param id      SKU ID
     * @param request 换算请求
     * @return SKU 详情
     */
    @PostMapping("/{id}/conversions")
    @PreAuthorize("hasAuthority('master:sku:conversion')")
    @OperLog(module = "主数据-SKU", operType = OperType.UPDATE,
            entityClass = MdSku.class, idExpr = "#id")
    public R<MasterViews.SkuVO> addConversion(
            @PathVariable @Positive Long id,
            @Valid @RequestBody MasterRequests.UnitConversionRequest request) {
        return R.ok(masterDataService.addConversion(id, request));
    }
}
