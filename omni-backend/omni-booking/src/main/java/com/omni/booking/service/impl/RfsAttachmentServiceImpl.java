package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgAttachment;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgAttachmentMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingFileStorageService;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Locale;

/**
 * 订舱 RFS 卡车附件绑定与强校验服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class RfsAttachmentServiceImpl implements RfsAttachmentService {

    /** 对应字典 SPC_BOOKING_ATTACHMENTS_TYPE 的卡车附件编码 */
    public static final String SUB_TYPE_RFS = "RFS";

    private final BookingFileStorageService fileStorageService;
    private final BkgAttachmentMapper attachmentMapper;
    private final BkgSegmentMapper segmentMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingCoreDtos.AttachmentVO upload(MultipartFile file, String recSubType) {
        String subType = StringUtils.hasText(recSubType) ? recSubType.trim().toUpperCase(Locale.ROOT) : SUB_TYPE_RFS;
        BookingFileStorageService.StoredFile stored = fileStorageService.store(file);
        BkgAttachment entity = new BkgAttachment();
        entity.setTenantId(ServiceIdentityContext.requireTenantId());
        entity.setRecSubType(subType);
        entity.setUploadId(stored.uploadId());
        entity.setFileName(stored.fileName());
        entity.setStoragePath(stored.storagePath());
        entity.setContentType(stored.contentType());
        entity.setFileSize(stored.fileSize());
        attachmentMapper.insert(entity);
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    public BkgAttachment requireByUploadId(String uploadId) {
        BkgAttachment att = attachmentMapper.selectOne(new LambdaQueryWrapper<BkgAttachment>()
                .eq(BkgAttachment::getUploadId, uploadId)
                .last("LIMIT 1"));
        if (att == null) {
            throw new BusinessException(404, "附件不存在: " + uploadId);
        }
        return att;
    }

    /** {@inheritDoc} */
    @Override
    public void bindAndVerifyMandatoryRfsAttachments(Long resId, List<String> uploadIds, List<BkgSegment> finalSegments) {
        if (uploadIds != null) {
            for (String uploadId : uploadIds) {
                if (!StringUtils.hasText(uploadId)) {
                    continue;
                }
                BkgAttachment att = attachmentMapper.selectOne(new LambdaQueryWrapper<BkgAttachment>()
                        .eq(BkgAttachment::getUploadId, uploadId.trim())
                        .last("LIMIT 1"));
                if (att == null) {
                    throw new BusinessException(400, "上传附件记录不存在: " + uploadId);
                }
                if (att.getResId() != null && !att.getResId().equals(resId)) {
                    throw new BusinessException(409, "附件已被其他订舱占用，禁止重复绑定: " + uploadId);
                }
                att.setResId(resId);
                attachmentMapper.updateById(att);
            }
        }

        boolean hasActiveRfs = finalSegments != null && finalSegments.stream()
                .anyMatch(s -> "RFS".equalsIgnoreCase(s.getActype()) && !"UU".equalsIgnoreCase(s.getStatus()));
        if (hasActiveRfs && !hasValidRfsAttachment(resId)) {
            throw new BusinessException(400, "订舱包含有效卡班(RFS)航段，必须上传并绑定卡车运输确认书(RFS)附件");
        }
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasValidRfsAttachment(Long resId) {
        Long count = attachmentMapper.selectCount(new LambdaQueryWrapper<BkgAttachment>()
                .eq(BkgAttachment::getResId, resId)
                .eq(BkgAttachment::getRecSubType, SUB_TYPE_RFS));
        return count != null && count > 0;
    }

    /** {@inheritDoc} */
    @Override
    public void cascadeDeleteByResId(Long resId) {
        attachmentMapper.delete(new LambdaQueryWrapper<BkgAttachment>()
                .eq(BkgAttachment::getResId, resId));
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingCoreDtos.AttachmentVO> listByResId(Long resId) {
        return attachmentMapper.selectList(new LambdaQueryWrapper<BkgAttachment>()
                        .eq(BkgAttachment::getResId, resId)
                        .orderByAsc(BkgAttachment::getId))
                .stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public BookingCoreDtos.RfsAttachmentPreCheckVO preCheckBySegmentIds(List<Long> segmentIds) {
        if (segmentIds == null || segmentIds.isEmpty()) {
            return new BookingCoreDtos.RfsAttachmentPreCheckVO(false, true, 0, 0, "无待检航段");
        }
        List<BkgSegment> segs = segmentMapper.selectByIds(segmentIds);
        // 包含 UU 状态的 RFS 航段，确保重新批复或工作台预检准确展示卡车附件状态
        List<BkgSegment> rfsSegs = segs.stream()
                .filter(s -> "RFS".equalsIgnoreCase(s.getActype()))
                .toList();
        if (rfsSegs.isEmpty()) {
            return new BookingCoreDtos.RfsAttachmentPreCheckVO(false, true, 0, 0, "不含 RFS 航段，无需附件");
        }
        int bound = 0;
        boolean allSatisfied = true;
        for (BkgSegment seg : rfsSegs) {
            Long cnt = attachmentMapper.selectCount(new LambdaQueryWrapper<BkgAttachment>()
                    .eq(BkgAttachment::getResId, seg.getResId())
                    .eq(BkgAttachment::getRecSubType, SUB_TYPE_RFS));
            if (cnt != null && cnt > 0) {
                bound += cnt.intValue();
            } else {
                allSatisfied = false;
            }
        }
        return new BookingCoreDtos.RfsAttachmentPreCheckVO(
                true, allSatisfied, rfsSegs.size(), bound,
                allSatisfied ? "RFS 附件预检通过" : "存在有效 RFS 航段缺少卡车确认书附件");
    }

    private BookingCoreDtos.AttachmentVO toVO(BkgAttachment a) {
        return new BookingCoreDtos.AttachmentVO(
                a.getId(), a.getResId(), a.getRecSubType(), a.getUploadId(),
                a.getFileName(), a.getContentType(), a.getFileSize());
    }
}
