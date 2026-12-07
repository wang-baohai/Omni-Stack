package com.omni.procurement.service;

import com.omni.procurement.dto.ContractDtos;

import java.time.LocalDate;

/**
 * 供应商履约摘要服务。
 *
 * @author Omni-Stack Team
 */
public interface SupplierPerformanceService {

    /**
     * 计算供应商履约摘要。
     *
     * @param tenantId 租户 ID
     * @param supplierId 供应商 ID
     * @param from 起始日期
     * @param to 截止日期
     * @return 履约摘要
     */
    ContractDtos.PerformanceView performance(
            Long tenantId, Long supplierId, LocalDate from, LocalDate to);
}
