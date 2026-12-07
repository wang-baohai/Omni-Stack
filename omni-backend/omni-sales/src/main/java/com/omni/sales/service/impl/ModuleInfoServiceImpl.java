package com.omni.sales.service.impl;

import com.omni.sales.service.ModuleInfoService;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 销售服务模块信息服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
public class ModuleInfoServiceImpl implements ModuleInfoService {

    /** {@inheritDoc} */
    @Override
    public Map<String, String> getModuleInfo() {
        return Map.of("serviceId", "sales", "status", "READY_FOR_DOMAIN_IMPLEMENTATION");
    }
}
