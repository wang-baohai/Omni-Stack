package com.omni.asset.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/** 实物切换复用 Master 法人及办理范围。 */
@FeignClient(name = "omni-master", contextId = "assetOpeningMaster",
        configuration = SrmInternalClient.FeignConfig.class)
public interface AssetOpeningMasterClient {

    /** 查询指定租户内的法人编码、本位币及状态。 */
    @GetMapping("/api/internal/master/legal-entities/{id}/summary")
    R<LegalEntity> summary(@RequestHeader("X-Tenant-Id") Long headerTenantId, @RequestParam("tenantId") Long tenantId,
                           @PathVariable("id") Long id);

    /** 判断该用户可否办理指定法人业务。 */
    @GetMapping("/api/internal/master/legal-entities/{id}/access")
    R<Boolean> access(@RequestHeader("X-Tenant-Id") Long headerTenantId, @RequestParam("tenantId") Long tenantId,
                      @RequestParam("userId") Long userId, @PathVariable("id") Long id);

    /** 资产期初所需的法人身份。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record LegalEntity(Long id, Long tenantId, String entityCode, String baseCurrency, Integer status) {
    }
}
