package com.omni.finance.controller;

import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.StocktakeAccountingView;
import com.omni.finance.service.StocktakeAccountingService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Finance 盘点待处理子账查询。 */
@Validated
@RestController
@RequestMapping("/api/finance/stocktake-pending")
@RequiredArgsConstructor
public class StocktakeAccountingController {

    private final StocktakeAccountingService stocktakes;

    /** 按获批准账簿检索盘点待处理余额及首证。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:stocktake:list')")
    public R<PageResult<StocktakeAccountingView>> list(
            @RequestParam(defaultValue = "LEDGER-PILOT-01") @Size(max = 64) String ledgerCode,
            @RequestParam(required = false) @Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])") String periodCode,
            @RequestParam(required = false) @Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])") String throughPeriod,
            @RequestParam(required = false) @Size(max = 128) String sourceActionId,
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "20") @Positive @Max(100) int size) {
        return R.ok(stocktakes.page(ServiceIdentityContext.require(), ledgerCode, periodCode, throughPeriod,
                sourceActionId, page, size));
    }
}
