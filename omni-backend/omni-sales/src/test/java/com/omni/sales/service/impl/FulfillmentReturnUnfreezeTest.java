package com.omni.sales.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.result.R;
import com.omni.sales.client.FinanceInternalClient;
import com.omni.sales.client.InventoryInternalClient;
import com.omni.sales.dto.FulfillmentDtos;
import com.omni.sales.entity.SalFulfillment;
import com.omni.sales.entity.SalOrder;
import com.omni.sales.entity.SalOrderLine;
import com.omni.sales.mapper.SalFulfillmentMapper;
import com.omni.sales.mapper.SalOrderLineMapper;
import com.omni.sales.mapper.SalOrderMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 销售履约信控解冻回归测试：预占（reserve）绝不触发信控解冻，仅销退（returnGoods）在订单已冻结时解冻。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FulfillmentReturnUnfreezeTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        for (Class<?> entity : List.of(SalOrder.class, SalOrderLine.class, SalFulfillment.class)) {
            MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                    new MybatisConfiguration(), "sales-fulfillment-test");
            assistant.setCurrentNamespace("com.omni.sales.fulfillment." + entity.getSimpleName());
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Mock private SalOrderMapper orderMapper;
    @Mock private SalOrderLineMapper lineMapper;
    @Mock private SalFulfillmentMapper fulfillmentMapper;
    @Mock private InventoryInternalClient inventoryClient;
    @Mock private FinanceInternalClient financeInternalClient;
    @InjectMocks private FulfillmentServiceImpl service;

    /** 库存预占（reserve）绝不能触发信控解冻。 */
    @Test
    void reserveMustNeverCallCreditUnfreeze() {
        SalOrder order = order(1);
        SalOrderLine line = orderLine(new BigDecimal("10"), BigDecimal.ZERO, BigDecimal.ZERO);
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(lineMapper.selectOne(any())).thenReturn(line);
        when(fulfillmentMapper.selectOne(any())).thenReturn(null);
        InventoryInternalClient.ReservationResult res = new InventoryInternalClient.ReservationResult();
        res.setId(77L);
        when(inventoryClient.reserve(eq(1L), eq(1L), any())).thenReturn(R.ok(res));

        FulfillmentDtos.ReserveCmd cmd = new FulfillmentDtos.ReserveCmd();
        cmd.setLineId(20L);
        cmd.setQuantity(new BigDecimal("2"));
        cmd.setActionId("RES-1");

        service.reserve(1L, 9L, cmd);

        verify(financeInternalClient, never()).unfreeze(any(), any());
    }

    /** 已冻结信控的订单发生销退（returnGoods）必须按退货金额与确定性幂等键解冻信控。 */
    @Test
    void returnGoodsShouldUnfreezeCreditForFrozenOrder() {
        SalOrder order = order(1);
        SalOrderLine line = orderLine(new BigDecimal("10"), new BigDecimal("5"), BigDecimal.ZERO);
        SalFulfillment delivery = new SalFulfillment();
        delivery.setId(50L);
        delivery.setOrderLineId(20L);
        delivery.setActionType("DELIVER");
        delivery.setStatus("POSTED");
        delivery.setActionId("DEL-1");

        when(orderMapper.selectOne(any())).thenReturn(order);
        when(lineMapper.selectOne(any())).thenReturn(line);
        when(fulfillmentMapper.selectOne(any())).thenReturn(null, delivery);
        when(lineMapper.update(eq(null), any())).thenReturn(1);
        InventoryInternalClient.ReturnResult invRet = new InventoryInternalClient.ReturnResult();
        invRet.setMovementId(88L);
        invRet.setUnitCost("50.00");
        invRet.setValue("100.00");
        when(inventoryClient.customerReturn(eq(1L), eq(1L), any())).thenReturn(R.ok(invRet));
        FinanceInternalClient.CreditFreezeResult unfreezeRes = new FinanceInternalClient.CreditFreezeResult();
        unfreezeRes.setAllowed(true);
        unfreezeRes.setManaged(true);
        when(financeInternalClient.unfreeze(eq(1L), any())).thenReturn(R.ok(unfreezeRes));

        FulfillmentDtos.ReturnCmd cmd = new FulfillmentDtos.ReturnCmd();
        cmd.setLineId(20L);
        cmd.setQuantity(new BigDecimal("2"));
        cmd.setActionId("RET-1");
        cmd.setDeliverActionId("DEL-1");

        service.returnGoods(1L, 9L, cmd);

        ArgumentCaptor<FinanceInternalClient.CreditFreezeRequest> captor =
                ArgumentCaptor.forClass(FinanceInternalClient.CreditFreezeRequest.class);
        verify(financeInternalClient).unfreeze(eq(1L), captor.capture());
        assertThat(captor.getValue().getSourceType()).isEqualTo("SALES_RETURN");
        assertThat(captor.getValue().getOrderId()).isEqualTo(9L);
        assertThat(captor.getValue().getSourceId()).isEqualTo(9L);
        assertThat(captor.getValue().getActionId()).isEqualTo("SO_RETURN_UNFREEZE:9:RET-1");
        assertThat(captor.getValue().getAmount()).isEqualByComparingTo("200.00");
    }

    /** 未冻结信控（creditFrozen != 1）的存量订单销退不调用信控解冻。 */
    @Test
    void returnGoodsShouldSkipUnfreezeWhenOrderNotCreditFrozen() {
        SalOrder order = order(0);
        SalOrderLine line = orderLine(new BigDecimal("10"), new BigDecimal("5"), BigDecimal.ZERO);
        SalFulfillment delivery = new SalFulfillment();
        delivery.setId(50L);
        delivery.setOrderLineId(20L);
        delivery.setActionType("DELIVER");
        delivery.setStatus("POSTED");
        delivery.setActionId("DEL-1");

        when(orderMapper.selectOne(any())).thenReturn(order);
        when(lineMapper.selectOne(any())).thenReturn(line);
        when(fulfillmentMapper.selectOne(any())).thenReturn(null, delivery);
        when(lineMapper.update(eq(null), any())).thenReturn(1);
        InventoryInternalClient.ReturnResult invRet = new InventoryInternalClient.ReturnResult();
        invRet.setMovementId(88L);
        when(inventoryClient.customerReturn(eq(1L), eq(1L), any())).thenReturn(R.ok(invRet));

        FulfillmentDtos.ReturnCmd cmd = new FulfillmentDtos.ReturnCmd();
        cmd.setLineId(20L);
        cmd.setQuantity(new BigDecimal("2"));
        cmd.setActionId("RET-2");
        cmd.setDeliverActionId("DEL-1");

        service.returnGoods(1L, 9L, cmd);

        verify(financeInternalClient, never()).unfreeze(any(), any());
    }

    private SalOrder order(int creditFrozen) {
        SalOrder order = new SalOrder();
        order.setId(9L);
        order.setTenantId(1L);
        order.setOrderNo("SO-1-9");
        order.setPartnerId(2L);
        order.setLegalEntityCode("LE-PILOT-01");
        order.setCurrencyCode("CNY");
        order.setStatus("CONFIRMED");
        order.setCreditFrozen(creditFrozen);
        return order;
    }

    private SalOrderLine orderLine(BigDecimal qty, BigDecimal fulfilled, BigDecimal returned) {
        SalOrderLine line = new SalOrderLine();
        line.setId(20L);
        line.setTenantId(1L);
        line.setOrderId(9L);
        line.setSkuCode("SKU-1");
        line.setQuantity(qty);
        line.setFulfilledQty(fulfilled);
        line.setReturnedQty(returned);
        line.setTotalAmount(new BigDecimal("1000.00"));
        return line;
    }
}
