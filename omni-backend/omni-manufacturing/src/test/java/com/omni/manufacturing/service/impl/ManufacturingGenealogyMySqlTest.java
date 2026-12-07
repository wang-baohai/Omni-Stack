package com.omni.manufacturing.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.config.JacksonConfig;
import com.omni.common.core.result.R;
import com.omni.common.core.result.BusinessException;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServicePathPolicy;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.InternalApiAuthenticationFilter;
import com.omni.manufacturing.client.DemandSupplyClients;
import com.omni.manufacturing.client.FinancePostingClient;
import com.omni.manufacturing.controller.ManufacturingInternalController;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos.MaterialBatchAllocation;
import com.omni.manufacturing.mapper.ManufacturingBatchGenealogyMapper;
import com.omni.manufacturing.mapper.ManufacturingCompletionMapper;
import com.omni.manufacturing.mapper.ManufacturingCostAllocationMapper;
import com.omni.manufacturing.mapper.ManufacturingCostCollectionMapper;
import com.omni.manufacturing.mapper.ManufacturingIssuePlanMapper;
import com.omni.manufacturing.mapper.ManufacturingMaterialActionMapper;
import com.omni.manufacturing.mapper.ManufacturingQcResultMapper;
import com.omni.manufacturing.mapper.ManufacturingRoutingMapper;
import com.omni.manufacturing.mapper.ManufacturingRoutingOperationMapper;
import com.omni.manufacturing.mapper.ManufacturingWoOperationMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkCenterRateMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkOrderMapper;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 用隔离 MySQL 核对工单保存库存回执、重试和完工谱系的事务结果。 */
@EnabledIfEnvironmentVariable(named = "OMNI_ERP_TEST_TARGET", matches = "manufacturing")
class ManufacturingGenealogyMySqlTest {

    private static final long ISSUE_MOVEMENT = 1_000_000_000_000_005_001L;
    private static final long RETURN_MOVEMENT = 1_000_000_000_000_005_002L;
    private static final long COMPLETION_MOVEMENT = 1_000_000_000_000_005_003L;
    private static final long PART_A = 1_000_000_000_000_005_011L;
    private static final long PART_B = 1_000_000_000_000_005_012L;
    private static final long RETURN_PART = 1_000_000_000_000_005_013L;
    private static final String WAREHOUSE = "WH-FIX-R05";
    private static final String COMPONENT = "SKU-FIX-R05-RM";
    private static final String BUSINESS_DATE = "2026-11-19 10:00:00";
    private static final String SOURCE_DOC = "ERP-FIX-R05-S02-DOC";
    private static final String WIP_TOKEN = "erp-fix-r08-fixture-token";

    private long tenant;
    private long workOrderId;
    private JdbcTemplate jdbc;
    private TransactionTemplate transactions;
    private DemandSupplyClients.InventoryClient inventory;
    private ManufacturingExecutionServiceImpl service;
    private ManufacturingWipServiceImpl wip;
    private ObjectMapper json;

    @BeforeEach
    void connectIsolatedSchema() {
        String url = System.getenv("OMNI_ERP_TEST_URL");
        String user = System.getenv("OMNI_ERP_TEST_USER");
        assertTrue(url != null && url.startsWith("jdbc:mysql://mysql:3306/erp_fix_manufacturing?"));
        assertTrue(user != null && user.matches("ef_r_manufacturing_[0-9a-f]{8}"));
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, user,
                System.getenv("OMNI_ERP_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        assertEquals("erp_fix_manufacturing", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(user + "@%", jdbc.queryForObject("SELECT CURRENT_USER()", String.class));
        transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        tenant = ThreadLocalRandom.current().nextLong(100_000_000L, 900_000_000L);

        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("manufacturing-fixture", new SpringManagedTransactionFactory(), source));
        var interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        configuration.addMappers("com.omni.manufacturing.mapper");
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        var beans = new DefaultListableBeanFactory();
        json = new JacksonConfig(beans.getBeanProvider(com.fasterxml.jackson.databind.Module.class),
                beans.getBeanProvider(tools.jackson.databind.JacksonModule.class)).objectMapper();
        inventory = mock(DemandSupplyClients.InventoryClient.class);
        service = new ManufacturingExecutionServiceImpl(
                session.getMapper(ManufacturingWorkOrderMapper.class), session.getMapper(ManufacturingIssuePlanMapper.class),
                session.getMapper(ManufacturingRoutingMapper.class), session.getMapper(ManufacturingRoutingOperationMapper.class),
                session.getMapper(ManufacturingWoOperationMapper.class), session.getMapper(ManufacturingMaterialActionMapper.class),
                session.getMapper(ManufacturingQcResultMapper.class), session.getMapper(ManufacturingCompletionMapper.class),
                session.getMapper(ManufacturingBatchGenealogyMapper.class), session.getMapper(ManufacturingWorkCenterRateMapper.class),
                session.getMapper(ManufacturingCostCollectionMapper.class), session.getMapper(ManufacturingCostAllocationMapper.class),
                inventory, mock(FinancePostingClient.class), json,
                session.getMapper(com.omni.manufacturing.mapper.ManufacturingWorkCenterMapper.class),
                mock(com.omni.manufacturing.service.ManufacturingOperationCostService.class));
        wip = new ManufacturingWipServiceImpl(session.getMapper(ManufacturingWorkOrderMapper.class),
                session.getMapper(ManufacturingMaterialActionMapper.class), session.getMapper(ManufacturingCostCollectionMapper.class),
                session.getMapper(ManufacturingCompletionMapper.class), session.getMapper(ManufacturingCostAllocationMapper.class), json);
        jdbc.update("""
                INSERT INTO manufacturing_work_order
                    (tenant_id, legal_entity_code, work_order_no, source_plan_line_id, product_sku_id,
                     product_sku_code, product_sku_name, quantity, due_date, status, confirmed_action_id)
                VALUES (?, 'LE-FIX-R05', 'ERP-FIX-R05-S02-WO', 10, 20,
                        'SKU-FIX-R05-FG', '夹具成品', 2, '2026-11-20', 'RELEASED', 'ERP-FIX-R05-S02-WO')
                """, tenant);
        workOrderId = jdbc.queryForObject("SELECT id FROM manufacturing_work_order WHERE tenant_id = ?", Long.class, tenant);
        jdbc.update("""
                INSERT INTO manufacturing_issue_plan
                    (tenant_id, work_order_id, bom_version_id, component_sku_id, component_sku_code,
                     component_sku_name, planned_qty, unit, action_key)
                VALUES (?, ?, 1, 21, ?, '夹具物料', 5, 'EA', 'ERP-FIX-R05-S02-PLAN')
                """, tenant, workOrderId, COMPONENT);
    }

    @Test
    void independentInspectionUsesTheAuthenticatedActorsAcrossProductionAndCompletion() {
        ReflectionTestUtils.setField(service, "independentQualityTenantId", tenant);
        jdbc.update("""
                INSERT INTO manufacturing_wo_operation
                    (tenant_id, work_order_id, operation_no, operation_name, work_center_id)
                VALUES (?, ?, 10, '试点工序', 10)
                """, tenant, workOrderId);
        long operationId = jdbc.queryForObject(
                "SELECT id FROM manufacturing_wo_operation WHERE tenant_id = ? AND work_order_id = ?",
                Long.class, tenant, workOrderId);
        jdbc.update("""
                INSERT INTO manufacturing_work_center_rate
                    (tenant_id, work_center_id, rate_per_hour, effective_from, approved_by, status)
                VALUES (?, 10, 15.00, '2026-01-01', '隔离试点', 'ACTIVE')
                """, tenant);
        when(inventory.productionIssue(eq(tenant), eq(tenant), any())).thenReturn(R.ok(
                movement(ISSUE_MOVEMENT, "6.000000", "30.00", List.of(
                        allocation(PART_A, "A", 31L, "3.000000", "18.00", null),
                        allocation(PART_B, "B", 32L, "2.000000", "12.00", null)))));
        when(inventory.productionReceipt(eq(tenant), eq(tenant), any())).thenReturn(R.ok(
                movement(COMPLETION_MOVEMENT, "15.000000", "30.00", null)));

        ServiceIdentityContext.set(new ServiceRequestIdentity(11L, tenant, "fixture-operator"));
        try {
            assertEquals(409, assertThrows(BusinessException.class,
                    () -> transactions.execute(status -> service.qc(workOrderId, qcRequest()))).getCode());
            var operation = new ManufacturingExecutionDtos.OperationConfirmRequest();
            operation.setActionId("ERP-B03-S02-OPERATION");
            operation.setConfirmedQty("2");
            operation.setConfirmedMinutes("0");
            transactions.execute(status -> service.confirmOperation(workOrderId, operationId, operation));
            transactions.execute(status -> service.issue(workOrderId, issueRequest()));
            assertEquals(403, assertThrows(BusinessException.class,
                    () -> transactions.execute(status -> service.qc(workOrderId, qcRequest()))).getCode());
            assertEquals(0, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM manufacturing_qc_result WHERE tenant_id = ?", Integer.class, tenant));

            ServiceIdentityContext.set(new ServiceRequestIdentity(22L, tenant, "fixture-inspector"));
            var qc = transactions.execute(status -> service.qc(workOrderId, qcRequest()));
            assertEquals("fixture-inspector", qc.getInspector());
            assertEquals(qc.getId(), transactions.execute(status -> service.qc(workOrderId, qcRequest())).getId());
            var completion = completionRequest(qc.getId());
            assertEquals(403, assertThrows(BusinessException.class,
                    () -> transactions.execute(status -> service.complete(workOrderId, completion))).getCode());

            ServiceIdentityContext.set(new ServiceRequestIdentity(11L, tenant, "fixture-operator"));
            var received = transactions.execute(status -> service.complete(workOrderId, completion));
            assertEquals(COMPLETION_MOVEMENT, received.getMovementId());
            assertEquals(received.getId(), transactions.execute(status -> service.complete(workOrderId, completion)).getId());
            assertEquals(List.of("A", "B"), service.genealogy(workOrderId).stream()
                    .map(ManufacturingExecutionDtos.GenealogyView::getComponentBatchNo).toList());
            verify(inventory).productionReceipt(eq(tenant), eq(tenant), any());
            assertEquals(11L, jdbc.queryForObject(
                    "SELECT confirmed_by_user_id FROM manufacturing_wo_operation WHERE tenant_id = ?",
                    Long.class, tenant));
            assertEquals(11L, jdbc.queryForObject(
                    "SELECT applied_by_user_id FROM manufacturing_material_action WHERE tenant_id = ?",
                    Long.class, tenant));
            assertEquals(22L, jdbc.queryForObject(
                    "SELECT inspector_user_id FROM manufacturing_qc_result WHERE tenant_id = ?",
                    Long.class, tenant));
            assertEquals(11L, jdbc.queryForObject(
                    "SELECT completed_by_user_id FROM manufacturing_completion WHERE tenant_id = ?",
                    Long.class, tenant));
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    @Test
    void immutableRetryAndActualReturnsProduceOneFinishedBatchGenealogy() {
        var issued = movement(ISSUE_MOVEMENT, "7.500000", "37.50", List.of(
                allocation(PART_A, "A", 31L, "3.000000", "22.50", null),
                allocation(PART_B, "B", 32L, "2.000000", "15.00", null)));
        when(inventory.productionIssue(eq(tenant), eq(tenant), any()))
                .thenReturn(R.fail(503, "库存回执暂未返回"))
                .thenReturn(R.ok(issued));
        var returned = movement(RETURN_MOVEMENT, "7.500000", "7.50", List.of(
                allocation(RETURN_PART, "B", 32L, "1.000000", "7.50", PART_B)));
        when(inventory.productionReturn(eq(tenant), eq(tenant), any())).thenReturn(R.ok(returned));
        when(inventory.productionReceipt(eq(tenant), eq(tenant), any()))
                .thenReturn(R.ok(movement(COMPLETION_MOVEMENT, "15.000000", "30.00", null)));

        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, tenant, "erp-repair-fixture"));
        try {
            var issueRequest = issueRequest();
            var failed = transactions.execute(status -> service.issue(workOrderId, issueRequest)).getMaterials().getFirst();
            assertEquals("FAILED", failed.getStatus());
            assertEquals("库存回执暂未返回", failed.getFailureMessage());
            var applied = transactions.execute(status -> service.retryMaterial(workOrderId, failed.getId()));
            assertEquals("APPLIED", applied.getStatus());
            assertNull(applied.getFailureMessage());
            assertEquals("RECORDED", applied.getBatchAllocationStatus());
            assertEquals(issued.getBatchAllocations(), applied.getBatchAllocations());
            var issueCalls = ArgumentCaptor.forClass(DemandSupplyClients.ProductionIssueBody.class);
            verify(inventory, times(2)).productionIssue(eq(tenant), eq(tenant), issueCalls.capture());
            assertEquals(applied.getSourceActionId(), issueCalls.getAllValues().getFirst().getSourceActionId());
            assertEquals(applied.getSourceActionId(), issueCalls.getValue().getSourceActionId());
            assertEquals(SOURCE_DOC, issueCalls.getValue().getSourceDocumentId());
            assertEquals(BUSINESS_DATE, issueCalls.getValue().getBusinessDate());
            assertEquals(applied.getId(), transactions.execute(status -> service.issue(workOrderId, issueRequest))
                    .getMaterials().getFirst().getId());

            var returnRequest = returnRequest(applied.getId());
            var afterReturn = transactions.execute(status -> service.returnMaterials(workOrderId, returnRequest));
            var returnAction = afterReturn.getMaterials().stream().filter(item -> "RETURN".equals(item.getActionType()))
                    .findFirst().orElseThrow();
            assertEquals(returned.getBatchAllocations(), returnAction.getBatchAllocations());
            transactions.executeWithoutResult(status -> service.returnMaterials(workOrderId, returnRequest));
            verify(inventory).productionReturn(eq(tenant), eq(tenant), any());

            var qc = transactions.execute(status -> service.qc(workOrderId, qcRequest()));
            var completionRequest = completionRequest(qc.getId());
            var completed = transactions.execute(status -> service.complete(workOrderId, completionRequest));
            assertEquals("30.00", completed.getValue());
            assertEquals(COMPLETION_MOVEMENT, completed.getMovementId());
            assertEquals(completed.getId(), transactions.execute(status -> service.complete(workOrderId, completionRequest)).getId());
            verify(inventory).productionReceipt(eq(tenant), eq(tenant), any());

            var genealogy = service.genealogy(workOrderId);
            assertEquals(List.of("A", "B"), genealogy.stream()
                    .map(ManufacturingExecutionDtos.GenealogyView::getComponentBatchNo).toList());
            assertEquals(List.of("3.000000", "1.000000"), genealogy.stream()
                    .map(ManufacturingExecutionDtos.GenealogyView::getConsumedQty).toList());
            var batchB = genealogy.getLast();
            assertEquals(PART_B, batchB.getIssueAllocationId());
            assertEquals(ISSUE_MOVEMENT, batchB.getIssueMovementId());
            assertEquals("2.000000", batchB.getIssuedQty());
            assertEquals(RETURN_PART, batchB.getReturnSources().getFirst().allocationId());
            assertEquals(RETURN_MOVEMENT, batchB.getReturnSources().getFirst().movementId());
            assertEquals(returnAction.getSourceActionId(), batchB.getReturnSources().getFirst().sourceActionId());
            assertEquals(new BigDecimal("30.00"), jdbc.queryForObject("""
                    SELECT SUM(amount) FROM manufacturing_cost_collection
                    WHERE tenant_id = ? AND work_order_id = ? AND source_type = 'MATERIAL'
                    """, BigDecimal.class, tenant, workOrderId));
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    @Test
    void returnBetweenPartialCompletionsDoesNotOverAssignTheOriginalBatch() {
        var issued = movement(ISSUE_MOVEMENT, "7.500000", "37.50", List.of(
                allocation(PART_A, "A", 31L, "3.000000", "22.50", null),
                allocation(PART_B, "B", 32L, "2.000000", "15.00", null)));
        when(inventory.productionIssue(eq(tenant), eq(tenant), any())).thenReturn(R.ok(issued));
        var returned = movement(RETURN_MOVEMENT, "7.500000", "7.50", List.of(
                allocation(RETURN_PART, "B", 32L, "1.000000", "7.50", PART_B)));
        when(inventory.productionReturn(eq(tenant), eq(tenant), any())).thenReturn(R.ok(returned));
        when(inventory.productionReceipt(eq(tenant), eq(tenant), any()))
                .thenReturn(R.ok(movement(COMPLETION_MOVEMENT, "18.75", "18.75", null)))
                .thenReturn(R.ok(movement(COMPLETION_MOVEMENT + 1, "11.25", "11.25", null)));

        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, tenant, "erp-repair-fixture"));
        try {
            var applied = transactions.execute(status -> service.issue(workOrderId, issueRequest()))
                    .getMaterials().getFirst();
            var first = completePart("first", "18.75");
            transactions.executeWithoutResult(status -> service.returnMaterials(workOrderId, returnRequest(applied.getId())));
            var second = completePart("second", "11.25");

            var batchB = service.genealogy(workOrderId).stream().filter(row -> PART_B == row.getIssueAllocationId()).toList();
            assertEquals(List.of(first.getId(), second.getId()), batchB.stream()
                    .map(ManufacturingExecutionDtos.GenealogyView::getCompletionId).toList());
            assertEquals(List.of("1.000000", "0.000000"), batchB.stream()
                    .map(ManufacturingExecutionDtos.GenealogyView::getConsumedQty).toList());
            assertTrue(batchB.getFirst().getReturnSources().isEmpty());
            assertEquals(RETURN_PART, batchB.getLast().getReturnSources().getFirst().allocationId());
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    @Test
    void scopedWipPreservesLegacyMonthAndExcludesAnotherEntitysPendingCost() throws Exception {
        String entityA = "LE-FIX-R05";
        String entityB = "LE-FIX-R08-B";
        jdbc.update("""
                INSERT INTO manufacturing_work_order
                    (tenant_id,legal_entity_code,work_order_no,source_plan_line_id,product_sku_id,
                     product_sku_code,product_sku_name,quantity,due_date,status,confirmed_action_id)
                VALUES (?, ?, 'ERP-FIX-R08-B', 11, 20, 'SKU-FIX-R08', '夹具成品', 2,
                        '2026-11-20', 'IN_PROGRESS', 'ERP-FIX-R08-B')
                """, tenant, entityB);
        long b = jdbc.queryForObject("SELECT id FROM manufacturing_work_order WHERE tenant_id=? AND legal_entity_code=?",
                Long.class, tenant, entityB);
        jdbc.update("""
                INSERT INTO manufacturing_material_action
                    (tenant_id,work_order_id,action_type,component_sku_id,component_sku_code,component_sku_name,
                     actual_qty,warehouse_code,business_date,movement_id,value,status,source_action_id,create_time)
                VALUES (?, ?, 'ISSUE', 21, ?, '夹具物料', 1, ?, '2026-11-03 11:00:00', 83001,
                        80.00, 'APPLIED', 'ERP-FIX-R08-A-ISSUE', '2026-11-03 11:00:00')
                """, tenant, workOrderId, COMPONENT, WAREHOUSE);
        jdbc.update("""
                INSERT INTO manufacturing_cost_collection
                    (tenant_id,work_order_id,source_type,source_action_id,amount,period,status,business_date)
                VALUES
                  (?, ?, 'MATERIAL', 'MAT:ERP-FIX-R08-A-ISSUE', 80.00, '2026-11', 'COLLECTED', '2026-11-03'),
                  (?, ?, 'OPERATION', 'ERP-FIX-R08-A-OP', 20.00, '2026-11', 'COLLECTED', '2026-11-17'),
                  (?, ?, 'OPERATION', 'ERP-FIX-R08-B-OP', 60.00, '2026-11', 'COLLECTED', '2026-11-02'),
                  (?, ?, 'OPERATION', 'ERP-FIX-R08-B-PENDING', 0.00, '2026-11', 'PENDING_COST', '2026-11-05')
                """, tenant, workOrderId, tenant, workOrderId, tenant, b, tenant, b);
        jdbc.update("""
                INSERT INTO manufacturing_completion
                    (tenant_id,work_order_id,qc_result_id,completed_qty,fg_batch_no,unit_cost,value,
                     movement_id,status,source_action_id,business_date,create_time)
                VALUES (?, ?, 10, 1, 'ERP-FIX-R08-A-FG', 60.00, 60.00, 83002, 'RECEIVED',
                        'ERP-FIX-R08-A-COMP', '2026-11-20', '2026-11-20 12:00:00')
                """, tenant, workOrderId);
        long completion = jdbc.queryForObject(
                "SELECT id FROM manufacturing_completion WHERE tenant_id=? AND work_order_id=?", Long.class, tenant, workOrderId);
        jdbc.update("""
                INSERT INTO manufacturing_cost_allocation
                    (tenant_id,work_order_id,completion_id,source_action_id,allocation_type,allocated_amount,
                     residual_wip,period,voucher_id,status,business_date)
                VALUES (?, ?, ?, 'ALLOC:ERP-FIX-R08-A-COMP', 'COMPLETION', 60.00,40.00,'2026-11',NULL,'POSTED','2026-11-20'),
                       (?, ?, NULL, 'ERP-FIX-R08-B-SCRAP', 'SCRAP', 40.00,20.00,'2026-11',83003,'POSTED',NULL)
                """, tenant, workOrderId, completion, tenant, b);

        var properties = new ServiceIdentityProperties();
        properties.getInternalApi().setToken(WIP_TOKEN);
        var controller = new ManufacturingInternalController(service, (scopeTenant, entity, period, cutoff) ->
                transactions.execute(status -> wip.summary(scopeTenant, entity, period, cutoff)));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalApiAuthenticationFilter(properties, new ServicePathPolicy(properties), json)).build();
        var all = summary(mvc, tenant, null, null).path("data");
        assertEquals("TENANT_LEGACY", all.path("scope").asText());
        assertEquals("60.00", all.path("totalEndingWip").asText());

        var a = summary(mvc, tenant, entityA, "2026-11-30").path("data");
        assertEquals("LEGAL_ENTITY", a.path("scope").asText());
        assertEquals(entityA, a.path("legalEntityCode").asText());
        assertEquals("2026-11-30", a.path("asOfDate").asText());
        assertEquals("80.00", a.path("totalMaterialCost").asText());
        assertEquals("100.00", a.path("totalCollectedCost").asText());
        assertEquals("60.00", a.path("totalAllocatedCost").asText());
        assertEquals("40.00", a.path("totalEndingWip").asText());
        assertEquals(0, a.path("pendingCostCount").asInt(-1));
        assertEquals(0, a.path("sourceGapCount").asInt(-1));
        assertEquals(3, a.path("sources").size());
        assertTrue(a.path("watermark").asText().matches("[0-9a-f]{64}"));
        assertEquals(a.path("watermark"), summary(mvc, tenant, entityA, null).path("data").path("watermark"));

        var other = summary(mvc, tenant, entityB, "2026-11-30").path("data");
        assertEquals("60.00", other.path("totalCollectedCost").asText());
        assertEquals("40.00", other.path("totalAllocatedCost").asText());
        assertEquals("20.00", other.path("totalEndingWip").asText());
        assertEquals(1, other.path("pendingCostCount").asInt());
        assertEquals(0, other.path("sourceGapCount").asInt(-1));
        assertEquals(1, summary(mvc, tenant, entityB, "2026-11-15").path("data").path("sourceGapCount").asInt());
        var early = summary(mvc, tenant, entityA, "2026-11-15").path("data");
        assertEquals("80.00", early.path("totalEndingWip").asText());
        assertEquals(1, early.path("sources").size());
        assertNotEquals(a.path("watermark"), early.path("watermark"));
        assertEquals(403, summary(mvc, tenant + 1, entityA, "2026-11-30").path("code").asInt());
    }

    private JsonNode summary(MockMvc mvc, long requestedTenant, String legal, String date) throws Exception {
        var request = get("/api/internal/manufacturing/wip-summary").param("tenantId", Long.toString(requestedTenant))
                .param("period", "2026-11").header("X-Tenant-Id", tenant).header("X-Internal-Token", WIP_TOKEN);
        if (legal != null) {
            request.param("legalEntityCode", legal);
        }
        if (date != null) {
            request.param("asOfDate", date);
        }
        return json.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private ManufacturingExecutionDtos.CompletionView completePart(String phase, String unitCost) {
        var checkRequest = qcRequest();
        checkRequest.setActionId(checkRequest.getActionId() + ":" + phase);
        checkRequest.setBatchNo(checkRequest.getBatchNo() + "-" + phase);
        checkRequest.setInspectedQty("1");
        checkRequest.setPassedQty("1");
        var qc = transactions.execute(status -> service.qc(workOrderId, checkRequest));
        var completed = completionRequest(qc.getId());
        completed.setActionId(completed.getActionId() + ":" + phase);
        completed.setUnitCost(unitCost);
        return transactions.execute(status -> service.complete(workOrderId, completed));
    }

    private DemandSupplyClients.MovementResult movement(long id, String cost, String value,
                                                        List<MaterialBatchAllocation> parts) {
        var result = new DemandSupplyClients.MovementResult();
        result.setMovementId(id);
        result.setUnitCost(cost);
        result.setValue(value);
        result.setBatchAllocations(parts);
        return result;
    }

    private MaterialBatchAllocation allocation(long id, String batch, long batchId, String quantity,
                                                String value, Long original) {
        return new MaterialBatchAllocation(id, "BATCH", batchId, batch,
                "ERP-FIX-R05-S02-IN-" + batch, quantity, value, original);
    }

    private ManufacturingExecutionDtos.IssueRequest issueRequest() {
        var line = new ManufacturingExecutionDtos.MaterialLine();
        line.setComponentSkuCode(COMPONENT);
        line.setQuantity("5");
        var request = new ManufacturingExecutionDtos.IssueRequest();
        request.setActionId("ERP-FIX-R05-S02-" + "x".repeat(112));
        request.setWarehouseCode(WAREHOUSE);
        request.setSourceDocumentId(SOURCE_DOC);
        request.setBusinessDate(BUSINESS_DATE);
        request.setLines(List.of(line));
        return request;
    }

    private ManufacturingExecutionDtos.ReturnRequest returnRequest(long issueId) {
        var line = new ManufacturingExecutionDtos.ReturnLine();
        line.setMaterialActionId(issueId);
        line.setQuantity("1");
        line.setBatchNo("B");
        var request = new ManufacturingExecutionDtos.ReturnRequest();
        request.setActionId("ERP-FIX-R05-S02-RETURN");
        request.setWarehouseCode(WAREHOUSE);
        request.setBusinessDate(BUSINESS_DATE);
        request.setLines(List.of(line));
        return request;
    }

    private ManufacturingExecutionDtos.QcRequest qcRequest() {
        var request = new ManufacturingExecutionDtos.QcRequest();
        request.setActionId("ERP-FIX-R05-S02-QC");
        request.setInspectedQty("2");
        request.setPassedQty("2");
        request.setFailedQty("0");
        request.setBatchNo("ERP-FIX-R05-S02-FG");
        request.setInspector("erp-repair-fixture");
        return request;
    }

    private ManufacturingExecutionDtos.CompletionRequest completionRequest(long qcId) {
        var request = new ManufacturingExecutionDtos.CompletionRequest();
        request.setActionId("ERP-FIX-R05-S02-COMPLETE");
        request.setQcResultId(qcId);
        request.setWarehouseCode(WAREHOUSE);
        request.setBusinessDate(BUSINESS_DATE);
        request.setUnitCost("15");
        return request;
    }
}
