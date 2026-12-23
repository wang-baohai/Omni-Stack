package com.omni.master.service;

import com.omni.common.core.result.PageResult;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdPartner;

/**
 * 客商主档核心服务：主档 CRUD、角色管理与 360 汇总装配。
 *
 * @author Omni-Stack Team
 */
public interface PartnerCoreService {

    /** 分页查询伙伴。 */
    PageResult<MasterViews.PartnerVO> pagePartners(MasterRequests.PartnerQuery query);

    /** 查询伙伴详情。 */
    MasterViews.PartnerVO getPartner(Long id);

    /** 新建伙伴。 */
    MasterViews.PartnerVO createPartner(MasterRequests.PartnerCreateRequest request);

    /** 修改伙伴。 */
    MasterViews.PartnerVO updatePartner(Long id, MasterRequests.PartnerUpdateRequest request);

    /** 增加伙伴角色。 */
    MasterViews.PartnerVO addPartnerRole(Long id, MasterRequests.PartnerRoleRequest request);

    /** 内部伙伴摘要。 */
    MasterViews.PartnerVO internalPartnerSummary(Long tenantId, Long id);

    /**
     * 统计伙伴在销售与财务侧的在途引用数量。
     *
     * @param tenantId  租户 ID
     * @param partnerId 伙伴 ID
     * @return 引用总数
     */
    long internalPartnerActiveReferences(Long tenantId, Long partnerId);

    /**
     * 批量查询伙伴摘要（最多 100 个，避免下游循环 Feign）。
     *
     * @param tenantId   租户 ID
     * @param partnerIds 伙伴 ID 列表
     * @return 存在的伙伴摘要
     */
    java.util.List<MasterViews.PartnerVO> internalPartnerBatchSummary(Long tenantId, java.util.List<Long> partnerIds);

    /**
     * 按我方法人自动同步内部客商：新增法人生成 {@code INT-<法人编码>} 双角色内部客商，
     * 法人改名/停启用时同步刷新内部客商名称与状态，并为其余启用法人补齐 PREPAID 绑定。
     *
     * @param legalEntity 已落库的我方法人
     * @return 内部客商主体
     */
    MdPartner syncInternalPartnerForLegalEntity(MdLegalEntity legalEntity);
}
