package com.omni.finance.service;

import com.omni.finance.dto.TaxReceiptDtos;

/** 将满足受控条件的正向票据接入往来与总账。 */
public interface TaxReceiptPostingService {
    /** 以票据为单位登记来源订单子账并原子地生成唯一凭证。 */
    TaxReceiptDtos.Posted post(Long id, TaxReceiptDtos.Post command);
}
