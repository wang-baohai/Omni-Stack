package com.omni.finance.controller;

import com.omni.common.core.result.R;
import com.omni.finance.dto.OpeningCutoverDtos;
import com.omni.finance.service.OpeningCutoverService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 账簿期初切换登记、核对和启用。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/finance/opening/cutover")
public class OpeningCutoverController {

    private final OpeningCutoverService cutover;

    /** 当期无正常过账时登记批准的静默窗口。 */
    @PostMapping
    @PreAuthorize("hasAuthority('finance:opening:cutover')")
    public R<OpeningCutoverDtos.View> begin(@Valid @RequestBody OpeningCutoverDtos.BeginCmd command) {
        return R.ok(cutover.begin(command));
    }

    /** 读取状态和既有核对证据。 */
    @GetMapping("/{cutoverKey}")
    @PreAuthorize("hasAuthority('finance:opening:cutover')")
    public R<OpeningCutoverDtos.View> get(@PathVariable @NotBlank @Size(max = 128) String cutoverKey) {
        return R.ok(cutover.get(cutoverKey));
    }

    /** 复核当前回执和差异，保持过账冻结。 */
    @PostMapping("/{cutoverKey}/verify")
    @PreAuthorize("hasAuthority('finance:opening:cutover')")
    public R<OpeningCutoverDtos.View> verify(@PathVariable @NotBlank @Size(max = 128) String cutoverKey,
            @Valid @RequestBody OpeningCutoverDtos.Manifest manifest) {
        return R.ok(cutover.review(cutoverKey, manifest, false));
    }

    /** 再次核对各域后启用当前账簿并固化验收回执。 */
    @PostMapping("/{cutoverKey}/activate")
    @PreAuthorize("hasAuthority('finance:opening:cutover')")
    public R<OpeningCutoverDtos.View> activate(@PathVariable @NotBlank @Size(max = 128) String cutoverKey,
            @Valid @RequestBody OpeningCutoverDtos.Manifest manifest) {
        return R.ok(cutover.review(cutoverKey, manifest, true));
    }
}
