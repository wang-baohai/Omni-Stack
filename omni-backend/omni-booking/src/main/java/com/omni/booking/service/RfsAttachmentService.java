package com.omni.booking.service;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgAttachment;
import com.omni.booking.entity.BkgSegment;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 订舱 RFS 卡车附件绑定与强校验服务接口。
 *
 * @author Omni-Stack Team
 */
public interface RfsAttachmentService {

    /** 上传并登记待绑定附件 */
    BookingCoreDtos.AttachmentVO upload(MultipartFile file, String recSubType);

    /** 按 uploadId 查询附件记录（供下载校验租户归属） */
    BkgAttachment requireByUploadId(String uploadId);

    /**
     * 按最终有效航段（二程补订之后）绑定附件并强校验 RFS 卡车附件必传。
     * 存在非 UU 的 RFS 航段且本票无有效 RFS 附件时抛出 400 触发整票事务回滚。
     */
    void bindAndVerifyMandatoryRfsAttachments(Long resId, List<String> uploadIds, List<BkgSegment> finalSegments);

    /** 检查订舱是否已存在至少一份有效 RFS 附件（供批复 SS 校验） */
    boolean hasValidRfsAttachment(Long resId);

    /** 逻辑删除指定订舱下的全部附件 */
    void cascadeDeleteByResId(Long resId);

    /** 查询指定订舱的已绑定附件列表 */
    List<BookingCoreDtos.AttachmentVO> listByResId(Long resId);

    /** 只读预检给定航段集合是否满足 RFS 附件必传要求 */
    BookingCoreDtos.RfsAttachmentPreCheckVO preCheckBySegmentIds(List<Long> segmentIds);
}
