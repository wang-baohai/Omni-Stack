package com.omni.workflow.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** 付款流程校验真实法人及作用域使用的主数据接口。 */
@FeignClient(name = "omni-master", contextId = "workflowPaymentApprovalMaster",
        configuration = AuthInternalClient.FeignConfig.class)
public interface PaymentApprovalMasterClient {

    /**
     * 读取已登记法人的状态和业务范围。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户查询参数
     * @param legalEntityId 法人 ID
     * @return 主数据法人摘要
     */
    @GetMapping("/api/internal/master/legal-entities/{id}/summary")
    R<LegalEntity> summary(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                           @RequestParam("tenantId") Long tenantId,
                           @PathVariable("id") Long legalEntityId);

    /**
     * 查验当前用户的法人访问权限。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户查询参数
     * @param legalEntityId 法人 ID
     * @param userId 用户 ID
     * @return 用户是否获得授权
     */
    @GetMapping("/api/internal/master/legal-entities/{id}/access")
    R<Boolean> access(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                      @RequestParam("tenantId") Long tenantId,
                      @PathVariable("id") Long legalEntityId,
                      @RequestParam("userId") Long userId);

    /** 付款审批所需的法人定义。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record LegalEntity(Long tenantId, String entityCode, Integer status, List<Scope> scopes) {
    }

    /** 业务范围编码。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Scope(String scopeCode) {
    }
}
