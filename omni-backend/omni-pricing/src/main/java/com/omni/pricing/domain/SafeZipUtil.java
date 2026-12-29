package com.omni.pricing.domain;

import com.omni.common.core.result.BusinessException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 安全压缩包解压工具类（防路径穿越 Zip-Slip 与 Zip-Bomb 防护）。
 * <p>
 * 强制安全红线：
 * <ul>
 *     <li>拦截 {@code ..}、绝对路径、盘符（{@code C:}）、UNC（{@code \\}）与 Windows 保留设备名（CON/PRN/AUX/NUL/COM1..9/LPT1..9）；</li>
 *     <li>严格限制：压缩包体积 {@code <= 50MB}、条目数 {@code <= 10,000}、解压总字节 {@code <= 500MB}。</li>
 * </ul>
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class SafeZipUtil {

    public static final long MAX_COMPRESSED_BYTES = 50L * 1024 * 1024;
    public static final int MAX_ENTRIES = 10_000;
    public static final long MAX_UNCOMPRESSED_BYTES = 500L * 1024 * 1024;

    private static final Pattern DRIVE_PATTERN = Pattern.compile("^[a-zA-Z]:.*");
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

    private SafeZipUtil() {
    }

    /**
     * 安全校验条目名，拒绝一切路径穿越与 Windows 非法设备名。
     */
    public static String validateEntryName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new BusinessException(400, "压缩包条目名称不能为空");
        }
        String name = rawName.trim();
        if (name.contains("\0") || name.startsWith("/") || name.startsWith("\\")
                || name.startsWith("\\\\") || DRIVE_PATTERN.matcher(name).matches()) {
            throw new BusinessException(400, "检测到非法压缩包路径（绝对路径/盘符/UNC）: " + name);
        }
        String normalized = name.replace('\\', '/');
        String[] segments = normalized.split("/");
        for (String seg : segments) {
            if ("..".equals(seg) || ".".equals(seg)) {
                throw new BusinessException(400, "检测到压缩包路径穿越攻击: " + name);
            }
            String base = seg.contains(".") ? seg.substring(0, seg.indexOf('.')) : seg;
            if (WINDOWS_RESERVED.contains(base.toUpperCase(Locale.ROOT))) {
                throw new BusinessException(400, "检测到 Windows 保留设备名: " + name);
            }
        }
        return normalized;
    }

    /**
     * 在内存中安全解压 ZIP 字节流（默认 50MB / 10,000 条目 / 500MB 解压上限）。
     */
    public static Map<String, byte[]> safeUnzip(byte[] zipBytes) {
        return safeUnzip(zipBytes, MAX_COMPRESSED_BYTES, MAX_ENTRIES, MAX_UNCOMPRESSED_BYTES);
    }

    /**
     * 带可自定义上限的安全内存解压（便于单元测试精确验证 Zip-Bomb 拦截）。
     */
    public static Map<String, byte[]> safeUnzip(byte[] zipBytes,
                                                long maxCompressedBytes,
                                                int maxEntries,
                                                long maxUncompressedBytes) {
        if (zipBytes == null || zipBytes.length == 0) {
            throw new BusinessException(400, "压缩包内容为空");
        }
        if (zipBytes.length > maxCompressedBytes) {
            throw new BusinessException(400, "压缩包体积超出上限: " + zipBytes.length + " > " + maxCompressedBytes);
        }

        Map<String, byte[]> files = new LinkedHashMap<>();
        int entryCount = 0;
        long totalUncompressed = 0L;
        byte[] buffer = new byte[8192];

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > maxEntries) {
                    throw new BusinessException(400, "压缩包条目数量超出上限: " + maxEntries);
                }
                String safeName = validateEntryName(entry.getName());
                if (entry.isDirectory()) {
                    continue;
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                int len;
                while ((len = zis.read(buffer)) > 0) {
                    totalUncompressed += len;
                    if (totalUncompressed > maxUncompressedBytes) {
                        throw new BusinessException(400, "检测到 Zip-Bomb 风险：解压总字节超出上限 " + maxUncompressedBytes);
                    }
                    out.write(buffer, 0, len);
                }
                files.put(safeName, out.toByteArray());
                zis.closeEntry();
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessException(400, "解析压缩包失败: " + ex.getMessage());
        }
        return files;
    }
}
