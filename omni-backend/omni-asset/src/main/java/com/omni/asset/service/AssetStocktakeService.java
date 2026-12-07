package com.omni.asset.service;

import com.omni.asset.dto.AssetStocktakeDtos;

import java.util.List;

/**
 * 资产盘点服务。
 *
 * @author Omni-Stack Team
 */
public interface AssetStocktakeService {

    /**
     * 创建盘点记录。
     *
     * @param request 创建请求
     * @return 盘点视图
     */
    AssetStocktakeDtos.StocktakeView create(AssetStocktakeDtos.CreateRequest request);

    /**
     * 审批盘点记录。
     *
     * @param id 盘点 ID
     * @return 盘点视图
     */
    AssetStocktakeDtos.StocktakeView approve(Long id);

    /**
     * 确认盘点并触发财务处理。
     *
     * @param id 盘点 ID
     * @param request 确认请求
     * @return 盘点视图
     */
    AssetStocktakeDtos.StocktakeView confirm(
            Long id, AssetStocktakeDtos.ConfirmRequest request);

    /**
     * 查询盘点记录。
     *
     * @return 盘点列表
     */
    List<AssetStocktakeDtos.StocktakeView> list();
}
