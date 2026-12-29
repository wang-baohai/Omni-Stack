package com.omni.pricing.service;

import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcSerialConfig;

import java.util.List;

/**
 * 运价业务流水号生成器服务接口（乐观锁 CAS 保证并发唯一）。
 *
 * @author Omni-Stack Team
 */
public interface PricingSerialService {

    /** 查询全部流水号配置 */
    List<PrcSerialConfig> listConfigs();

    /** 保存流水号配置 */
    PrcSerialConfig saveConfig(Long id, PricingMasterDataDtos.SerialConfigSaveRequest request);

    /** 生成下一个并发安全的业务流水号（如 AGM202612260001） */
    String nextSerial(String bizType);
}
