package com.omni.finance.service;

import com.omni.finance.dto.FixedAssetOpeningDtos;

/** 固定资产期初清单与已过账总账凭证的集中核对。 */
public interface FixedAssetOpeningService {

    /** 按期初总账批次登记实物卡明细，保存控制金额。 */
    FixedAssetOpeningDtos.Receipt importOpening(FixedAssetOpeningDtos.ImportCmd command);

    /** 查询指定期初总账批次下的固定资产回执。 */
    FixedAssetOpeningDtos.Receipt receipt(String batchKey);
}
