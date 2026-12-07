package com.omni.procurement.service;

import com.omni.procurement.dto.ContractDtos;

import java.util.List;

/**
 * 采购合同服务。
 *
 * @author Omni-Stack Team
 */
public interface ContractService {

    /**
     * 创建合同。
     *
     * @param request 合同请求
     * @return 合同视图
     */
    ContractDtos.ContractView create(ContractDtos.CreateRequest request);

    /**
     * 查询合同。
     *
     * @return 合同列表
     */
    List<ContractDtos.ContractView> list();

    /**
     * 查询合同详情。
     *
     * @param id 合同 ID
     * @return 合同视图
     */
    ContractDtos.ContractView get(Long id);
}
