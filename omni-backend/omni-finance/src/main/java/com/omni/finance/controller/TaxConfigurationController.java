package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.finance.dto.TaxConfigurationDtos;
import com.omni.finance.service.TaxConfigurationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 财务工作台受控登记已批准的外部税务配置。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/finance/tax/configurations")
public class TaxConfigurationController {
    private final TaxConfigurationService configurations;

    /** 查询当前账簿已发布版本。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:tax:read')")
    public R<List<TaxConfigurationDtos.View>> versions() {
        return R.ok(configurations.versions());
    }

    /** 依据审核凭据发布一个外部配置版本。 */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:tax:configure')")
    @OperLog(module = "税务配置", operType = OperType.IMPORT, recordParams = false, recordSnapshot = false)
    public R<TaxConfigurationDtos.View> publish(@Valid @RequestBody TaxConfigurationDtos.Publish command) {
        return R.ok(configurations.publish(command));
    }
}
