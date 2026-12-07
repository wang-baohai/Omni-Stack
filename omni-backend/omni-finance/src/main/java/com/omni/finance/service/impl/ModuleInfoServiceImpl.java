package com.omni.finance.service.impl;

import com.omni.finance.service.ModuleInfoService;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 财务服务模块信息服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
public class ModuleInfoServiceImpl implements ModuleInfoService {

    /** {@inheritDoc} */
    @Override
    public Map<String, String> getModuleInfo() {
        return Map.of("serviceId", "finance", "status", "READY_FOR_DOMAIN_IMPLEMENTATION");
    }
}
