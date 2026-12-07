package com.omni.hr.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.hr.dto.PayrollInputDtos;
import com.omni.hr.service.PayrollInputService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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

/** HR 工资交接输入的受权审阅入口。 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/hr/payroll-inputs")
public class PayrollInputController {
    private final PayrollInputService inputs;

    /** 查看待核对的考勤及已审批休假汇总。 */
    @GetMapping("/preview")
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<PayrollInputDtos.Summary> preview(@RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String period) {
        return R.ok(inputs.preview(legalEntityCode, period));
    }

    /** 从 HR 批准的原预览封存工资输入批次。 */
    @PostMapping
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<PayrollInputDtos.Batch> freeze(@Valid @RequestBody PayrollInputDtos.Freeze command) {
        return R.ok(inputs.freeze(command));
    }

    /** 查询同法人同期间的受权批次。 */
    @GetMapping
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<List<PayrollInputDtos.Batch>> batches(@RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String period) {
        return R.ok(inputs.batches(legalEntityCode, period));
    }
}
