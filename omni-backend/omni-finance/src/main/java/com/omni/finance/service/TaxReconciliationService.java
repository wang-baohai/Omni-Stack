package com.omni.finance.service;

import com.omni.finance.dto.TaxReconciliationDtos;

/** 以授权批次清单核对本账簿票据和实际入账凭证。 */
public interface TaxReconciliationService {
    /** 在一致的只读视图中汇总并返回逐笔差异。 */
    TaxReconciliationDtos.Report preview(TaxReconciliationDtos.Preview batch);
}
