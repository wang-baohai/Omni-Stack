package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcAgreement;
import com.omni.pricing.entity.PrcRatePublished;

import java.util.List;

/**
 * 运价协议草稿、重叠检测、精确版本 Diff、审批发布（3 表读模型）与删除治理服务接口。
 *
 * @author Omni-Stack Team
 */
public interface PricingAgreementService {

    /** 分页查询运价协议列表 */
    PageResult<PrcAgreement> pageAgreements(int pageNum, int pageSize, String pricingMeth,
                                            String salesPolicyCode, String status, String keyword);

    /** 查询协议完整详情（含航线、价格矩阵、多期有效期与基准价绑定） */
    PricingAgreementDtos.AgreementDetailVO getAgreementDetail(Long id);

    /** 新增或更新协议草稿（校验 365 天有效期、IS_ALL_IN 解耦、基准价必填 salesPolicyCodeList） */
    PricingAgreementDtos.AgreementDetailVO saveDraft(Long id, PricingAgreementDtos.AgreementSaveRequest request);

    /** 复制既有协议生成新草稿（自动分配新协议号） */
    PricingAgreementDtos.AgreementDetailVO copyAgreement(Long sourceId);

    /** 提交前重叠协议检测（归一化“过期_”前缀并给出自动截断建议） */
    PricingAgreementDtos.OverlapCheckResult checkOverlaps(Long agreementId);

    /** 两个协议版本的精度安全绿红 Diff（零 ×100 失真，支持 WEIGHTLEVEL/MDBL/DBSY 等全计价方式） */
    PricingAgreementDtos.AgreementDiffResult diffAgreements(Long baseAgreementId, Long targetAgreementId);

    /** 未提审草稿直接删除（已发布协议直接删除将被 409 拦截，须走审批删除） */
    void deleteDraftDirectly(Long id);

    /** 提交协议进入 omni-workflow 审批流 */
    PricingAgreementDtos.AgreementDetailVO submitForApproval(Long id);

    /** 已发布协议提交删除审批（写入 prc_agreement_delete 并启动 PRICING_AGREEMENT_DELETE 流程） */
    PricingAgreementDtos.AgreementDeleteVO submitDeleteApproval(Long id, String reason);

    /** 查询已发布协议删除申请列表 */
    List<PricingAgreementDtos.AgreementDeleteVO> listDeleteRequests(Long agreementId);

    /** 工作流审批完成回调：发布协议至 3 表读模型或驳回回草稿（以 publishTime != null 幂等防重） */
    PricingAgreementDtos.PublishedSummaryVO handlePublishWorkflowCompleted(Long agreementId, String result, boolean autoTruncate);

    /** 工作流删除审批完成回调：下线 3 表发布读模型并释放分组引用 */
    void handleDeleteWorkflowCompleted(Long deleteId, String result);

    /** 查询指定协议对应的已发布读模型行（便于核验与诊断下钻） */
    List<PrcRatePublished> listPublishedRows(Long agreementId);
}
