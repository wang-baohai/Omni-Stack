package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.List;

/** 复用 SRM 的权威供应商摘要。 */
@FeignClient(name = "omni-srm", contextId = "financeOpeningSupplier",
        configuration = MasterInventoryIdentityClient.InternalAuth.class)
public interface OpeningSupplierClient {

    /** 查询当前租户内清单引用的供应商。 */
    @PostMapping("/api/internal/supplier/batch")
    R<List<Supplier>> suppliers(@RequestHeader("X-Tenant-Id") Long tenantId, @RequestBody Lookup lookup);

    /** 当前租户内的供应商清单。 */
    record Lookup(Long tenantId, List<Long> supplierIds) {
    }

    /** 期初所需供应商摘要。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Supplier(Long id, String status) {
    }
}
