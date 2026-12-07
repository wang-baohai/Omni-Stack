package com.omni.master.service.impl;

import com.omni.master.service.ModuleInfoService;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 主数据服务模块信息服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
public class ModuleInfoServiceImpl implements ModuleInfoService {

    /** {@inheritDoc} */
    @Override
    public Map<String, String> getModuleInfo() {
        return Map.of("serviceId", "master", "status", "READY_FOR_DOMAIN_IMPLEMENTATION");
    }
}
