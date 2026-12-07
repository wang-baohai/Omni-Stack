package com.omni.manufacturing.service;

import com.omni.manufacturing.dto.ManufacturingDtos;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 制造工程数据服务。
 *
 * @author Omni-Stack Team
 */
public interface ManufacturingEngineeringService {

    /**
     * 创建工作中心。
     *
     * @param request 创建请求
     * @return 工作中心视图
     */
    ManufacturingDtos.WorkCenterView createWorkCenter(
            ManufacturingDtos.WorkCenterCreateRequest request);

    /**
     * 查询工作中心。
     *
     * @return 工作中心列表
     */
    List<ManufacturingDtos.WorkCenterView> workCenters();

    /**
     * 创建 BOM 草稿。
     *
     * @param request 创建请求
     * @return BOM 视图
     */
    ManufacturingDtos.BomView createBom(ManufacturingDtos.BomCreateRequest request);

    /**
     * 查询 BOM。
     *
     * @param id BOM ID
     * @return BOM 视图
     */
    ManufacturingDtos.BomView bom(Long id);

    /**
     * 查询 BOM 列表。
     *
     * @return BOM 列表
     */
    List<ManufacturingDtos.BomView> boms();

    /**
     * 发布 BOM 版本。
     *
     * @param id BOM ID
     * @param request 发布请求
     * @return BOM 视图
     */
    ManufacturingDtos.BomView publish(Long id, ManufacturingDtos.PublishRequest request);

    /**
     * 按业务日期展开 BOM。
     *
     * @param productSkuId 产品 SKU
     * @param businessDate 业务日期
     * @param quantity 请求数量
     * @return 展开结果
     */
    ManufacturingDtos.ExpansionView expand(
            Long productSkuId, LocalDate businessDate, BigDecimal quantity);
}
