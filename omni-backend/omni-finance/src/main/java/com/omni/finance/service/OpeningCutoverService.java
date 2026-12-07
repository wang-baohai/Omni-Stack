package com.omni.finance.service;

import com.omni.finance.dto.OpeningCutoverDtos;

/** 账簿期初切换冻结与启用。 */
public interface OpeningCutoverService {

    /** 登记批准的切换窗口并冻结正常过账。 */
    OpeningCutoverDtos.View begin(OpeningCutoverDtos.BeginCmd command);

    /** 查询指定切换窗口及其已保存的核对结果。 */
    OpeningCutoverDtos.View get(String cutoverKey);

    /** 用当前权威回执核对已批准清单，适用时同时启用正常过账。 */
    OpeningCutoverDtos.View review(String cutoverKey, OpeningCutoverDtos.Manifest manifest, boolean activate);
}
