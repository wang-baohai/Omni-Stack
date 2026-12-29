package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcProduct;
import com.omni.pricing.service.PrcProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 货运在线产品管理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/products")
@RequiredArgsConstructor
public class ProductController {

    private final PrcProductService productService;

    /** 查询产品列表 */
    @PreAuthorize("hasAuthority('pricing:tariff:list')")
    @GetMapping
    public R<List<PrcProduct>> list(@RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) String status) {
        return R.ok(productService.listProducts(keyword, status));
    }

    /** 新增产品 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "货运产品管理", operType = OperType.CREATE, entityClass = PrcProduct.class, idExpr = "#result.data.id")
    @PostMapping
    public R<PrcProduct> create(@Valid @RequestBody PricingDtos.ProductSaveRequest request) {
        return R.ok(productService.saveProduct(null, request));
    }

    /** 更新产品 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "货运产品管理", operType = OperType.UPDATE, entityClass = PrcProduct.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<PrcProduct> update(@PathVariable @Positive Long id,
                                @Valid @RequestBody PricingDtos.ProductSaveRequest request) {
        return R.ok(productService.saveProduct(id, request));
    }

    /** 删除产品 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "货运产品管理", operType = OperType.DELETE, entityClass = PrcProduct.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        productService.deleteProduct(id);
        return R.ok();
    }
}
