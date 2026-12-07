package com.omni.finance.service;

import com.omni.common.core.result.PageResult;
import com.omni.finance.dto.TaxReceiptDtos;

import java.util.List;

/** 受控接收并核对来源行的外部票据。 */
public interface TaxReceiptService {
    /** 保存原票据和实际核对状态。 */
    TaxReceiptDtos.View receive(TaxReceiptDtos.Import request);

    /** 分页查询当前账簿票据。 */
    PageResult<TaxReceiptDtos.View> page(long page, long size, String status);

    /** 读取原票据版本的内容冲突。 */
    List<TaxReceiptDtos.View> conflicts(Long receiptId);
}
