package com.omni.master.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

/**
 * 客商审批使用的 Workflow 内部客户端（不引入 Flowable/omni-common-workflow）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-workflow", contextId = "masterWorkflowClient",
        configuration = MasterWorkflowClient.FeignSupport.class)
public interface MasterWorkflowClient {

    /**
     * 启动流程实例。
     *
     * @param tenantId 租户 ID
     * @param request  启动请求
     * @return 启动响应
     */
    @PostMapping("/api/internal/workflow/process-instance/start")
    R<StartResponse> start(@RequestHeader("X-Tenant-Id") Long tenantId, @RequestBody StartRequest request);

    /**
     * 查询流程分类当前已发布版本。
     *
     * @param tenantId 租户 ID
     * @param category 流程分类
     * @return 已发布模型版本
     */
    @GetMapping("/api/internal/workflow/model-version/current")
    R<PublishedModel> currentModel(@RequestHeader("X-Tenant-Id") Long tenantId,
                                   @RequestParam("category") String category);

    /** 流程启动请求。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class StartRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 请求幂等键。 */
        private String requestId;
        /** 租户 ID。 */
        private Long tenantId;
        /** 流程模型版本 ID。 */
        private Long modelVersionId;
        /** 业务类型。 */
        private String businessType;
        /** 业务主键。 */
        private String businessKey;
        /** 发起人用户 ID。 */
        private Long startUserId;
        /** 发起人用户名。 */
        private String startUserName;
        /** 标题。 */
        private String title;
        /** 流程变量。 */
        private Map<String, Object> variables;
    }

    /** 流程启动响应。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class StartResponse implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String requestId;
        private String processInstanceId;
        private String businessType;
        private String businessKey;
        private boolean replayed;
    }

    /** 已发布模型版本。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class PublishedModel implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String modelKey;
        private String category;
        private String status;
    }

    /** 流程完成事件。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ProcessCompletedEvent implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String eventId;
        private String eventType;
        private Long tenantId;
        private String businessType;
        private String businessKey;
        private String processInstanceId;
        private String result;
        private String producer;
    }

    /** Feign 内部认证配置（非全局 @Configuration，仅作用于本客户端子上下文）。 */
    class FeignSupport {
        /**
         * 注入服务间共享令牌。
         *
         * @param properties 服务身份配置
         * @param factory    请求头工厂
         * @return 拦截器
         */
        @Bean
        public RequestInterceptor masterWorkflowInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
