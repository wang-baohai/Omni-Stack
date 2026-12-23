package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.finance.dto.PartnerFinanceDtos;
import com.omni.finance.entity.FinPartnerFxRate;
import com.omni.finance.service.PartnerExchangeRateService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客商自定义汇率控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance/partner-fx-rates")
@RequiredArgsConstructor
public class PartnerFxRateController {

    private final PartnerExchangeRateService partnerExchangeRateService;

    /** 查询客商自定义汇率。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:partner-fx:list')")
    public R<List<PartnerFinanceDtos.FxRateVO>> list(
            @RequestParam(required = false) Long partnerId,
            @RequestParam(required = false) String legalEntityCode) {
        return R.ok(partnerExchangeRateService.list(partnerId, legalEntityCode));
    }

    /** 新建客商自定义汇率。 */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:partner-fx:manage')")
    @OperLog(module = "财务-客商汇率", operType = OperType.CREATE,
            entityClass = FinPartnerFxRate.class, idExpr = "#result.data.id")
    public R<PartnerFinanceDtos.FxRateVO> create(@Valid @RequestBody PartnerFinanceDtos.FxRateRequest request) {
        return R.ok(partnerExchangeRateService.create(request));
    }

    /** 更新客商自定义汇率。 */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('finance:partner-fx:manage')")
    @OperLog(module = "财务-客商汇率", operType = OperType.UPDATE,
            entityClass = FinPartnerFxRate.class, idExpr = "#id")
    public R<PartnerFinanceDtos.FxRateVO> update(@PathVariable @Positive Long id,
                                                  @Valid @RequestBody PartnerFinanceDtos.FxRateRequest request) {
        return R.ok(partnerExchangeRateService.update(id, request));
    }

    /** 批量导入客商自定义汇率。 */
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('finance:partner-fx:import')")
    @OperLog(module = "财务-客商汇率", operType = OperType.IMPORT,
            recordSnapshot = false)
    public R<PartnerFinanceDtos.FxRateImportResultVO> importRates(
            @Valid @RequestBody PartnerFinanceDtos.FxRateImportRequest request) {
        return R.ok(partnerExchangeRateService.importRates(request));
    }
}
