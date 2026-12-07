package com.omni.finance.client;

import com.omni.common.core.finance.AssetOpeningContracts;
import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/** 固定资产财务期初读取 Asset 的实物来源。 */
@FeignClient(name = "omni-asset", contextId = "financeFixedAssetOpening",
        configuration = MasterInventoryIdentityClient.InternalAuth.class)
public interface FixedAssetOpeningClient {

    /** 查询已登记的同租户实物期初卡。 */
    @GetMapping("/api/internal/asset/opening-cards/{id}")
    R<AssetOpeningContracts.Card> card(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @PathVariable("id") Long id);
}
