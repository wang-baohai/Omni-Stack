package com.omni.master.service;

import com.omni.common.core.result.PageResult;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;

/**
 * 客商集团/关联群组服务。
 *
 * @author Omni-Stack Team
 */
public interface PartnerGroupService {

    /** 分页查询群组。 */
    PageResult<MasterViews.PartnerGroupVO> pageGroups(MasterRequests.PartnerGroupQuery query);

    /** 查询群组详情（含成员）。 */
    MasterViews.PartnerGroupVO getGroup(Long id);

    /** 新建群组。 */
    MasterViews.PartnerGroupVO createGroup(MasterRequests.PartnerGroupRequest request);

    /** 编辑群组。 */
    MasterViews.PartnerGroupVO updateGroup(Long id, MasterRequests.PartnerGroupRequest request);

    /** 新增成员。 */
    MasterViews.PartnerGroupVO addMember(Long groupId, MasterRequests.PartnerGroupMemberRequest request);

    /** 移除成员。 */
    MasterViews.PartnerGroupVO removeMember(Long groupId, Long partnerId);

    /**
     * 解析伙伴所属信用共享群组根（沿上级伙伴关系上溯，含防环校验）。
     *
     * @param partnerId 伙伴 ID
     * @return 信用共享群组 ID；未归属信用共享群组时返回 {@code null}
     */
    Long resolveCreditGroupRoot(Long partnerId);

    /**
     * 判断两个伙伴是否处于同一信用共享群组。
     *
     * @param partnerIdA 伙伴 A
     * @param partnerIdB 伙伴 B
     * @return 是否同组
     */
    boolean sameCreditGroup(Long partnerIdA, Long partnerIdB);

    /**
     * 查询伙伴所属的全部群组。
     *
     * @param partnerId 伙伴 ID
     * @return 群组视图列表
     */
    java.util.List<MasterViews.PartnerGroupVO> listGroupsByPartner(Long partnerId);
    /** 内部查询群组所有成员 ID。 */
    java.util.List<Long> internalGroupMemberIds(Long tenantId, Long groupId);
}
