package com.omni.master.service;

import com.omni.common.core.result.PageResult;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;

import java.util.List;

/**
 * ERP 法人及授权范围服务。
 *
 * @author Omni-Stack Team
 */
public interface LegalEntityService {

    /**
     * 分页查询租户内法人。
     *
     * @param query 查询条件
     * @return 法人分页
     */
    PageResult<MasterViews.LegalEntityVO> page(MasterRequests.LegalEntityQuery query);

    /**
     * 查询法人详情。
     *
     * @param id 法人 ID
     * @return 法人详情
     */
    MasterViews.LegalEntityVO get(Long id);

    /**
     * 新建法人。
     *
     * @param request 新建请求
     * @return 法人详情
     */
    MasterViews.LegalEntityVO create(MasterRequests.LegalEntityCreateRequest request);

    /**
     * 修改法人。
     *
     * @param id      法人 ID
     * @param request 修改请求
     * @return 法人详情
     */
    MasterViews.LegalEntityVO update(Long id, MasterRequests.LegalEntityUpdateRequest request);

    /**
     * 查询当前用户授权范围内的法人摘要。
     *
     * @return 授权法人列表
     */
    List<MasterViews.AuthorizedEntityVO> authorized();

    /**
     * 内部法人摘要。
     *
     * @param tenantId 租户 ID
     * @param id       法人 ID
     * @return 法人摘要
     */
    MasterViews.LegalEntitySummaryVO internalSummary(Long tenantId, Long id);

    /**
     * 校验用户是否可访问指定法人。
     *
     * @param tenantId 租户 ID
     * @param userId   用户 ID
     * @param id       法人 ID
     * @return 可访问时返回 true
     */
    boolean hasAccess(Long tenantId, Long userId, Long id);

    /**
     * 按法人编码校验用户是否具备该法人的访问授权。
     *
     * @param tenantId        租户 ID
     * @param userId          用户 ID
     * @param legalEntityCode 法人编码
     * @return 是否可访问（法人不存在或停用返回 {@code false}）
     */
    boolean hasAccessByCode(Long tenantId, Long userId, String legalEntityCode);

    /**
     * 核对用户对指定财务法人的授权并返回有效身份。
     *
     * @param tenantId 租户 ID
     * @param userId 可信用户 ID
     * @param entityCode 法人编码
     * @return 财务法人身份
     */
    MasterViews.FinancialEntityIdentity financialAccess(Long tenantId, Long userId, String entityCode);

    /**
     * 建立 Auth 组织到法人的映射。
     *
     * @param request 映射请求
     * @return 映射结果
     */
    MasterViews.OrgMappingVO mapOrg(MasterRequests.OrgMappingRequest request);
    /** 授权法人的可用编码。 */
    List<String> authorizedCodes(Long tenantId, Long userId);
}
