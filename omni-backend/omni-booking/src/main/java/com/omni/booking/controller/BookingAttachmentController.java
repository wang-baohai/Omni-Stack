package com.omni.booking.controller;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgAttachment;
import com.omni.booking.service.BookingFileStorageService;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 订舱附件（含 RFS 卡车确认书）上传、下载与预检控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/attachments")
@RequiredArgsConstructor
public class BookingAttachmentController {

    private final RfsAttachmentService rfsAttachmentService;
    private final BookingFileStorageService fileStorageService;

    /** 上传订舱附件（支持内部与门户权限） */
    @PreAuthorize("hasAnyAuthority('booking:reservation:create', 'booking:reservation:update', 'booking:portal:access')")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<BookingCoreDtos.AttachmentVO> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "RFS") String recSubType) {
        return R.ok(rfsAttachmentService.upload(file, recSubType));
    }

    /** 下载订舱附件 */
    @PreAuthorize("hasAnyAuthority('booking:reservation:list', 'booking:approve:list', 'booking:portal:access')")
    @GetMapping("/{uploadId}/download")
    public ResponseEntity<Resource> download(@PathVariable @NotBlank String uploadId) {
        BkgAttachment att = rfsAttachmentService.requireByUploadId(uploadId);
        Path path = fileStorageService.resolveSafePath(att.getStoragePath());
        if (!Files.exists(path)) {
            throw new BusinessException(404, "附件物理文件不存在");
        }
        String encodedName = URLEncoder.encode(att.getFileName(), StandardCharsets.UTF_8).replace("+", "%20");
        MediaType mediaType = att.getContentType() != null
                ? MediaType.parseMediaType(att.getContentType())
                : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedName)
                .body(new FileSystemResource(path));
    }

    /** 只读预检给定航段是否满足 RFS 附件必传要求 */
    @PreAuthorize("hasAnyAuthority('booking:reservation:list', 'booking:approve:list', 'booking:portal:access')")
    @PostMapping("/pre-check")
    public R<BookingCoreDtos.RfsAttachmentPreCheckVO> preCheck(@RequestBody @NotEmpty List<Long> segmentIds) {
        return R.ok(rfsAttachmentService.preCheckBySegmentIds(segmentIds));
    }
}
