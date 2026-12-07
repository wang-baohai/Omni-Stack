package com.omni.procurement.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.procurement.dto.PurchaseOrderViews.OpenSupplyLine;
import com.omni.procurement.mapper.ProcPurchaseOrderLineMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 采购未交供给内部摘要。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/procurement")
@RequiredArgsConstructor
public class InternalOpenSupplyController {

    private final ProcPurchaseOrderLineMapper lineMapper;

    /**
     * 查询采购未交供给。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param legalEntityCode 计划法人，旧客户端缺省时使用采购试点法人
     * @return 未交供给
     */
    @GetMapping("/open-supply")
    public R<List<OpenSupplyLine>> openSupply(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam(defaultValue = "${omni.procurement.pilot-legal-entity:LE-PILOT-01}")
            @NotBlank @Size(max = 64) String legalEntityCode) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        return R.ok(lineMapper.selectOpenSupply(tenantId, legalEntityCode));
    }
}
