package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltCodeShareConfig;

import java.util.List;

/**
 * 代码共享航班航段配置服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightCodeShareService {

    /** 分页查询代码共享配置 */
    PageResult<FltCodeShareConfig> pageConfigs(int pageNum, int pageSize, String carrierFlightNo, String status);

    /** 按主承运人航班号查询生效共享配置 */
    List<FltCodeShareConfig> listByCarrierFlightNo(String carrierFlightNo);

    /** 新增或更新代码共享配置 */
    FltCodeShareConfig saveConfig(Long id, FlightSsotDtos.CodeShareSaveRequest request);

    /** 切换启用/停用状态 */
    FltCodeShareConfig toggleStatus(Long id, boolean enabled);

    /** 删除代码共享配置 */
    void deleteConfig(Long id);
}
