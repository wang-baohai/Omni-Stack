package com.omni.master.service;

import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdPartnerLegalEntity;

import java.util.List;

/**
 * 客商×我方法人×角色核算绑定服务。
 *
 * @author Omni-Stack Team
 */
public interface PartnerLegalEntityService {

    /** 查询伙伴的全部法人绑定。 */
    List<MasterViews.PartnerLegalEntityVO> listByPartner(Long partnerId);

    /** 为伙伴新增法人角色绑定。 */
    MasterViews.PartnerLegalEntityVO bind(Long partnerId, MasterRequests.PartnerLegalEntityBindRequest request);

    /** 更新法人绑定。 */
    MasterViews.PartnerLegalEntityVO update(Long partnerId, Long bindingId, MasterRequests.PartnerLegalEntityUpdateRequest request);

    /** 启停法人合作状态。 */
    MasterViews.PartnerLegalEntityVO changeCooperationStatus(Long partnerId, Long bindingId, Integer version, String cooperationStatus);

    /**
     * 幂等补齐法人绑定（供内部客商同步与后续数据回填使用）。
     *
     * @param tenantId      租户 ID
     * @param partnerId     伙伴 ID
     * @param legalEntity   我方法人
     * @param roleCode      角色 CUSTOMER/SUPPLIER
     * @param settlementMode 结算模式
     * @return 绑定实体
     */
    MdPartnerLegalEntity ensureBinding(Long tenantId, Long partnerId, MdLegalEntity legalEntity,
                                       String roleCode, String settlementMode);

    /**
     * 按租户/伙伴/法人编码/角色解析绑定（内部契约使用）。
     *
     * @param tenantId        租户 ID
     * @param partnerId       伙伴 ID
     * @param legalEntityCode 我方法人编码
     * @param roleCode        角色
     * @return 绑定视图；不存在时返回 {@code null}
     */
    MasterViews.PartnerLegalEntityVO findBinding(Long tenantId, Long partnerId,
                                                 String legalEntityCode, String roleCode);
}
