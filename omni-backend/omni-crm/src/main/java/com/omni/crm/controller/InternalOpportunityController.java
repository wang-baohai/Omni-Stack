package com.omni.crm.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.crm.dto.OpportunityInternalSummary;
import com.omni.crm.entity.CrmOpportunity;
import com.omni.crm.mapper.CrmOpportunityMapper;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * CRM 商机内部只读契约（C-06）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/crm/opportunities")
@RequiredArgsConstructor
public class InternalOpportunityController {

    private final CrmOpportunityMapper opportunityMapper;

    /**
     * 按 ID 读取商机摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id 商机 ID
     * @return 商机摘要
     */
    @GetMapping("/{id}")
    public R<OpportunityInternalSummary> get(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "crm-internal"));
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                0L, tenantId, "internal", tenantId, "ALL", Set.of(), null));
        try {
            CrmOpportunity opportunity = opportunityMapper.selectById(id);
            if (opportunity == null) {
                throw new BusinessException(404, "商机不存在");
            }
            OpportunityInternalSummary summary = new OpportunityInternalSummary();
            summary.setId(opportunity.getId());
            summary.setOpportunityNo(opportunity.getOpportunityNo());
            summary.setName(opportunity.getName());
            summary.setCustomerId(opportunity.getCustomerId());
            summary.setStatus(opportunity.getStatus());
            summary.setStageId(opportunity.getStageId());
            summary.setVersion(opportunity.getVersion());
            summary.setAmount(opportunity.getAmount());
            summary.setCurrencyCode(opportunity.getCurrencyCode());
            summary.setOwnerUserId(opportunity.getOwnerUserId());
            summary.setOwnerUnitId(opportunity.getOwnerUnitId());
            return R.ok(summary);
        } finally {
            ServiceDataScopeContext.clear();
            ServiceIdentityContext.clear();
        }
    }
}
