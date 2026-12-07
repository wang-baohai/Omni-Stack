package com.omni.hr.controller;

import com.omni.common.core.result.R;
import com.omni.hr.service.ModuleInfoService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hr模块信息接口，仅作为接入验证入口。
 *
 * <p>由 @omni-stack/cli 0.6.1 生成，模板版本 1.5.1。</p>
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
public class ModuleInfoController {

    private final ModuleInfoService moduleInfoService;

    /**
     * 查询模块接入状态。
     *
     * @return 模块状态
     */
    @GetMapping("/status")
    @PreAuthorize("hasAuthority('hr:read')")
    public R<Map<String, String>> status() {
        return R.ok(moduleInfoService.getModuleInfo());
    }
}
