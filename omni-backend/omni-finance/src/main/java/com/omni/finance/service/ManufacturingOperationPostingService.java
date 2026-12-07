package com.omni.finance.service;

import com.omni.finance.dto.LedgerDtos;

/** 制造工序吸收成本的账务入口。 */
public interface ManufacturingOperationPostingService {

    /** 验证工时快照和生效科目后按原工序生成或查询凭证。 */
    LedgerDtos.VoucherView post(Long tenantId, LedgerDtos.ManufacturingOperationCost operation);
}
