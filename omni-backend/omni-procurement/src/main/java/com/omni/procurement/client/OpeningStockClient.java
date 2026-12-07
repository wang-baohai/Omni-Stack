package com.omni.procurement.client;

import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** 采购切换复用 Master 的法人、可入库 SKU 及基本单位核对。 */
@FeignClient(name = "omni-master", contextId = "procurementOpeningStock",
        configuration = SrmInternalClient.FeignConfig.class)
public interface OpeningStockClient {

    /** 核对本租户的法人及采购剩余量对应的库存身份。 */
    @GetMapping("/api/internal/master/inventory-opening-scope")
    R<InventoryOpeningContracts.MasterScope> scope(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("skuCodes") List<String> skuCodes);
}
