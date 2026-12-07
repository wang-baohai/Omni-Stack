package com.omni.inventory.controller;

import com.omni.common.core.operlog.OperLog;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WP-MDM-05-S01：仓库与库位控制器权限与操作日志契约单测。
 */
class WarehouseControllerSecurityTest {

    @Test
    void allEndpointsDeclareRequiredPreAuthorizeAndOperLogOnWrites() throws Exception {
        Method list = WarehouseController.class.getMethod("list", String.class);
        Method create = WarehouseController.class.getMethod("create",
                com.omni.inventory.dto.WarehouseDtos.CreateWarehouseRequest.class);
        Method update = WarehouseController.class.getMethod("update", Long.class,
                com.omni.inventory.dto.WarehouseDtos.UpdateWarehouseRequest.class);
        Method locations = WarehouseController.class.getMethod("locations", Long.class);
        Method createLocation = WarehouseController.class.getMethod("createLocation", Long.class,
                com.omni.inventory.dto.WarehouseDtos.CreateLocationRequest.class);

        assertThat(list.getAnnotation(PreAuthorize.class).value()).contains("inventory:warehouse:list");
        assertThat(locations.getAnnotation(PreAuthorize.class).value()).contains("inventory:warehouse:list");
        for (Method write : new Method[]{create, update, createLocation}) {
            assertThat(write.getAnnotation(PreAuthorize.class).value()).contains("inventory:warehouse:manage");
            assertThat(write.getAnnotation(OperLog.class)).isNotNull();
        }
    }
}
