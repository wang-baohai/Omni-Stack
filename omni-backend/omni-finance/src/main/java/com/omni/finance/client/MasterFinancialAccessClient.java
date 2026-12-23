package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import feign.FeignException;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/** Finance 对付款岗位的法人授权校验客户端。 */
@FeignClient(name = "omni-master", contextId = "financeMasterFinancialAccess",
        configuration = MasterInventoryIdentityClient.InternalAuth.class)
public interface MasterFinancialAccessClient {

    /**
     * 查询用户在财务范围内可办理业务的法人身份。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户查询参数
     * @param userId 可信用户 ID
     * @param legalEntityCode 法人编码
     * @return 已授权的完整法人身份
     */
    @GetMapping("/api/internal/master/legal-entities/financial-access")
    R<Identity> access(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                       @RequestParam("tenantId") Long tenantId,
                       @RequestParam("userId") Long userId,
                       @RequestParam("legalEntityCode") String legalEntityCode);

    /**
     * 查询当前用户已授权访问的全部启用法人编码列表（供信控数据权限拦截器使用）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户查询参数
     * @param userId         可信用户 ID
     * @return 授权法人编码列表
     */
    @GetMapping("/api/internal/master/legal-entities/authorized-codes")
    R<java.util.List<String>> authorizedCodes(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                                              @RequestParam("tenantId") Long tenantId,
                                              @RequestParam("userId") Long userId);

    /** 核对用户可办理该法人的付款并返回权威法人 ID。 */
    default Long requireScope(Long tenantId, Long userId, String entityCode) {
        try {
            R<Identity> response = access(tenantId, tenantId, userId, entityCode);
            if (response != null && response.getCode() == 403) {
                throw new BusinessException(403, "当前用户无权办理该法人的付款");
            }
            Identity scope = response == null ? null : response.getData();
            if (response == null || response.getCode() != 200 || scope == null
                    || scope.legalEntityId() == null || !tenantId.equals(scope.tenantId())
                    || !entityCode.equals(scope.legalEntityCode())) {
                throw new BusinessException(503, "付款法人的授权暂时无法核实");
            }
            return scope.legalEntityId();
        } catch (FeignException.Forbidden exception) {
            throw new BusinessException(403, "当前用户无权办理该法人的付款");
        } catch (FeignException exception) {
            throw new BusinessException(503, "付款法人的授权暂时无法核实");
        }
    }

    /** 已核实的财务法人。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Identity(Long tenantId, Long legalEntityId, String legalEntityCode) {
    }
}
