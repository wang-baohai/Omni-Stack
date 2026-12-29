package com.omni.booking.service.impl;

import com.omni.booking.config.BookingProperties;
import com.omni.booking.service.BookingFileStorageService;
import com.omni.common.core.result.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 订舱本地持久化卷文件存储服务实现（扩展名白名单、大小上限与路径穿越防护）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BookingFileStorageServiceImpl implements BookingFileStorageService {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "pdf", "png", "jpg", "jpeg", "doc", "docx", "xls", "xlsx", "txt");

    private final BookingProperties bookingProperties;

    /** {@inheritDoc} */
    @Override
    public StoredFile store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "上传附件不能为空");
        }
        if (file.getSize() > bookingProperties.getMaxAttachmentBytes()) {
            throw new BusinessException(400, "附件体积超出限制（最大 " + bookingProperties.getMaxAttachmentBytes() + " 字节）");
        }
        String original = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename().trim() : "file.bin";
        // 剥离任何路径分隔符防止路径穿越
        String cleanName = Paths.get(original).getFileName().toString();
        if (cleanName.contains("..") || cleanName.contains("/") || cleanName.contains("\\")) {
            throw new BusinessException(400, "附件文件名包含非法路径字符");
        }
        String ext = extractExtension(cleanName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException(400, "不支持的附件文件类型: ." + ext);
        }

        String uploadId = "ATT-" + UUID.randomUUID().toString().replace("-", "");
        String relativeName = uploadId + "." + ext;
        Path root = Paths.get(bookingProperties.getAttachmentStorageDir()).toAbsolutePath().normalize();
        Path target = root.resolve(relativeName).normalize();
        if (!target.startsWith(root)) {
            throw new BusinessException(400, "目标存储路径越界");
        }

        try {
            Files.createDirectories(root);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new BusinessException(500, "附件落盘存储失败: " + ex.getMessage());
        }

        return new StoredFile(uploadId, cleanName, relativeName, file.getContentType(), file.getSize());
    }

    /** {@inheritDoc} */
    @Override
    public Path resolveSafePath(String storagePath) {
        if (!StringUtils.hasText(storagePath) || storagePath.contains("..")
                || storagePath.contains("/") || storagePath.contains("\\")) {
            throw new BusinessException(400, "非法附件存储路径");
        }
        Path root = Paths.get(bookingProperties.getAttachmentStorageDir()).toAbsolutePath().normalize();
        Path resolved = root.resolve(storagePath.trim()).normalize();
        if (!resolved.startsWith(root)) {
            throw new BusinessException(400, "附件访问路径越界");
        }
        return resolved;
    }

    private String extractExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        if (idx < 0 || idx == filename.length() - 1) {
            return "";
        }
        return filename.substring(idx + 1).toLowerCase(Locale.ROOT);
    }
}
