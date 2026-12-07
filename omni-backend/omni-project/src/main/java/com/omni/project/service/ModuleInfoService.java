package com.omni.project.service;

import java.util.Map;

/**
 * Project模块信息服务。
 *
 * @author Omni-Stack Team
 */
public interface ModuleInfoService {

    /**
     * 获取模块信息。
     *
     * @return 只读模块信息
     */
    Map<String, String> getModuleInfo();
}
