package com.omni.finance.job;

import com.omni.common.job.SystemJobMeta;
import com.omni.finance.entity.FinCreditReconciliationLog;
import com.omni.finance.service.CreditReconciliationService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 信控定时对账巡检任务处理器。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class CreditReconciliationJobHandler {

    private final CreditReconciliationService creditReconciliationService;

    /** 遍历启用资金池执行信控对账。 */
    @XxlJob("creditReconciliationJobHandler")
    @SystemJobMeta(
            name = "信控对账巡检",
            description = "比对各信控池冻结/占用与销售未开票净额、AR 未清余额，落盘对账日志并告警差额",
            defaultCron = "0 0 3 * * ?"
    )
    public void reconcile() {
        List<FinCreditReconciliationLog> logs = creditReconciliationService.reconcileAll();
        long critical = logs.stream().filter(log -> "CRITICAL".equals(log.getAlertLevel())).count();
        XxlJobHelper.log("信控对账巡检完成: pools={}, critical={}", logs.size(), critical);
        if (critical > 0) {
            XxlJobHelper.handleFail("信控对账发现 " + critical + " 个资金池存在差额");
        } else {
            XxlJobHelper.handleSuccess("信控对账巡检通过");
        }
    }
}
