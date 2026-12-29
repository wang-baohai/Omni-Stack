package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltCodeShareConfig;
import com.omni.flight.service.FlightCodeShareService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 代码共享航班航段配置控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/code-shares")
@RequiredArgsConstructor
public class FlightCodeShareController {

    private final FlightCodeShareService codeShareService;

    /** 分页查询代码共享配置 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping
    public R<PageResult<FltCodeShareConfig>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String carrierFlightNo,
            @RequestParam(required = false) String status) {
        return R.ok(codeShareService.pageConfigs(pageNum, pageSize, carrierFlightNo, status));
    }

    /** 新增代码共享配置 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "代码共享配置", operType = OperType.CREATE, entityClass = FltCodeShareConfig.class, idExpr = "#result.data.id")
    @PostMapping
    public R<FltCodeShareConfig> create(@Valid @RequestBody FlightSsotDtos.CodeShareSaveRequest request) {
        return R.ok(codeShareService.saveConfig(null, request));
    }

    /** 更新代码共享配置 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "代码共享配置", operType = OperType.UPDATE, entityClass = FltCodeShareConfig.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<FltCodeShareConfig> update(@PathVariable @Positive Long id,
                                        @Valid @RequestBody FlightSsotDtos.CodeShareSaveRequest request) {
        return R.ok(codeShareService.saveConfig(id, request));
    }

    /** 启停代码共享配置 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "代码共享配置", operType = OperType.UPDATE, entityClass = FltCodeShareConfig.class, idExpr = "#id")
    @PostMapping("/{id}/toggle")
    public R<FltCodeShareConfig> toggle(@PathVariable @Positive Long id, @RequestParam boolean enabled) {
        return R.ok(codeShareService.toggleStatus(id, enabled));
    }

    /** 删除代码共享配置 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "代码共享配置", operType = OperType.DELETE, entityClass = FltCodeShareConfig.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        codeShareService.deleteConfig(id);
        return R.ok();
    }
}
