package com.omni.booking.client;

import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * CRM 客户评级（omni-crm）跨服务内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-crm", contextId = "bookingCrmRatingInternalClient",
        configuration = BookingInternalFeignConfig.class)
public interface CrmRatingInternalClient {

    @GetMapping("/api/internal/crm/customer-rating/query")
    R<InternalServiceContracts.CustomerRatingDTO> queryRating(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("agentSixCode") String agentSixCode,
            @RequestParam("stationCode") String stationCode,
            @RequestParam("di") String di);
}
