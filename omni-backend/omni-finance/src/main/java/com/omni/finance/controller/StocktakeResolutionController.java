package com.omni.finance.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.StocktakeResolutionDtos;
import com.omni.finance.service.StocktakeResolutionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** 财务工作台的盘点处置申请、原因规则及进度。 */
@Validated
@RestController
@RequestMapping("/api/finance/stocktake-pending/{pendingId}/resolution")
@RequiredArgsConstructor
public class StocktakeResolutionController {

    private final StocktakeResolutionService resolutions;

    /** 读取同账簿的在办处置及其首证、审批或次证。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:stocktake:list')")
    public R<StocktakeResolutionDtos.View> current(@PathVariable @Positive Long pendingId) {
        return R.ok(resolutions.current(ServiceIdentityContext.require(), pendingId));
    }

    /** 查看该记录在选定开放日期可使用的签核科目和原因。 */
    @GetMapping("/reasons")
    @PreAuthorize("hasAuthority('finance:stocktake:resolve')")
    public R<List<StocktakeResolutionDtos.Reason>> reasons(@PathVariable @Positive Long pendingId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate postingDate) {
        return R.ok(resolutions.reasons(ServiceIdentityContext.require(), pendingId, postingDate));
    }

    /** 冻结处置申请，并按原动作幂等启动固定审批。 */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:stocktake:resolve')")
    public R<StocktakeResolutionDtos.View> submit(@PathVariable @Positive Long pendingId,
            @Valid @RequestBody StocktakeResolutionDtos.Submit request) {
        return R.ok(resolutions.submit(ServiceIdentityContext.require(), pendingId, request));
    }

    /** 按原申请恢复启动或已审批的过账。 */
    @PostMapping("/{actionId}/retry")
    @PreAuthorize("hasAuthority('finance:stocktake:resolve')")
    public R<StocktakeResolutionDtos.View> retry(@PathVariable @Positive Long pendingId,
            @PathVariable @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}") String actionId) {
        return R.ok(resolutions.retry(ServiceIdentityContext.require(), pendingId, actionId));
    }
}
