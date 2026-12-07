package com.omni.asset.controller;

import com.omni.asset.service.AssetService;
import com.omni.common.core.finance.AssetOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 通过内部服务令牌及显式租户核对固定资产期初来源。 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/internal/asset/opening-cards")
public class InternalAssetOpeningController {

    private final AssetService assets;

    /** 查询一张同租户且可作为财务期初来源的资产卡。 */
    @GetMapping("/{id}")
    public R<AssetOpeningContracts.Card> card(@RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @PathVariable @Positive Long id) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        return R.ok(assets.openingCard(tenantId, id));
    }
}
