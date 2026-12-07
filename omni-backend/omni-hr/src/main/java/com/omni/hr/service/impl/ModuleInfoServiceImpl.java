package com.omni.hr.service.impl;

import com.omni.hr.service.ModuleInfoService;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Hr模块信息服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
public class ModuleInfoServiceImpl implements ModuleInfoService {

    /** {@inheritDoc} */
    @Override
    public Map<String, String> getModuleInfo() {
        return Map.of("serviceId", "hr", "status", "READY_FOR_DOMAIN_IMPLEMENTATION");
    }
}
