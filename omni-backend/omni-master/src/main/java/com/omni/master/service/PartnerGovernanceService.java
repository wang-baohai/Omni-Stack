package com.omni.master.service;

import com.omni.master.client.MasterWorkflowClient;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;

import java.util.List;

/**
 * 客商治理服务：变更草稿提交、精准重审判定、财务补录、Workflow 回调合入、撤回与独立黑名单命令。
 *
 * @author Omni-Stack Team
 */
public interface PartnerGovernanceService {

    /**
     * 提交客商变更：命中敏感字段或准入策略时生成变更草稿单并启动审批，免审批时直接生效并写 Diff 审计。
     *
     * @param partnerId 伙伴 ID
     * @param request   变更请求
     * @return 提交结果（直接生效或已提交审批）
     */
    MasterViews.PartnerChangeSubmitVO submitChange(Long partnerId, MasterRequests.PartnerChangeSubmitRequest request);

    /**
     * 查询变更单列表。
     *
     * @param partnerId 伙伴 ID，可空
     * @return 变更单列表
     */
    List<MasterViews.PartnerChangeRequestVO> listRequests(Long partnerId);

    /**
     * 查询变更单详情。
     *
     * @param id 变更单 ID
     * @return 变更单视图
     */
    MasterViews.PartnerChangeRequestVO getRequest(Long id);

    /**
     * 财务审阶段补录财务核算码、付款条件与客商类型。
     *
     * @param id      变更单 ID
     * @param request 补录请求
     * @return 更新后的变更单
     */
    MasterViews.PartnerChangeRequestVO financeSupplement(Long id, MasterRequests.PartnerFinanceSupplementRequest request);

    /**
     * 消费 Workflow 流程完成事件：APPROVED 时同事务原子合入生效主档、法人绑定与外部编码并写字段级 Diff。
     *
     * @param event 流程完成事件
     */
    void completeWorkflow(MasterWorkflowClient.ProcessCompletedEvent event);

    /**
     * 撤回/取消待审批变更单。
     *
     * @param id     变更单 ID
     * @param reason 撤回原因
     * @return 更新后的变更单
     */
    MasterViews.PartnerChangeRequestVO cancel(Long id, String reason);

    /**
     * 查询客商字段级变更日志。
     *
     * @param partnerId 伙伴 ID
     * @return 变更日志列表
     */
    List<MasterViews.PartnerChangeLogVO> listChangeLogs(Long partnerId);

    /**
     * 独立拉黑命令（仅操作 blacklisted 开关，不改变 approval/business 状态）。
     *
     * @param partnerId 伙伴 ID
     * @param request   拉黑请求
     * @return 伙伴视图
     */
    MasterViews.PartnerVO blacklist(Long partnerId, MasterRequests.PartnerBlacklistRequest request);

    /**
     * 独立解禁命令（仅清除 blacklisted，还原原业务状态）。
     *
     * @param partnerId 伙伴 ID
     * @param request   版本请求
     * @return 伙伴视图
     */
    MasterViews.PartnerVO restoreBlacklist(Long partnerId, MasterRequests.VersionRequest request);
}
