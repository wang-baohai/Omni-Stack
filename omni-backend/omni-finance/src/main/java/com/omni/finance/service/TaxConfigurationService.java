package com.omni.finance.service;

import com.omni.finance.dto.TaxConfigurationDtos;

import java.util.List;

/** Finance 侧授权发布和读取外部税务配置版本。 */
public interface TaxConfigurationService {
    /** 发布一次已核准的版本并通知来源域。 */
    TaxConfigurationDtos.View publish(TaxConfigurationDtos.Publish request);

    /** 列出当前试点账簿的版本及审阅依据。 */
    List<TaxConfigurationDtos.View> versions();
}
