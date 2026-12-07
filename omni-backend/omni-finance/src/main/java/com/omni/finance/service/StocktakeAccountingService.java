package com.omni.finance.service;

import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.dto.StocktakeAccountingView;

/** 财务盘点待处理子账的受权查询。 */
public interface StocktakeAccountingService {

    /** 查询当前用户获授权账簿下的盘点首证和未处置金额。 */
    PageResult<StocktakeAccountingView> page(ServiceRequestIdentity actor, String ledgerCode, String periodCode,
                                            String throughPeriod, String sourceActionId, int page, int size);
}
