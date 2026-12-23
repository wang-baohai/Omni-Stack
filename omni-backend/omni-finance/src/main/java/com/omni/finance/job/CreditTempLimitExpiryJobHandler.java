package com.omni.finance.job;

import com.omni.common.job.SystemJobMeta;
import com.omni.finance.service.CreditControlService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 信控临时额度到期回收任务处理器。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class CreditTempLimitExpiryJobHandler {

    private final CreditControlService creditControlService;

    /** 扫描到期临时额度并原子清零。 */
    @XxlJob("creditTempLimitExpiryJobHandler")
    @SystemJobMeta(
            name = "信控临时额度到期回收",
            description = "扫描 temp_limit 已过期的资金池并清零，写入 TEMP_EXPIRE 流水",
            defaultCron = "0 */10 * * * ?"
    )
    public void expire() {
        int expired = creditControlService.expireTempLimits();
        XxlJobHelper.log("信控临时额度到期回收完成: expired={}", expired);
        XxlJobHelper.handleSuccess("临时额度到期回收 " + expired + " 个资金池");
    }
}
