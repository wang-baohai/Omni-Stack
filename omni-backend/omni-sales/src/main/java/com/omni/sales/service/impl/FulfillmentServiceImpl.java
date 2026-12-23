package com.omni.sales.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.sales.client.InventoryInternalClient;
import com.omni.sales.client.FinanceInternalClient;
import com.omni.sales.dto.FulfillmentDtos;
import com.omni.sales.entity.SalFulfillment;
import com.omni.sales.entity.SalOrder;
import com.omni.sales.entity.SalOrderLine;
import com.omni.sales.mapper.SalFulfillmentMapper;
import com.omni.sales.mapper.SalOrderLineMapper;
import com.omni.sales.mapper.SalOrderMapper;
import com.omni.sales.service.FulfillmentService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;

/**
 * 销售履约服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FulfillmentServiceImpl implements FulfillmentService {

    private final SalOrderMapper orderMapper;
    private final SalOrderLineMapper lineMapper;
    private final SalFulfillmentMapper fulfillmentMapper;
    private final InventoryInternalClient inventoryClient;
    private final FinanceInternalClient financeInternalClient;

    @Value("${omni.sales.pilot-warehouse-code:WH-PILOT-01}")
    private String warehouseCode = "WH-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public FulfillmentDtos.FulfillmentView reserve(
            Long tenantId, Long orderId, FulfillmentDtos.ReserveCmd command) {
        OrderLine target = requireLine(tenantId, orderId, command.getLineId());
        SalOrderLine line = target.line();
        BigDecimal quantity = scale(command.getQuantity());
        SalFulfillment existing = existingAction(line, command.getActionId(), "RESERVE", quantity);
        if (existing != null) {
            return view(existing);
        }
        BigDecimal remaining = line.getQuantity().subtract(line.getFulfilledQty());
        if (target.openingDate() != null) {
            remaining = remaining.subtract(heldQuantity(activeReservations(line)));
        }
        if (quantity.compareTo(remaining) > 0) {
            throw new BusinessException(409, "预留数量超过订单行剩余数量");
        }
        InventoryInternalClient.ReserveCommand request = new InventoryInternalClient.ReserveCommand();
        request.setWarehouseCode(warehouseCode);
        request.setSkuCode(line.getSkuCode());
        request.setQuantity(quantity.toPlainString());
        request.setSourceActionId(command.getActionId());
        InventoryInternalClient.ReservationResult result = call(
                () -> inventoryClient.reserve(tenantId, tenantId, request));
        SalFulfillment fulfillment = new SalFulfillment();
        fulfillment.setTenantId(tenantId);
        fulfillment.setOrderId(orderId);
        fulfillment.setOrderLineId(line.getId());
        fulfillment.setProjectId(line.getProjectId());
        fulfillment.setActionType("RESERVE");
        fulfillment.setActionId(command.getActionId());
        fulfillment.setQuantity(quantity);
        if (target.openingDate() != null) {
            fulfillment.setRemainingQuantity(quantity);
        }
        fulfillment.setStatus("ACTIVE");
        fulfillment.setInventoryRefId(result.getId());
        fulfillment.setVersion(0);
        fulfillment.setDeleted(0);
        fulfillment.setCreateBy("sales");
        fulfillment.setUpdateBy("sales");
        fulfillmentMapper.insert(fulfillment);
        return view(fulfillment);
    }

    /** 客户销退时同步释放对应的在途冻结额度（仅针对已冻结信控的订单，按订单 ID 绑定上限与确定性幂等键）。 */
    private void requireReturnUnfreeze(Long tenantId, Long orderId, SalOrderLine line,
                                       BigDecimal quantity, String commandActionId) {
        if (financeInternalClient == null) {
            return;
        }
        SalOrder order = orderMapper.selectOne(new LambdaQueryWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, tenantId).eq(SalOrder::getId, orderId).last("LIMIT 1"));
        if (order == null || !Integer.valueOf(1).equals(order.getCreditFrozen())
                || line.getQuantity() == null || line.getQuantity().signum() <= 0
                || line.getTotalAmount() == null) {
            return;
        }
        BigDecimal amount = line.getTotalAmount().multiply(quantity)
                .divide(line.getQuantity(), 2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            return;
        }
        FinanceInternalClient.CreditFreezeRequest request = new FinanceInternalClient.CreditFreezeRequest();
        request.setPartnerId(order.getPartnerId());
        request.setLegalEntityCode(order.getLegalEntityCode());
        request.setCurrencyCode(order.getCurrencyCode());
        request.setRoleCode("CUSTOMER");
        request.setAmount(amount);
        request.setSourceType("SALES_RETURN");
        request.setSourceId(orderId);
        request.setOrderId(orderId);
        request.setSourceNo(order.getOrderNo());
        request.setActionId("SO_RETURN_UNFREEZE:" + orderId + ":" + commandActionId);
        R<FinanceInternalClient.CreditFreezeResult> response;
        try {
            response = financeInternalClient.unfreeze(tenantId, request);
        } catch (FeignException exception) {
            throw new BusinessException(503, "信控服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "信控服务返回异常");
        }
        if (!response.getData().isAllowed()) {
            throw new BusinessException(409, "CREDIT_UNFREEZE_FAILED:" + response.getData().getReason());
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public FulfillmentDtos.FulfillmentView deliver(
            Long tenantId, Long orderId, FulfillmentDtos.DeliverCmd command) {
        OrderLine target = requireLine(tenantId, orderId, command.getLineId());
        SalOrderLine line = target.line();
        BigDecimal quantity = scale(command.getQuantity());
        SalFulfillment existing = existingAction(line, command.getActionId(), "DELIVER", quantity);
        if (existing != null) {
            if (target.openingDate() != null) {
                var reservation = existing.getOriginalActionId() == null
                        ? null : byAction(tenantId, existing.getOriginalActionId());
                if (!Objects.equals(command.getReservationId(), reservation == null ? null : reservation.getInventoryRefId())) {
                    throw new BusinessException(409, "相同出库动作已绑定其他预留");
                }
            }
            requireOpeningReplayDate(existing, command.getBusinessDate());
            return view(existing);
        }
        LocalDate date = resolveBusinessDate(target, command.getBusinessDate());
        BigDecimal remaining = line.getQuantity().subtract(line.getFulfilledQty());
        if (quantity.compareTo(remaining) > 0) {
            throw new BusinessException(409, "出库数量超过订单行剩余数量");
        }
        SalFulfillment reservation = target.openingDate() == null ? null
                : requireOpeningDelivery(line, command.getReservationId(), remaining, quantity);
        InventoryInternalClient.IssueCommand request = new InventoryInternalClient.IssueCommand();
        request.setWarehouseCode(warehouseCode);
        request.setSkuCode(line.getSkuCode());
        request.setQuantity(quantity.toPlainString());
        request.setSourceActionId(command.getActionId());
        request.setSourceDocumentId("SO-" + orderId);
        request.setReservationId(command.getReservationId());
        request.setBusinessDate(command.getBusinessDate());
        InventoryInternalClient.IssueResult result = call(
                () -> inventoryClient.issue(tenantId, tenantId, request));
        int updated = lineMapper.update(null, new LambdaUpdateWrapper<SalOrderLine>()
                .eq(SalOrderLine::getTenantId, tenantId)
                .eq(SalOrderLine::getId, line.getId())
                .apply("fulfilled_qty + {0} <= quantity", quantity)
                .setSql("fulfilled_qty = fulfilled_qty + " + quantity.toPlainString())
                .setSql("version = version + 1"));
        if (updated == 0) {
            throw new BusinessException(409, "订单行可履约数量不足");
        }
        SalFulfillment fulfillment = new SalFulfillment();
        fulfillment.setTenantId(tenantId);
        fulfillment.setOrderId(orderId);
        fulfillment.setOrderLineId(line.getId());
        fulfillment.setProjectId(line.getProjectId());
        fulfillment.setActionType("DELIVER");
        fulfillment.setActionId(command.getActionId());
        fulfillment.setQuantity(quantity);
        fulfillment.setStatus("POSTED");
        fulfillment.setInventoryRefId(result.getMovementId());
        fulfillment.setBusinessDate(date);
        if (reservation != null) {
            BigDecimal stillHeld = reservation.getRemainingQuantity().subtract(quantity);
            reservation.setRemainingQuantity(stillHeld);
            reservation.setStatus(stillHeld.signum() == 0 ? "CONSUMED" : "ACTIVE");
            if (fulfillmentMapper.updateById(reservation) != 1) {
                throw new BusinessException(409, "销售预留更新冲突，请按原动作重试");
            }
            fulfillment.setOriginalActionId(reservation.getActionId());
        }
        fulfillment.setUnitCost(decimal(result.getUnitCost()));
        fulfillment.setValue(decimal(result.getValue()));
        fulfillment.setVersion(0);
        fulfillment.setDeleted(0);
        fulfillment.setCreateBy("sales");
        fulfillment.setUpdateBy("sales");
        fulfillmentMapper.insert(fulfillment);
        return view(fulfillment);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public FulfillmentDtos.FulfillmentView returnGoods(
            Long tenantId, Long orderId, FulfillmentDtos.ReturnCmd command) {
        OrderLine target = requireLine(tenantId, orderId, command.getLineId());
        SalOrderLine line = target.line();
        BigDecimal quantity = scale(command.getQuantity());
        SalFulfillment existing = existingAction(line, command.getActionId(), "RETURN", quantity);
        if (existing != null) {
            if (!command.getDeliverActionId().equals(existing.getOriginalActionId())) {
                throw new BusinessException(409, "相同动作 ID 提交了不同的源交付");
            }
            requireOpeningReplayDate(existing, command.getBusinessDate());
            return view(existing);
        }
        LocalDate date = resolveBusinessDate(target, command.getBusinessDate());
        SalFulfillment delivery = byAction(tenantId, command.getDeliverActionId());
        if (delivery == null || !"DELIVER".equals(delivery.getActionType())
                || !"POSTED".equals(delivery.getStatus()) || !line.getId().equals(delivery.getOrderLineId())) {
            throw new BusinessException(409, "源交付不属于当前销售订单行");
        }
        BigDecimal returnable = line.getFulfilledQty().subtract(line.getReturnedQty());
        if (quantity.compareTo(returnable) > 0) {
            throw new BusinessException(409, "销退数量超过已交付可退数量");
        }
        InventoryInternalClient.ReturnCommand request = new InventoryInternalClient.ReturnCommand();
        request.setWarehouseCode(warehouseCode);
        request.setSkuCode(line.getSkuCode());
        request.setQuantity(quantity.toPlainString());
        request.setSourceActionId(command.getActionId());
        request.setOriginalIssueActionId(command.getDeliverActionId());
        request.setSourceDocumentId("SO-" + orderId);
        request.setBusinessDate(command.getBusinessDate());
        InventoryInternalClient.ReturnResult result = call(
                () -> inventoryClient.customerReturn(tenantId, tenantId, request));
        int updated = lineMapper.update(null, new LambdaUpdateWrapper<SalOrderLine>()
                .eq(SalOrderLine::getTenantId, tenantId)
                .eq(SalOrderLine::getId, line.getId())
                .apply("returned_qty + {0} <= fulfilled_qty", quantity)
                .setSql("returned_qty = returned_qty + " + quantity.toPlainString())
                .setSql("version = version + 1"));
        if (updated == 0) {
            throw new BusinessException(409, "订单行可退数量不足");
        }
        SalFulfillment fulfillment = new SalFulfillment();
        fulfillment.setTenantId(tenantId);
        fulfillment.setOrderId(orderId);
        fulfillment.setOrderLineId(line.getId());
        fulfillment.setProjectId(line.getProjectId());
        fulfillment.setActionType("RETURN");
        fulfillment.setActionId(command.getActionId());
        fulfillment.setQuantity(quantity);
        fulfillment.setStatus("POSTED");
        fulfillment.setInventoryRefId(result.getMovementId());
        fulfillment.setOriginalActionId(command.getDeliverActionId());
        fulfillment.setBusinessDate(date);
        fulfillment.setUnitCost(decimal(result.getUnitCost()));
        fulfillment.setValue(decimal(result.getValue()));
        fulfillment.setVersion(0);
        fulfillment.setDeleted(0);
        fulfillment.setCreateBy("sales");
        fulfillment.setUpdateBy("sales");
        fulfillmentMapper.insert(fulfillment);
        requireReturnUnfreeze(tenantId, orderId, line, quantity, command.getActionId());
        return view(fulfillment);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public FulfillmentDtos.FulfillmentView release(Long tenantId, String actionId) {
        SalFulfillment fulfillment = byAction(tenantId, actionId);
        if (fulfillment == null || !"RESERVE".equals(fulfillment.getActionType())) {
            throw new BusinessException(404, "预留动作不存在");
        }
        if (fulfillment.getRemainingQuantity() != null) {
            requireLine(tenantId, fulfillment.getOrderId(), fulfillment.getOrderLineId());
            fulfillment = byAction(tenantId, actionId);
        }
        if ("RELEASED".equals(fulfillment.getStatus()) || "CONSUMED".equals(fulfillment.getStatus())) {
            return view(fulfillment);
        }
        Long inventoryId = fulfillment.getInventoryRefId();
        call(() -> inventoryClient.release(tenantId, tenantId, inventoryId));
        fulfillmentMapper.update(null, new LambdaUpdateWrapper<SalFulfillment>()
                .eq(SalFulfillment::getTenantId, tenantId)
                .eq(SalFulfillment::getId, fulfillment.getId())
                .set(SalFulfillment::getStatus, "RELEASED")
                .set(fulfillment.getRemainingQuantity() != null, SalFulfillment::getRemainingQuantity, BigDecimal.ZERO)
                .setSql("version = version + 1"));
        fulfillment.setStatus("RELEASED");
        if (fulfillment.getRemainingQuantity() != null) {
            fulfillment.setRemainingQuantity(BigDecimal.ZERO);
        }
        return view(fulfillment);
    }

    /** {@inheritDoc} */
    @Override
    public List<FulfillmentDtos.FulfillmentView> list(Long tenantId, Long orderId) {
        return fulfillmentMapper.selectList(new LambdaQueryWrapper<SalFulfillment>()
                        .eq(SalFulfillment::getTenantId, tenantId)
                        .eq(SalFulfillment::getOrderId, orderId)
                        .orderByAsc(SalFulfillment::getId))
                .stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<FulfillmentDtos.FulfillmentView> projectMovements(Long tenantId, Long projectId, Long afterId) {
        return fulfillmentMapper.selectList(new LambdaQueryWrapper<SalFulfillment>()
                        .eq(SalFulfillment::getTenantId, tenantId)
                        .eq(SalFulfillment::getProjectId, projectId)
                        .gt(SalFulfillment::getId, afterId == null ? 0L : afterId)
                        .eq(SalFulfillment::getStatus, "POSTED")
                        .in(SalFulfillment::getActionType, "DELIVER", "RETURN")
                        .isNotNull(SalFulfillment::getInventoryRefId)
                        .orderByAsc(SalFulfillment::getId)
                        .last("LIMIT 100"))
                .stream().map(this::view).toList();
    }

    private OrderLine requireLine(Long tenantId, Long orderId, Long lineId) {
        SalOrder order = orderMapper.selectOne(new LambdaQueryWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, tenantId)
                .eq(SalOrder::getId, orderId)
                .last("LIMIT 1"));
        if (order == null || !"CONFIRMED".equals(order.getStatus())) {
            throw new BusinessException(409, "销售订单不存在或未确认");
        }
        SalOrderLine line = lineMapper.selectOne(new LambdaQueryWrapper<SalOrderLine>()
                .eq(SalOrderLine::getTenantId, tenantId)
                .eq(SalOrderLine::getId, lineId)
                .eq(SalOrderLine::getOrderId, orderId)
                .last("FOR UPDATE"));
        if (line == null) {
            throw new BusinessException(404, "订单行不存在");
        }
        return new OrderLine(line, order.getOpeningDate());
    }

    private List<SalFulfillment> activeReservations(SalOrderLine line) {
        return fulfillmentMapper.selectList(new LambdaQueryWrapper<SalFulfillment>()
                .eq(SalFulfillment::getTenantId, line.getTenantId())
                .eq(SalFulfillment::getOrderLineId, line.getId())
                .eq(SalFulfillment::getActionType, "RESERVE").eq(SalFulfillment::getStatus, "ACTIVE")
                .isNotNull(SalFulfillment::getRemainingQuantity));
    }

    private BigDecimal heldQuantity(List<SalFulfillment> rows) {
        return rows.stream().map(SalFulfillment::getRemainingQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private SalFulfillment requireOpeningDelivery(SalOrderLine line, Long reservationId,
                                                  BigDecimal remaining, BigDecimal quantity) {
        List<SalFulfillment> held = activeReservations(line);
        if (reservationId == null) {
            if (remaining.subtract(heldQuantity(held)).compareTo(quantity) < 0) {
                throw new BusinessException(409, "未结销售行的无预留数量不足");
            }
            return null;
        }
        return held.stream().filter(row -> reservationId.equals(row.getInventoryRefId())
                        && row.getRemainingQuantity().compareTo(quantity) >= 0)
                .findFirst().orElseThrow(() -> new BusinessException(409, "该订单行的预留不存在或余额不足"));
    }

    private LocalDate resolveBusinessDate(OrderLine target, String value) {
        if (value == null) {
            if (target.openingDate() != null) {
                throw new BusinessException(400, "未结销售履约须提供实际业务日期");
            }
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (target.openingDate() != null && date.isBefore(target.openingDate())) {
                throw new BusinessException(409, "履约日期早于销售订单切换日");
            }
            return date;
        } catch (DateTimeParseException exception) {
            throw new BusinessException(400, "履约日期格式无效");
        }
    }

    private void requireOpeningReplayDate(SalFulfillment existing, String date) {
        if (existing.getBusinessDate() != null && date != null && !date.equals(existing.getBusinessDate().toString())) {
            throw new BusinessException(409, "相同动作已绑定其他履约日期");
        }
    }

    private record OrderLine(SalOrderLine line, LocalDate openingDate) {
    }

    private SalFulfillment existingAction(SalOrderLine line, String actionId, String type, BigDecimal quantity) {
        SalFulfillment existing = byAction(line.getTenantId(), actionId);
        if (existing != null && (!line.getId().equals(existing.getOrderLineId())
                || !type.equals(existing.getActionType()) || quantity.compareTo(existing.getQuantity()) != 0)) {
            throw new BusinessException(409, "相同动作 ID 提交了不同的订单行或履约数量");
        }
        return existing;
    }

    private SalFulfillment byAction(Long tenantId, String actionId) {
        return fulfillmentMapper.selectOne(new LambdaQueryWrapper<SalFulfillment>()
                .eq(SalFulfillment::getTenantId, tenantId)
                .eq(SalFulfillment::getActionId, actionId)
                .last("LIMIT 1"));
    }

    private <T> T call(java.util.function.Supplier<R<T>> supplier) {
        R<T> response;
        try {
            response = supplier.get();
        } catch (FeignException exception) {
            throw new BusinessException(503, "库存服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, response == null ? "库存服务无响应"
                    : response.getMessage());
        }
        return response.getData();
    }

    private BigDecimal scale(BigDecimal value) {
        return value.setScale(6, RoundingMode.HALF_UP);
    }

    private BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private FulfillmentDtos.FulfillmentView view(SalFulfillment fulfillment) {
        FulfillmentDtos.FulfillmentView view = new FulfillmentDtos.FulfillmentView();
        view.setId(fulfillment.getId());
        view.setOrderId(fulfillment.getOrderId());
        view.setOrderLineId(fulfillment.getOrderLineId());
        view.setProjectId(fulfillment.getProjectId());
        view.setActionType(fulfillment.getActionType());
        view.setActionId(fulfillment.getActionId());
        view.setQuantity(fulfillment.getQuantity().toPlainString());
        if (fulfillment.getRemainingQuantity() != null) {
            view.setRemainingQuantity(fulfillment.getRemainingQuantity().toPlainString());
        }
        view.setStatus(fulfillment.getStatus());
        view.setInventoryRefId(fulfillment.getInventoryRefId());
        view.setOriginalActionId(fulfillment.getOriginalActionId());
        view.setUnitCost(fulfillment.getUnitCost() == null ? null
                : fulfillment.getUnitCost().toPlainString());
        view.setValue(fulfillment.getValue() == null ? null
                : fulfillment.getValue().toPlainString());
        return view;
    }
}
