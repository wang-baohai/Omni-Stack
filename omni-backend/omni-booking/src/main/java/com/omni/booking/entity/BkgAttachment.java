package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 订舱附件关联实体（含 RFS 卡车附件）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_attachment")
public class BkgAttachment extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long resId;
    private String recType;
    private Long recId;
    private String recSubType;
    private String uploadId;
    private String fileName;
    private String storagePath;
    private String contentType;
    private Long fileSize;
    @TableLogic
    private Integer deleted;
}
