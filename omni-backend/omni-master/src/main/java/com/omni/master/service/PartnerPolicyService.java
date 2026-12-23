package com.omni.master.service;

import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartnerPolicy;

import java.util.List;

/**
 * 客商治理策略服务。
 *
 * @author Omni-Stack Team
 */
public interface PartnerPolicyService {

    /** 查询当前租户全部策略。 */
    List<MasterViews.PartnerPolicyVO> list();

    /** 新建策略。 */
    MasterViews.PartnerPolicyVO create(MasterRequests.PartnerPolicyRequest request);

    /** 更新策略。 */
    MasterViews.PartnerPolicyVO update(Long id, MasterRequests.PartnerPolicyRequest request);

    /**
     * 按（租户、业务板块、角色、客商分类）最精确匹配策略：精确优先于 ALL 通配，DEFAULT 板块作兜底。
     *
     * @param tenantId        租户 ID
     * @param businessSegment 业务板块
     * @param roleCode        角色
     * @param partnerCategory 客商分类
     * @return 命中策略；无任何可用策略时返回 {@code null}
     */
    MdPartnerPolicy resolve(Long tenantId, String businessSegment, String roleCode, String partnerCategory);
}
