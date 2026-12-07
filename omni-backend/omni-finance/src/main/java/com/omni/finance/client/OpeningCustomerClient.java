package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** 复用 Master 的权威客户摘要。 */
@FeignClient(name = "omni-master", contextId = "financeOpeningCustomer",
        configuration = MasterInventoryIdentityClient.InternalAuth.class)
public interface OpeningCustomerClient {

    /** 读取当前租户内的客户编码、状态和角色。 */
    @GetMapping("/api/internal/master/partners/{id}/summary")
    R<Customer> partner(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                        @RequestParam("tenantId") Long tenantId, @PathVariable("id") Long id);

    /** 期初所需客户摘要。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Customer(Long id, Integer status, List<String> roles) {
    }
}
