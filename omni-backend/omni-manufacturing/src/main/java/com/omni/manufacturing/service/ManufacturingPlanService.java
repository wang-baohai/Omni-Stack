package com.omni.manufacturing.service;

import com.omni.manufacturing.dto.ManufacturingDtos;

import java.util.List;

/**
 * 物料计划与建议服务。
 *
 * @author Omni-Stack Team
 */
public interface ManufacturingPlanService {

    /**
     * 运行物料计划。
     *
     * @param request 计划请求
     * @return 计划视图
     */
    ManufacturingDtos.PlanView run(ManufacturingDtos.PlanRunRequest request);

    /**
     * 查询计划。
     *
     * @return 计划列表
     */
    List<ManufacturingDtos.PlanView> plans();

    /**
     * 确认计划建议。
     *
     * @param id 计划 ID
     * @param request 确认请求
     * @return 计划视图
     */
    ManufacturingDtos.PlanView confirm(
            Long id, ManufacturingDtos.PlanConfirmRequest request);
}
