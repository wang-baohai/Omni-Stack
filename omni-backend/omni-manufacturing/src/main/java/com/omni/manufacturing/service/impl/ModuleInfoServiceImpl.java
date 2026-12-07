package com.omni.manufacturing.service.impl;

import com.omni.manufacturing.service.ModuleInfoService;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Manufacturing模块信息服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
public class ModuleInfoServiceImpl implements ModuleInfoService {

    /** {@inheritDoc} */
    @Override
    public Map<String, String> getModuleInfo() {
        return Map.of("serviceId", "manufacturing", "status", "READY_FOR_DOMAIN_IMPLEMENTATION");
    }
}
