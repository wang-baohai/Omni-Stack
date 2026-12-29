package com.omni.pricing.client;

import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingAgreementDtos;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 工作流服务（omni-workflow）内部 Feign 客户端（零 Flowable 侵入）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-workflow", contextId = "pricingWorkflowClient",
        configuration = PricingInternalFeignConfig.class)
public interface PricingWorkflowClient {

    /** 查询指定业务分类当前已发布的流程模型版本 */
    @GetMapping("/api/internal/workflow/model-version/current")
    R<PricingAgreementDtos.WorkflowModelVersionDTO> getCurrentPublishedModelVersion(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestParam("category") String category);

    /** 启动流程实例（带幂等 requestId） */
    @PostMapping("/api/internal/workflow/process-instance/start")
    R<PricingAgreementDtos.WorkflowStartResponse> start(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestBody PricingAgreementDtos.WorkflowStartRequest request);
}
