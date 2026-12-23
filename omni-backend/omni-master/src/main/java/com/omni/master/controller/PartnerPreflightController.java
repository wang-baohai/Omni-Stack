package com.omni.master.controller;

import com.omni.common.core.partner.EnterpriseProfile;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.service.PartnerPreflightService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客商建档预判重与工商核验控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partners")
@RequiredArgsConstructor
public class PartnerPreflightController {

    private final PartnerPreflightService partnerPreflightService;

    /**
     * 企业工商信息联想。
     *
     * @param keyword 企业名称关键词
     * @return 企业档案候选
     */
    @GetMapping("/enterprise-suggest")
    @PreAuthorize("hasAuthority('master:partner:preflight')")
    public R<List<EnterpriseProfile>> enterpriseSuggest(
            @RequestParam @NotBlank @Size(max = 100) String keyword) {
        return R.ok(partnerPreflightService.suggest(keyword));
    }

    /**
     * 按统一社会信用代码核验企业工商信息。
     *
     * @param creditCode 统一社会信用代码
     * @return 企业档案
     */
    @GetMapping("/verify")
    @PreAuthorize("hasAuthority('master:partner:preflight')")
    public R<EnterpriseProfile> verify(
            @RequestParam @NotBlank @Size(max = 64) String creditCode) {
        return R.ok(partnerPreflightService.verify(creditCode));
    }

    /**
     * 建档前跨库预判重。
     *
     * @param request 预判重请求
     * @return 预判重结果
     */
    @PostMapping("/preflight-duplicate")
    @PreAuthorize("hasAuthority('master:partner:preflight')")
    public R<MasterViews.PartnerPreflightResultVO> preflightDuplicate(
            @Valid @RequestBody MasterRequests.PartnerPreflightRequest request) {
        return R.ok(partnerPreflightService.preflightDuplicate(request));
    }
}
