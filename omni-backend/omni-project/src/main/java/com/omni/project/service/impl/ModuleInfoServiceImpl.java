package com.omni.project.service.impl;

import com.omni.project.service.ModuleInfoService;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Project模块信息服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
public class ModuleInfoServiceImpl implements ModuleInfoService {

    /** {@inheritDoc} */
    @Override
    public Map<String, String> getModuleInfo() {
        return Map.of("serviceId", "project", "status", "READY_FOR_DOMAIN_IMPLEMENTATION");
    }
}
