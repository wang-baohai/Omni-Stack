package com.omni.pricing.dto;

import java.util.List;
import java.util.Map;

/**
 * WP-P07 两阶段 .xlsx 预检导入 DTO/VO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PricingImportDtos {

    private PricingImportDtos() {
    }

    /** 预检行结果 */
    public record PreviewRowVO(
            int rowNum,
            boolean valid,
            Map<String, String> values,
            List<String> errors) {
    }

    /** 阶段一预检汇总响应 */
    public record ImportPreviewResult(
            String previewToken,
            String bizType,
            int totalRows,
            int validRows,
            int errorRows,
            boolean hasErrorReport,
            List<PreviewRowVO> rows) {
    }

    /** 阶段二幂等落盘响应 */
    public record ImportCommitResult(
            String previewToken,
            String bizType,
            int committedRows,
            List<String> createdNos) {
    }
}
