package com.omni.hr.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.core.workflow.HrLeaveApprovalIntent;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;

/**
 * Workflow 内部启动客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-workflow", contextId = "hrWorkflowStart",
        configuration = HrWorkflowClient.FeignSupport.class)
public interface HrWorkflowClient {

    /**
     * 幂等启动休假审批。
     *
     * @param tenantId 租户
     * @param request 启动请求
     * @return 启动响应
     */
    @PostMapping("/api/internal/workflow/process-instance/start")
    R<StartResponse> start(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestBody StartRequest request);

    /** 查询当前租户可用于新申请的正式休假模型。 */
    @GetMapping("/api/internal/workflow/model-version/current")
    R<PublishedModel> currentModel(@RequestHeader("X-Tenant-Id") Long tenantId,
                                  @RequestParam("category") String category);

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignSupport {
        /**
         * 注入服务间共享令牌。
         *
         * @param properties 服务身份配置
         * @param factory 内部请求头工厂
         * @return 请求拦截器
         */
        @Bean
        public RequestInterceptor hrWorkflowInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }

    /** 启动请求。 */
    @Data
    class StartRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String requestId;
        private Long tenantId;
        private Long modelVersionId;
        private String businessType;
        private String businessKey;
        private Long startUserId;
        private String startUserName;
        private String title;
        private HrLeaveApprovalIntent leaveApproval;
    }

    /** 启动响应。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class StartResponse implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String processInstanceId;
        private String requestId;
        private String businessType;
        private String businessKey;
        private boolean replayed;
    }

    /** 发布目录提供的最小模型信息。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PublishedModel(Long id, String modelKey, String category, String status) {
    }

    /** 流程完成事件。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ProcessCompletedEvent implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String eventId;
        private String eventType;
        private String producer;
        private Long tenantId;
        private String businessType;
        private String businessKey;
        private String processInstanceId;
        private String result;
        private HrLeaveApprovalIntent.Receipt leaveApproval;
    }
}
