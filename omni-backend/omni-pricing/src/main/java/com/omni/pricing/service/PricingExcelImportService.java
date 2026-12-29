package com.omni.pricing.service;

import com.omni.pricing.dto.PricingImportDtos;

import java.io.InputStream;

/**
 * 运价 .xlsx 两阶段预检导入服务接口（支持 AGREEMENT / TACT / GUIDE / ADJUST）。
 *
 * @author Omni-Stack Team
 */
public interface PricingExcelImportService {

    /** 生成可直接填报的 .xlsx 模板文件字节流 */
    byte[] generateTemplate(String bizType);

    /** 阶段一：解析 .xlsx、逐行校验、缓存预检令牌并生成带错误批注列的 .xlsx 报告 */
    PricingImportDtos.ImportPreviewResult preview(String bizType, InputStream xlsxStream);

    /** 下载阶段一生成的错误批注 .xlsx 文件 */
    byte[] getErrorReport(String previewToken);

    /** 阶段二：按预检令牌幂等落盘所有有效行 */
    PricingImportDtos.ImportCommitResult commit(String previewToken);
}
