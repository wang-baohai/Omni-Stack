package com.omni.master.service;

import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.PageResult;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;

import java.util.List;

/**
 * SKU、伙伴、单位换算与旧来源映射服务。
 *
 * @author Omni-Stack Team
 */
public interface MasterDataService {

    /** 分页查询 SKU。 */
    PageResult<MasterViews.SkuVO> pageSkus(MasterRequests.SkuQuery query);

    /** 查询 SKU 详情。 */
    MasterViews.SkuVO getSku(Long id);

    /** 新建 SKU。 */
    MasterViews.SkuVO createSku(MasterRequests.SkuCreateRequest request);

    /** 修改 SKU。 */
    MasterViews.SkuVO updateSku(Long id, MasterRequests.SkuUpdateRequest request);

    /** 停用 SKU。 */
    MasterViews.SkuVO disableSku(Long id, Integer version);

    /** 新增单位换算。 */
    MasterViews.SkuVO addConversion(Long skuId, MasterRequests.UnitConversionRequest request);

    /** 内部 SKU 摘要。 */
    MasterViews.SkuVO internalSkuSummary(Long tenantId, Long id);

    /**
     * 在指定租户中按业务编码解析库存移动标识。
     *
     * @param tenantId 租户 ID
     * @param legalEntityCode 法人编码
     * @param skuCode SKU 编码
     * @return 有效主数据标识和本位币
     */
    MasterViews.InventoryIdentityVO internalInventoryIdentity(Long tenantId, String legalEntityCode, String skuCode);

    /** 查询库存期初批次使用的有效法人和 SKU 基本单位。 */
    InventoryOpeningContracts.MasterScope internalInventoryOpeningScope(Long tenantId, String legalEntityCode,
                                                                         List<String> skuCodes);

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

    /** 批量导入旧来源。 */
    MasterViews.ImportResultVO importSources(MasterRequests.SourceImportRequest request);

    /**
     * 统计伙伴在销售与财务侧的在途引用数量。
     *
     * @param tenantId  租户 ID
     * @param partnerId 伙伴 ID
     * @return 引用总数
     */
    long internalPartnerActiveReferences(Long tenantId, Long partnerId);

    /** 查询映射复核。 */
    List<MasterViews.MatchReviewVO> listReviews(String status);

    /** 处理映射复核。 */
    MasterViews.MatchReviewVO resolveReview(Long id, MasterRequests.ReviewResolveRequest request);

    /** 按来源键解析当前租户映射。 */
    MasterViews.SourceMappingVO resolveSource(String domain, String type, String sourceId);

    /** 内部按来源键解析映射。 */
    MasterViews.SourceMappingVO internalResolveSource(Long tenantId, String domain, String type, String sourceId);
}
