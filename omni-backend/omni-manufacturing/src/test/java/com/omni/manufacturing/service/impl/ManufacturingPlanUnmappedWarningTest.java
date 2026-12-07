package com.omni.manufacturing.service.impl;

import com.omni.common.core.result.R;
import com.omni.manufacturing.client.DemandSupplyClients;
import com.omni.manufacturing.client.MasterInternalClient;
import com.omni.manufacturing.mapper.ManufacturingIssuePlanMapper;
import com.omni.manufacturing.mapper.ManufacturingPlanLineMapper;
import com.omni.manufacturing.mapper.ManufacturingPlanRunMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkOrderMapper;
import com.omni.manufacturing.service.ManufacturingEngineeringService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * WP-MDM-03-S03：验证制造 MRP 采购在途物料未映射时记录显式告警而非无声降级。
 */
@ExtendWith(MockitoExtension.class)
class ManufacturingPlanUnmappedWarningTest {

    @Mock
    private ManufacturingPlanRunMapper runMapper;
    @Mock
    private ManufacturingPlanLineMapper lineMapper;
    @Mock
    private ManufacturingWorkOrderMapper workOrderMapper;
    @Mock
    private ManufacturingIssuePlanMapper issuePlanMapper;
    @Mock
    private ManufacturingEngineeringService engineeringService;
    @Mock
    private DemandSupplyClients.SalesClient salesClient;
    @Mock
    private DemandSupplyClients.InventoryClient inventoryClient;
    @Mock
    private DemandSupplyClients.ProcurementClient procurementClient;
    @Mock
    private MasterInternalClient masterClient;

    @InjectMocks
    private ManufacturingPlanServiceImpl service;

    @Test
    void openSupplyCollectsUnmappedSupplyWarningsWhenMasterReturns404() throws Exception {
        DemandSupplyClients.SupplyLine line = new DemandSupplyClients.SupplyLine(
                "LE-PILOT-01", "901", "MAT-UNMAPPED-01", "EA", "5");
        when(procurementClient.openSupply(1L, 1L, "LE-PILOT-01"))
                .thenReturn(R.ok(List.of(line)));
        when(masterClient.resolve(1L, 1L, "PROCUREMENT", "MATERIAL", "901"))
                .thenReturn(R.fail(404, "not found"));
        when(masterClient.resolve(1L, 1L, "PROCUREMENT", "MATERIAL", "MAT-UNMAPPED-01"))
                .thenReturn(R.fail(404, "not found"));

        Method method = ManufacturingPlanServiceImpl.class.getDeclaredMethod(
                "openSupply", Long.class, String.class, Set.class);
        method.setAccessible(true);
        Set<String> warnings = new LinkedHashSet<>();
        method.invoke(service, 1L, "LE-PILOT-01", warnings);

        assertThat(warnings).containsExactly("MAT-UNMAPPED-01 (ID:901)");
    }
}
