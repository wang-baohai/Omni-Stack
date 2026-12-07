package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.finance.dto.AccountDtos;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.service.AccountService;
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
 * 会计科目参照数据治理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    /** 查询会计科目列表。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:account:list')")
    public R<List<AccountDtos.AccountView>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String accountType) {
        return R.ok(accountService.listAccounts(keyword, accountType));
    }

    /** 新建会计科目。 */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:account:manage')")
    @OperLog(module = "财务-会计科目", operType = OperType.CREATE, entityClass = FinAccount.class)
    public R<AccountDtos.AccountView> create(
            @Valid @RequestBody AccountDtos.CreateAccountRequest request) {
        return R.ok(accountService.createAccount(request));
    }

    /** 切换会计科目启停状态。 */
    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('finance:account:manage')")
    @OperLog(module = "财务-会计科目", operType = OperType.UPDATE, entityClass = FinAccount.class, idExpr = "#id")
    public R<AccountDtos.AccountView> updateStatus(
            @PathVariable @Positive Long id,
            @Valid @RequestBody AccountDtos.UpdateStatusRequest request) {
        return R.ok(accountService.updateStatus(id, request));
    }
}
