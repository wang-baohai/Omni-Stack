package com.omni.pricing.job;

import com.omni.common.job.ParamDef;
import com.omni.common.job.SystemJobMeta;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.service.PricingSpecialTariffService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;

/**
 * 销售指导价分位数自动滚动生成定时任务（@XxlJob + @SystemJobMeta 双注解）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GuideGenerateJobHandler {

    private final PricingSpecialTariffService specialTariffService;

    /**
     * 按租户滚动生成新一期销售指导价并收口旧有效期（expireDate = effectiveDate - 1）。
     */
    @XxlJob("guideGenerateJobHandler")
    @SystemJobMeta(
            name = "销售指导价自动滚动生成",
            description = "根据 prc_guide_gen_config 分位数配置，基于历史已发布运价滚动生成新一期指导价并自动收口旧版有效期",
            defaultCron = "0 30 1 1 * ?",
            params = {
                    @ParamDef(name = "tenantId", label = "租户ID", type = "number", defaultValue = "1", required = false),
                    @ParamDef(name = "effectiveDate", label = "新期生效日(yyyy-MM-dd)", type = "string", defaultValue = "", required = false)
            }
    )
    public void execute() {
        String rawParam = XxlJobHelper.getJobParam();
        Long tenantId = 1L;
        LocalDate effectiveDate = LocalDate.now();
        if (StringUtils.hasText(rawParam)) {
            String trimmed = rawParam.trim();
            if (trimmed.contains("effectiveDate=")) {
                for (String kv : trimmed.split("[,&;]")) {
                    String[] parts = kv.split("=");
                    if (parts.length == 2) {
                        if ("tenantId".equalsIgnoreCase(parts[0].trim())) {
                            tenantId = Long.parseLong(parts[1].trim());
                        } else if ("effectiveDate".equalsIgnoreCase(parts[0].trim()) && StringUtils.hasText(parts[1])) {
                            effectiveDate = LocalDate.parse(parts[1].trim());
                        }
                    }
                }
            } else if (trimmed.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                effectiveDate = LocalDate.parse(trimmed);
            }
        }
        runForTenant(tenantId, effectiveDate);
    }

    /** 供单测与手工调度直接调用的租户执行入口 */
    public PricingSpecialDtos.GuideGenerateSummary runForTenant(Long tenantId, LocalDate effectiveDate) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "xxl-job-guide-gen"));
        try {
            PricingSpecialDtos.GuideGenerateSummary summary = specialTariffService.generateGuideRates(effectiveDate);
            log.info("销售指导价自动滚动生成完成: tenantId={}, period={}, generated={}, closedPrevious={}",
                    tenantId, summary.periodCode(), summary.generatedCount(), summary.closedPreviousCount());
            return summary;
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
