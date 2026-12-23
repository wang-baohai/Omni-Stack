package com.omni.common.core.partner;

import java.util.List;

/**
 * 企业工商信息核验 SPI。
 * <p>由业务服务（如 {@code omni-master}）提供实现，支持本地 Mock 与可配置 HTTP 适配器，
 * 供建档前企业信息联想与预判重使用。</p>
 *
 * @author Omni-Stack Team
 */
public interface EnterpriseVerifyProvider {

    /**
     * 按关键词联想企业工商信息。
     *
     * @param keyword 企业名称/关键词
     * @return 企业档案候选列表（不返回 null）
     */
    List<EnterpriseProfile> searchSuggestions(String keyword);

    /**
     * 按统一社会信用代码核验企业工商信息。
     *
     * @param creditCode 统一社会信用代码
     * @return 企业档案；无法核验或提供方不可用时返回 {@code null}
     */
    EnterpriseProfile verifyByCreditCode(String creditCode);
}
