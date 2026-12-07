package com.omni.inventory.service;

import com.omni.inventory.dto.WarehouseDtos;

import java.util.List;

/**
 * 仓库与库位参照数据治理服务接口。
 *
 * @author Omni-Stack Team
 */
public interface WarehouseAdminService {

    /** 查询当前租户仓库列表。 */
    List<WarehouseDtos.WarehouseView> listWarehouses(String keyword);

    /** 新建仓库。 */
    WarehouseDtos.WarehouseView createWarehouse(WarehouseDtos.CreateWarehouseRequest request);

    /** 更新仓库名称与状态。 */
    WarehouseDtos.WarehouseView updateWarehouse(Long id, WarehouseDtos.UpdateWarehouseRequest request);

    /** 查询指定仓库下的库位列表。 */
    List<WarehouseDtos.LocationView> listLocations(Long warehouseId);

    /** 在指定仓库下新建库位。 */
    WarehouseDtos.LocationView createLocation(Long warehouseId, WarehouseDtos.CreateLocationRequest request);
}
