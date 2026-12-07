package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.finance.dto.TaxPostingRuleDtos;
import com.omni.finance.service.TaxPostingRuleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 当前账簿的票据过账规则。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/finance/tax/posting-rules")
public class TaxPostingRuleController {
    private final TaxPostingRuleService rules;

    /** 查看已发布的会计规则及生效时间。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:tax:read')")
    public R<List<TaxPostingRuleDtos.View>> list() {
        return R.ok(rules.list());
    }

    /** 发布已经批准的票据会计规则。 */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:tax:configure')")
    @OperLog(module = "票据会计规则", operType = OperType.CREATE, recordParams = false, recordSnapshot = false)
    public R<TaxPostingRuleDtos.View> publish(@Valid @RequestBody TaxPostingRuleDtos.Publish command) {
        return R.ok(rules.publish(command));
    }
}
