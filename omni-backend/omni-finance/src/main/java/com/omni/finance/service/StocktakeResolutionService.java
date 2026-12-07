package com.omni.finance.service;

import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.dto.StocktakeResolutionDtos;

import java.time.LocalDate;
import java.util.List;

/** 盘点原因审批及其受控重分类服务。 */
public interface StocktakeResolutionService {

    /** 查看当前处置及审批回执。 */
    StocktakeResolutionDtos.View current(ServiceRequestIdentity actor, Long pendingId);

    /** 查看该待处理方向及指定日期的获批原因。 */
    List<StocktakeResolutionDtos.Reason> reasons(ServiceRequestIdentity actor, Long pendingId, LocalDate postingDate);

    /** 冻结申请并启动专用审批；同动作接续原流程。 */
    StocktakeResolutionDtos.View submit(ServiceRequestIdentity actor, Long pendingId, StocktakeResolutionDtos.Submit request);

    /** 使用同一申请重试已批准但未过账的处置。 */
    StocktakeResolutionDtos.View retry(ServiceRequestIdentity actor, Long pendingId, String actionId);

    /** 处理实际完成回执并推进本地账务。 */
    void complete(StocktakeResolutionDtos.Completion event);
}
