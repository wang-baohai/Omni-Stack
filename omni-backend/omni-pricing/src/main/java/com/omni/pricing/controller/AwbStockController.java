package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAwbStockRange;
import com.omni.pricing.service.AwbStockService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 112 运单票证池号段管理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/awb-stocks")
@RequiredArgsConstructor
public class AwbStockController {

    private final AwbStockService awbStockService;

    /** 分页查询票证号段列表 */
    @PreAuthorize("hasAuthority('pricing:awb:list')")
    @GetMapping
    public R<PageResult<PrcAwbStockRange>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String agentSixCode,
            @RequestParam(required = false) String di,
            @RequestParam(required = false) String status) {
        return R.ok(awbStockService.pageRanges(pageNum, pageSize, agentSixCode, di, status));
    }

    /** 新增票证号段 */
    @PreAuthorize("hasAuthority('pricing:awb:write')")
    @OperLog(module = "112票证号段管理", operType = OperType.CREATE, entityClass = PrcAwbStockRange.class, idExpr = "#result.data.id")
    @PostMapping
    public R<PrcAwbStockRange> create(@Valid @RequestBody PricingDtos.AwbStockRangeSaveRequest request) {
        return R.ok(awbStockService.saveRange(null, request));
    }

    /** 更新票证号段 */
    @PreAuthorize("hasAuthority('pricing:awb:write')")
    @OperLog(module = "112票证号段管理", operType = OperType.UPDATE, entityClass = PrcAwbStockRange.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<PrcAwbStockRange> update(@PathVariable @Positive Long id,
                                      @Valid @RequestBody PricingDtos.AwbStockRangeSaveRequest request) {
        return R.ok(awbStockService.saveRange(id, request));
    }

    /** 删除票证号段 */
    @PreAuthorize("hasAuthority('pricing:awb:write')")
    @OperLog(module = "112票证号段管理", operType = OperType.DELETE, entityClass = PrcAwbStockRange.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        awbStockService.deleteRange(id);
        return R.ok();
    }

    /** 在线验证运单号 Mod7 与号段归属 */
    @PreAuthorize("hasAuthority('pricing:awb:list')")
    @PostMapping("/validate")
    public R<PricingDtos.AwbValidateResult> validate(@Valid @RequestBody PricingDtos.AwbValidateRequest request) {
        return R.ok(awbStockService.validateAwb(request));
    }
}
