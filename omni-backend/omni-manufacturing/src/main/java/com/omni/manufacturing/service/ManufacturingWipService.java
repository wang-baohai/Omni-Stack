package com.omni.manufacturing.service;

import com.omni.manufacturing.dto.ManufacturingExecutionDtos.WipSummaryView;

import java.time.LocalDate;

/** 制造工单的法人在制对账视图。 */
public interface ManufacturingWipService {

    /**
     * 读取本地一致快照的法人和业务截止在制成本。
     *
     * @param tenantId 可信租户
     * @param legalEntityCode 法人编码
     * @param period 会计期间
     * @param asOfDate 含当日截止，缺省为月末
     * @return 可核对来源和水位的在制汇总
     */
    WipSummaryView summary(Long tenantId, String legalEntityCode, String period, LocalDate asOfDate);
}
