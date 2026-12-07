package com.omni.common.core.finance;

import java.time.LocalDate;

/** 源单服务为月结提供的库存及过账回执统计。 */
public final class StockClosingContracts {

    private StockClosingContracts() {
    }

    /** 截止范围内已受理动作、缺回执动作及来源水位。 */
    public record Progress(long actionCount, long pendingCount, String firstPendingAction, String watermark) {
    }

    /** 随汇总返回服务实际使用的租户、法人和日期范围。 */
    public record Summary(Long tenantId, String legalEntityCode, LocalDate fromDate, LocalDate asOfDate,
                          Progress progress) {
    }
}
