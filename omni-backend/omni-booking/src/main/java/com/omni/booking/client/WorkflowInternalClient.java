package com.omni.booking.client;

import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 工作流服务（omni-workflow）跨服务内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-workflow", contextId = "bookingWorkflowInternalClient",
        configuration = BookingInternalFeignConfig.class)
public interface WorkflowInternalClient {

    @GetMapping("/api/internal/workflow/model-version/current")
    R<InternalServiceContracts.WorkflowModelVersionDTO> getCurrentPublishedModelVersion(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestParam("category") String category);

    @PostMapping("/api/internal/workflow/process-instance/start")
    R<InternalServiceContracts.WorkflowStartResponse> start(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestBody InternalServiceContracts.WorkflowStartRequest request);

    @PostMapping("/api/internal/workflow/task/assignment/validate")
    R<InternalServiceContracts.WorkflowAssignmentResponse> validateAssignment(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestBody InternalServiceContracts.WorkflowAssignmentRequest request);
}
