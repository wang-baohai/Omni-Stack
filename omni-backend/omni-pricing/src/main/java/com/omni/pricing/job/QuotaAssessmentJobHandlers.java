package com.omni.pricing.job;

import com.omni.common.job.ParamDef;
import com.omni.common.job.SystemJobMeta;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingQuotaEnhancedDtos;
import com.omni.pricing.entity.PrcPenaltyRecord;
import com.omni.pricing.service.QuotaAssessmentService;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 考核量航班动态调整与到期达成率/空舱违约金定时任务（@XxlJob + @SystemJobMeta 双注解）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QuotaAssessmentJobHandlers {

    private final QuotaAssessmentService assessmentService;

    /** 航班动态考核量重算任务 */
    @XxlJob("quotaFlightAdjustJobHandler")
    @SystemJobMeta(
            name = "考核量航班动态重算",
            description = "重算所有活跃考核周期的市场/财务/订舱三口径达成率",
            defaultCron = "0 0 2 * * ?",
            params = {
                    @ParamDef(name = "tenantId", label = "租户ID", type = "number", defaultValue = "1", required = false)
            }
    )
    public void executeFlightAdjust() {
        runFlightAdjustForTenant(1L);
    }

    /** 到期考核清算与空舱违约金自动生成任务 */
    @XxlJob("quotaCheckCalcJobHandler")
    @SystemJobMeta(
            name = "考核量到期清算与空舱违约金生成",
            description = "按最近30天窗口核验到期协议达成率并自动生成空舱违约金账单",
            defaultCron = "0 30 2 1 * ?",
            params = {
                    @ParamDef(name = "tenantId", label = "租户ID", type = "number", defaultValue = "1", required = false)
            }
    )
    public void executeCheckCalc() {
        runCheckCalcForTenant(1L, LocalDate.now().minusDays(30), LocalDate.now());
    }

    /** 供单测调用：执行周期达成率重算 */
    public int runFlightAdjustForTenant(Long tenantId) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "xxl-job-quota-adjust"));
        try {
            int count = assessmentService.recalculateAllPeriodAchievements();
            log.info("考核量周期达成率重算完成: tenantId={}, updatedPeriods={}", tenantId, count);
            return count;
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    /** 供单测调用：执行到期违约金清算 */
    public List<PrcPenaltyRecord> runCheckCalcForTenant(Long tenantId, LocalDate start, LocalDate end) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "xxl-job-quota-check"));
        try {
            PricingQuotaEnhancedDtos.PenaltyGenerateRequest req = new PricingQuotaEnhancedDtos.PenaltyGenerateRequest();
            req.setStartDate(start);
            req.setEndDate(end);
            List<PrcPenaltyRecord> bills = assessmentService.generatePenaltyBills(req);
            log.info("考核量到期违约金清算完成: tenantId={}, generatedBills={}", tenantId, bills.size());
            return bills;
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
