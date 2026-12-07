package com.omni.inventory.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.inventory.dto.WarehouseDtos;
import com.omni.inventory.entity.InvLocation;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.service.WarehouseAdminService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 仓库与库位参照数据治理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/inventory/warehouses")
@RequiredArgsConstructor
public class WarehouseController {

    private final WarehouseAdminService warehouseAdminService;

    /** 查询仓库列表。 */
    @GetMapping
    @PreAuthorize("hasAuthority('inventory:warehouse:list')")
    public R<List<WarehouseDtos.WarehouseView>> list(@RequestParam(required = false) String keyword) {
        return R.ok(warehouseAdminService.listWarehouses(keyword));
    }

    /** 新建仓库。 */
    @PostMapping
    @PreAuthorize("hasAuthority('inventory:warehouse:manage')")
    @OperLog(module = "库存-仓库管理", operType = OperType.CREATE, entityClass = InvWarehouse.class)
    public R<WarehouseDtos.WarehouseView> create(
            @Valid @RequestBody WarehouseDtos.CreateWarehouseRequest request) {
        return R.ok(warehouseAdminService.createWarehouse(request));
    }

    /** 更新仓库名称与状态。 */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('inventory:warehouse:manage')")
    @OperLog(module = "库存-仓库管理", operType = OperType.UPDATE, entityClass = InvWarehouse.class, idExpr = "#id")
    public R<WarehouseDtos.WarehouseView> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody WarehouseDtos.UpdateWarehouseRequest request) {
        return R.ok(warehouseAdminService.updateWarehouse(id, request));
    }

    /** 查询仓库下的库位列表。 */
    @GetMapping("/{warehouseId}/locations")
    @PreAuthorize("hasAuthority('inventory:warehouse:list')")
    public R<List<WarehouseDtos.LocationView>> locations(@PathVariable @Positive Long warehouseId) {
        return R.ok(warehouseAdminService.listLocations(warehouseId));
    }

    /** 在指定仓库下新建库位。 */
    @PostMapping("/{warehouseId}/locations")
    @PreAuthorize("hasAuthority('inventory:warehouse:manage')")
    @OperLog(module = "库存-库位管理", operType = OperType.CREATE, entityClass = InvLocation.class)
    public R<WarehouseDtos.LocationView> createLocation(
            @PathVariable @Positive Long warehouseId,
            @Valid @RequestBody WarehouseDtos.CreateLocationRequest request) {
        return R.ok(warehouseAdminService.createLocation(warehouseId, request));
    }
}
