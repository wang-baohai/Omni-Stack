package com.omni.procurement.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.procurement.dto.ContractDtos;
import com.omni.procurement.entity.ProcGoodsReceipt;
import com.omni.procurement.entity.ProcGoodsReceiptLine;
import com.omni.procurement.entity.ProcPurchaseOrder;
import com.omni.procurement.entity.ProcPurchaseReturn;
import com.omni.procurement.mapper.ProcGoodsReceiptLineMapper;
import com.omni.procurement.mapper.ProcGoodsReceiptMapper;
import com.omni.procurement.mapper.ProcPurchaseOrderMapper;
import com.omni.procurement.mapper.ProcPurchaseReturnMapper;
import com.omni.procurement.service.SupplierPerformanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 供应商履约摘要实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class SupplierPerformanceServiceImpl implements SupplierPerformanceService {

    private final ProcPurchaseOrderMapper orderMapper;
    private final ProcGoodsReceiptMapper receiptMapper;
    private final ProcGoodsReceiptLineMapper receiptLineMapper;
    private final ProcPurchaseReturnMapper returnMapper;

    /** {@inheritDoc} */
    @Override
    public ContractDtos.PerformanceView performance(
            Long tenantId, Long supplierId, LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<ProcPurchaseOrder> orders = orderMapper.selectList(
                new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .eq(ProcPurchaseOrder::getSupplierId, supplierId)
                        .ge(ProcPurchaseOrder::getCreateTime, start)
                        .lt(ProcPurchaseOrder::getCreateTime, end));
        Map<Long, ProcPurchaseOrder> byId = new LinkedHashMap<>();
        BigDecimal ordered = BigDecimal.ZERO;
        for (ProcPurchaseOrder order : orders) {
            byId.put(order.getId(), order);
            if (!"CANCELLED".equals(order.getStatus())) {
                ordered = ordered.add(order.getTotalAmount());
            }
        }
        BigDecimal received = BigDecimal.ZERO;
        BigDecimal rejected = BigDecimal.ZERO;
        long onTime = 0;
        long late = 0;
        if (!byId.isEmpty()) {
            List<ProcGoodsReceipt> receipts = receiptMapper.selectList(
                    new LambdaQueryWrapper<ProcGoodsReceipt>()
                            .eq(ProcGoodsReceipt::getTenantId, tenantId)
                            .eq(ProcGoodsReceipt::getStatus, "CONFIRMED")
                            .in(ProcGoodsReceipt::getPoId, byId.keySet())
                            .ge(ProcGoodsReceipt::getReceiveTime, start)
                            .lt(ProcGoodsReceipt::getReceiveTime, end));
            Set<Long> receiptIds = new LinkedHashSet<>();
            for (ProcGoodsReceipt receipt : receipts) {
                receiptIds.add(receipt.getId());
                ProcPurchaseOrder order = byId.get(receipt.getPoId());
                LocalDate expected = order == null ? null : order.getExpectedDeliveryDate();
                if (expected != null && receipt.getReceiveTime() != null
                        && receipt.getReceiveTime().toLocalDate().isAfter(expected)) {
                    late++;
                } else {
                    onTime++;
                }
            }
            if (!receiptIds.isEmpty()) {
                for (ProcGoodsReceiptLine line : receiptLineMapper.selectList(
                        new LambdaQueryWrapper<ProcGoodsReceiptLine>()
                                .eq(ProcGoodsReceiptLine::getTenantId, tenantId)
                                .in(ProcGoodsReceiptLine::getGoodsReceiptId, receiptIds))) {
                    received = received.add(line.getReceivedQuantity());
                    if ("FAIL".equals(line.getQualityStatus())) {
                        rejected = rejected.add(line.getReceivedQuantity());
                    }
                }
            }
        }
        BigDecimal returned = BigDecimal.ZERO;
        if (!byId.isEmpty()) {
            for (ProcPurchaseReturn purchaseReturn : returnMapper.selectList(
                    new LambdaQueryWrapper<ProcPurchaseReturn>()
                            .eq(ProcPurchaseReturn::getTenantId, tenantId)
                            .in(ProcPurchaseReturn::getPoId, byId.keySet())
                            .ge(ProcPurchaseReturn::getCreateTime, start)
                            .lt(ProcPurchaseReturn::getCreateTime, end))) {
                returned = returned.add(purchaseReturn.getQuantity());
            }
        }
        ContractDtos.PerformanceView view = new ContractDtos.PerformanceView();
        view.setSupplierId(supplierId);
        view.setPurchaseOrderCount(byId.size());
        view.setOrderedAmount(ordered.toPlainString());
        view.setReceivedQuantity(received.toPlainString());
        view.setRejectedQuantity(rejected.toPlainString());
        view.setReturnedQuantity(returned.toPlainString());
        view.setOnTimeReceipts(onTime);
        view.setLateReceipts(late);
        view.setFromDate(from.toString());
        view.setToDate(to.toString());
        return view;
    }
}
