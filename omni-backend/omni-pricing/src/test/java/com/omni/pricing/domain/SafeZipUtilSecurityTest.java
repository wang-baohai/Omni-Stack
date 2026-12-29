package com.omni.pricing.domain;

import com.omni.common.core.result.BusinessException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link SafeZipUtil} 安全红线单测：路径穿越、盘符/UNC、Windows 保留设备名与 Zip-Bomb 防护。
 */
class SafeZipUtilSecurityTest {

    @Test
    void shouldRejectPathTraversalDriveUncAndWindowsReservedNames() {
        assertThatThrownBy(() -> SafeZipUtil.validateEntryName("../../etc/passwd"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("路径穿越");
        assertThatThrownBy(() -> SafeZipUtil.validateEntryName("C:\\Windows\\system.ini"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("盘符");
        assertThatThrownBy(() -> SafeZipUtil.validateEntryName("\\\\server\\share\\a.txt"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("UNC");
        assertThatThrownBy(() -> SafeZipUtil.validateEntryName("sub/CON.txt"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("保留设备名");
        assertThat(SafeZipUtil.validateEntryName("tact/202701/rates.txt")).isEqualTo("tact/202701/rates.txt");
    }

    @Test
    void shouldUnzipValidArchiveAndBlockZipBombAndEntryOverflow() throws Exception {
        byte[] okZip = buildZip(Map.of("tact/202701.dat", "PVG LAX 30.20".getBytes(StandardCharsets.UTF_8)));
        Map<String, byte[]> extracted = SafeZipUtil.safeUnzip(okZip);
        assertThat(extracted).containsKey("tact/202701.dat");

        // 解压总字节超限拦截（模拟 Zip-Bomb）
        byte[] bigPayload = new byte[4096];
        byte[] bombZip = buildZip(Map.of("bomb.dat", bigPayload));
        assertThatThrownBy(() -> SafeZipUtil.safeUnzip(bombZip, 50_000, 100, 1024))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Zip-Bomb");

        // 条目数量超限拦截
        byte[] manyEntries = buildZip(Map.of("a.txt", new byte[]{1}, "b.txt", new byte[]{2}, "c.txt", new byte[]{3}));
        assertThatThrownBy(() -> SafeZipUtil.safeUnzip(manyEntries, 50_000, 2, 1024))
                .isInstanceOf(BusinessException.class).hasMessageContaining("条目数量");
    }

    private byte[] buildZip(Map<String, byte[]> files) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }
}
