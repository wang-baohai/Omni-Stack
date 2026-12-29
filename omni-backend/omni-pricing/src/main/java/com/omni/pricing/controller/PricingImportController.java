package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingImportDtos;
import com.omni.pricing.service.PricingExcelImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 运价 .xlsx 模板下载、两阶段预检与幂等入库控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/import")
@RequiredArgsConstructor
public class PricingImportController {

    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final PricingExcelImportService importService;

    /** 下载 .xlsx 标准导入模板 */
    @PreAuthorize("hasAuthority('pricing:import:execute')")
    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate(@RequestParam String bizType) {
        byte[] bytes = importService.generateTemplate(bizType);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_MEDIA_TYPE);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("pricing-import-template-" + bizType.toLowerCase() + ".xlsx", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    /** 阶段一：上传 .xlsx 进行逐行预检 */
    @PreAuthorize("hasAuthority('pricing:import:execute')")
    @PostMapping("/preview")
    public R<PricingImportDtos.ImportPreviewResult> preview(
            @RequestParam String bizType,
            @RequestParam("file") MultipartFile file) throws IOException {
        return R.ok(importService.preview(bizType, file.getInputStream()));
    }

    /** 下载带错误批注列的 .xlsx 报告 */
    @PreAuthorize("hasAuthority('pricing:import:execute')")
    @GetMapping("/error-report/{previewToken}")
    public ResponseEntity<byte[]> downloadErrorReport(@PathVariable String previewToken) {
        byte[] bytes = importService.getErrorReport(previewToken);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_MEDIA_TYPE);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("import-errors-" + previewToken + ".xlsx", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    /** 阶段二：按预检令牌幂等落盘有效行 */
    @PreAuthorize("hasAuthority('pricing:import:execute')")
    @OperLog(module = "Excel批量导入", operType = OperType.CREATE)
    @PostMapping("/commit/{previewToken}")
    public R<PricingImportDtos.ImportCommitResult> commit(@PathVariable String previewToken) {
        return R.ok(importService.commit(previewToken));
    }
}
