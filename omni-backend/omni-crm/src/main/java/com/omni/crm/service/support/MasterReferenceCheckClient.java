package com.omni.crm.service.support;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.crm.client.MasterInternalClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * CRM 客户删除前的可选主数据引用校验。
 * <p>启用时通过 Master 汇总销售在途单据与财务未清应收，主数据不可用或返回异常时失败关闭（503）；
 * 独立 CRM 预设未部署 Master 时，需显式配置 {@code omni.crm.master-reference-check.enabled=false}。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MasterReferenceCheckClient {

    private static final String MASTER_UNAVAILABLE_MESSAGE = "客商主数据服务暂时不可用，无法校验客户引用";

    private final MasterInternalClient masterInternalClient;

    /** 是否启用主数据引用校验。 */
    @Value("${omni.crm.master-reference-check.enabled:true}")
    private boolean enabled = true;

    /**
     * 校验客户在主数据下游是否存在在途单据或未清应收，存在时拒绝删除。
     *
     * @param customerId 客户 ID
     */
    public void requireNoActiveReferences(Long customerId) {
        if (!enabled) {
            return;
        }
        if (masterInternalClient == null) {
            throw new BusinessException(503, MASTER_UNAVAILABLE_MESSAGE);
        }
        Long tenantId = ServiceIdentityContext.requireTenantId();
        R<MasterInternalClient.SourceMapping> mapping;
        try {
            mapping = masterInternalClient.resolve(
                    tenantId, tenantId, "CRM", "CUSTOMER", String.valueOf(customerId));
        } catch (FeignException exception) {
            log.warn("主数据来源映射查询失败，拒绝删除客户: customerId={}, message={}",
                    customerId, exception.getMessage());
            throw new BusinessException(503, MASTER_UNAVAILABLE_MESSAGE);
        }
        if (mapping == null) {
            throw new BusinessException(503, MASTER_UNAVAILABLE_MESSAGE);
        }
        // Master 在无有效来源映射时通过全局异常处理器返回 HTTP 200 + R.code=404，视为未建映射无需拦截。
        if (mapping.getCode() == 404) {
            return;
        }
        if (mapping.getCode() != 200 || mapping.getData() == null) {
            throw new BusinessException(503, MASTER_UNAVAILABLE_MESSAGE);
        }
        MasterInternalClient.SourceMapping data = mapping.getData();
        if (!"PARTNER".equals(data.getTargetType())) {
            return;
        }
        if (data.getTargetId() == null) {
            throw new BusinessException(503, MASTER_UNAVAILABLE_MESSAGE);
        }
        R<Long> countResponse;
        try {
            countResponse = masterInternalClient.activeReferenceCount(
                    tenantId, tenantId, data.getTargetId());
        } catch (FeignException exception) {
            log.warn("主数据引用计数查询失败，拒绝删除客户: customerId={}, partnerId={}, message={}",
                    customerId, data.getTargetId(), exception.getMessage());
            throw new BusinessException(503, MASTER_UNAVAILABLE_MESSAGE);
        }
        if (countResponse == null || countResponse.getCode() != 200 || countResponse.getData() == null) {
            throw new BusinessException(503, MASTER_UNAVAILABLE_MESSAGE);
        }
        if (countResponse.getData() > 0) {
            throw new BusinessException(409, "客户在销售或财务仍存在在途单据/未清应收，不能删除");
        }
    }
}
