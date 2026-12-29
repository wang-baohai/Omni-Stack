package com.omni.booking.service;

import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;

/**
 * 订舱本地持久化卷文件存储服务接口（用于 RFS 卡车确认书等附件存储）。
 *
 * @author Omni-Stack Team
 */
public interface BookingFileStorageService {

    /**
     * 校验扩展名/大小并落盘保存上传文件，防止路径穿越。
     *
     * @param file 上传文件
     * @return 存储结果元数据
     */
    StoredFile store(MultipartFile file);

    /** 解析安全读取路径，若路径越界抛出 400 业务异常 */
    Path resolveSafePath(String storagePath);

    /** 已落盘文件元数据 */
    record StoredFile(String uploadId, String fileName, String storagePath, String contentType, long fileSize) {
    }
}
