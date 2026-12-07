package com.omni.asset.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;

/**
 * Finance 固定资产核销内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-finance", contextId = "assetFinanceAssetClient",
        configuration = FinanceAssetClient.FeignConfig.class)
public interface FinanceAssetClient {

    /**
     * 资产盘点缺失核销。
     *
     * @param tenantIdHeader 租户请求头
     * @param tenantId 租户参数
     * @param request 核销请求
     * @return 处置视图
     */
    @PostMapping("/api/internal/finance/fixed-assets/write-off")
    R<WriteOffView> writeOff(
            @RequestHeader("X-Tenant-Id") Long tenantIdHeader,
            @RequestParam("tenantId") Long tenantId,
            @RequestBody WriteOffRequest request);

    /** 核销请求。 */
    class WriteOffRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String sourceActionId;
        private Long assetRefId;
        private String reason;

        public String getSourceActionId() { return sourceActionId; }
        public void setSourceActionId(String sourceActionId) { this.sourceActionId = sourceActionId; }
        public Long getAssetRefId() { return assetRefId; }
        public void setAssetRefId(Long assetRefId) { this.assetRefId = assetRefId; }
        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
    }

    /** 核销结果。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class WriteOffView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long fixedAssetId;
        private String disposalActionId;
        private String gainLoss;
        private Long voucherId;
        private String status;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getFixedAssetId() { return fixedAssetId; }
        public void setFixedAssetId(Long fixedAssetId) { this.fixedAssetId = fixedAssetId; }
        public String getDisposalActionId() { return disposalActionId; }
        public void setDisposalActionId(String disposalActionId) {
            this.disposalActionId = disposalActionId;
        }
        public String getGainLoss() { return gainLoss; }
        public void setGainLoss(String gainLoss) { this.gainLoss = gainLoss; }
        public Long getVoucherId() { return voucherId; }
        public void setVoucherId(Long voucherId) { this.voucherId = voucherId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignConfig {
        /**
         * 注入内部服务令牌。
         *
         * @param properties 服务身份配置
         * @param factory 内部请求头工厂
         * @return 请求拦截器
         */
        @Bean
        public RequestInterceptor assetFinanceInternalInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
