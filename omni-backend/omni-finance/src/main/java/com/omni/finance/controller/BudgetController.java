package com.omni.finance.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.BudgetDtos;
import com.omni.finance.service.BudgetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 预算控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/finance/budgets")
@RequiredArgsConstructor
public class BudgetController {

    private final BudgetService budgetService;

    /**
     * 创建或更新预算。
     *
     * @param command 预算命令
     * @return 预算视图
     */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:closing:execute')")
    public R<BudgetDtos.BudgetView> save(@Valid @RequestBody BudgetDtos.BudgetCmd command) {
        return R.ok(budgetService.save(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 查询期间预算。
     *
     * @param periodCode 期间
     * @return 预算列表
     */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<List<BudgetDtos.BudgetView>> list(@RequestParam String periodCode) {
        return R.ok(budgetService.list(
                ServiceIdentityContext.requireTenantId(), periodCode));
    }
}
