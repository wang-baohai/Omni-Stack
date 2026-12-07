package com.omni.sales.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.sales.dto.SalesDemandDtos;
import com.omni.sales.entity.SalOrder;
import com.omni.sales.entity.SalOrderLine;
import com.omni.sales.mapper.SalOrderLineMapper;
import com.omni.sales.mapper.SalOrderMapper;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sales 未履约需求内部查询。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/sales")
@RequiredArgsConstructor
public class InternalSalesDemandController {

    private final SalOrderMapper orderMapper;
    private final SalOrderLineMapper lineMapper;

    /**
     * 查询未履约销售需求。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param from 起始日期
     * @param to 截止日期
     * @return 需求
     */
    @GetMapping("/demand")
    public R<SalesDemandDtos.DemandView> demand(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate from,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate to) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "sales-internal"));
        try {
            List<SalOrder> orders = orderMapper.selectList(new LambdaQueryWrapper<SalOrder>()
                    .eq(SalOrder::getTenantId, tenantId)
                    .eq(SalOrder::getStatus, "CONFIRMED")
                    .ge(SalOrder::getCreateTime, from.atStartOfDay())
                    .lt(SalOrder::getCreateTime, to.plusDays(1).atStartOfDay()));
            Map<Long, SalOrder> orderById = new LinkedHashMap<>();
            for (SalOrder order : orders) {
                orderById.put(order.getId(), order);
            }
            List<SalesDemandDtos.DemandLine> lines = new ArrayList<>();
            if (!orderById.isEmpty()) {
                for (SalOrderLine line : lineMapper.selectList(
                        new LambdaQueryWrapper<SalOrderLine>()
                                .eq(SalOrderLine::getTenantId, tenantId)
                                .in(SalOrderLine::getOrderId, orderById.keySet()))) {
                    BigDecimal fulfilled = line.getFulfilledQty().subtract(line.getReturnedQty());
                    BigDecimal remaining = line.getQuantity().subtract(fulfilled);
                    if (remaining.signum() <= 0) {
                        continue;
                    }
                    SalOrder order = orderById.get(line.getOrderId());
                    SalesDemandDtos.DemandLine row = new SalesDemandDtos.DemandLine();
                    row.setLegalEntityCode(order.getLegalEntityCode());
                    row.setOrderNo(order.getOrderNo());
                    row.setSkuId(line.getSkuId());
                    row.setSkuCode(line.getSkuCode());
                    row.setSkuName(line.getSkuName());
                    row.setUnit(line.getUnit());
                    row.setRemainingQty(remaining.toPlainString());
                    row.setDueDate(order.getCreateTime() == null
                            ? to.toString() : order.getCreateTime().toLocalDate().toString());
                    lines.add(row);
                }
            }
            SalesDemandDtos.DemandView view = new SalesDemandDtos.DemandView();
            view.setFromDate(from.toString());
            view.setToDate(to.toString());
            view.setLines(lines);
            return R.ok(view);
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
