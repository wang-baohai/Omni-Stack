package com.omni.finance.service;

import com.omni.finance.dto.SubledgerOpeningDtos;

/** 财务期初未清导入与回执。 */
public interface SubledgerOpeningService {

    /** 核对原总账凭证后一次性导入本位币的未清应收应付。 */
    SubledgerOpeningDtos.Receipt importOpenItems(SubledgerOpeningDtos.ImportCmd command);

    /** 读取原总账控制额和同一批次的未清导入回执。 */
    SubledgerOpeningDtos.Receipt receipt(String batchKey);
}
