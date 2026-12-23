package com.omni.crm.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import feign.codec.Decoder;
import feign.optionals.OptionalDecoder;
import lombok.Data;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.support.FeignHttpMessageConverters;
import org.springframework.cloud.openfeign.support.ResponseEntityDecoder;
import org.springframework.cloud.openfeign.support.SpringDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;

/**
 * Master 主数据内部客户端（CRM 引用校验专用）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-master", contextId = "crmMasterReferenceClient",
        configuration = MasterInternalClient.FeignConfig.class)
public interface MasterInternalClient {

    /**
     * 按来源键解析映射。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param domain         来源域
     * @param type           来源类型
     * @param sourceId       来源 ID
     * @return 来源映射
     */
    @GetMapping("/api/internal/master/source-mappings/resolve")
    R<SourceMapping> resolve(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("domain") String domain,
            @RequestParam("type") String type,
            @RequestParam("sourceId") String sourceId);

    /**
     * 统计伙伴下游在途引用数量。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param partnerId      伙伴 ID
     * @return 引用总数
     */
    @GetMapping("/api/internal/master/partners/{id}/active-reference-count")
    R<Long> activeReferenceCount(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("id") Long partnerId);

    /** 来源映射摘要。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class SourceMapping implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 目标类型。 */
        private String targetType;
        /** 目标 ID。 */
        private Long targetId;
        /** 映射状态。 */
        private String status;
    }

    /** Feign 内部认证配置。 */
    class FeignConfig {

        /**
         * 注入服务间认证头。
         *
         * @param properties 服务身份配置
         * @param factory    请求头工厂
         * @return 拦截器
         */
        @Bean
        public RequestInterceptor crmMasterTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }

        /**
         * 预先装载 Feign 消息转换器，规避首次并发响应解码竞态。
         *
         * @param messageConverters Feign 消息转换器提供器
         * @return 响应解码器
         */
        @Bean
        public Decoder crmMasterFeignDecoder(ObjectProvider<FeignHttpMessageConverters> messageConverters) {
            messageConverters.getObject().getConverters();
            return new OptionalDecoder(new ResponseEntityDecoder(new SpringDecoder(messageConverters)));
        }
    }
}
