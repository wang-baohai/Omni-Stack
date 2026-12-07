package com.omni.finance.service;

import com.omni.finance.dto.FixedAssetDtos;

import java.util.List;

/**
 * 固定资产会计服务。
 *
 * @author Omni-Stack Team
 */
public interface FixedAssetService {

    /**
     * 资本化资产。
     *
     * @param tenantId 租户 ID
     * @param command 资本化命令
     * @return 资产视图
     */
    FixedAssetDtos.AssetView capitalize(Long tenantId, FixedAssetDtos.CapitalizeCmd command);

    /**
     * 查询固定资产。
     *
     * @param tenantId 租户 ID
     * @return 资产列表
     */
    List<FixedAssetDtos.AssetView> assets(Long tenantId);

    /**
     * 查询折旧计划。
     *
     * @param tenantId 租户 ID
     * @param periodCode 期间，可空
     * @return 计划列表
     */
    List<FixedAssetDtos.PlanView> plans(Long tenantId, String periodCode);

    /**
     * 过账期间折旧。
     *
     * @param tenantId 租户 ID
     * @param command 折旧命令
     * @return 过账结果
     */
    FixedAssetDtos.DepreciationResult depreciate(
            Long tenantId, FixedAssetDtos.DepreciationCmd command);

    /**
     * 处置资产。
     *
     * @param tenantId 租户 ID
     * @param command 处置命令
     * @return 处置视图
     */
    FixedAssetDtos.DisposalView dispose(Long tenantId, FixedAssetDtos.DisposalCmd command);

    /**
     * 盘点缺失核销。
     *
     * @param tenantId 租户 ID
     * @param command 核销命令
     * @return 处置视图
     */
    FixedAssetDtos.DisposalView writeOff(Long tenantId, FixedAssetDtos.WriteOffCmd command);

    /**
     * 资产子账与总账对账。
     *
     * @param tenantId 租户 ID
     * @return 对账结果
     */
    FixedAssetDtos.AssetReconciliation reconciliation(Long tenantId);
}
