package com.omni.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.mqlog.posting.StockPostingEvent;
import com.omni.common.mqlog.posting.StockPostingProjection;
import com.omni.sales.entity.SalFulfillment;
import com.omni.sales.entity.SalStockPosting;
import com.omni.sales.mapper.SalFulfillmentMapper;
import com.omni.sales.mapper.SalStockPostingMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 销售履约的库存与财务结果投影。 */
@Service
@RequiredArgsConstructor
public class SalStockPostingService {

    private final SalFulfillmentMapper fulfillmentMapper;
    private final SalStockPostingMapper postingMapper;
    private final ObjectMapper objectMapper;

    /** 返回可供财务按同一日期范围复核的销售交付及销退回执。 */
    public StockClosingContracts.Summary closingStockActions(Long tenantId, String legalEntityCode,
            LocalDate fromDate, LocalDate asOfDate) {
        if (fromDate != null && fromDate.isAfter(asOfDate)) {
            throw new BusinessException(400, "期初日期晚于关账截止日");
        }
        return new StockClosingContracts.Summary(tenantId, legalEntityCode, fromDate, asOfDate,
                postingMapper.closingProgress(tenantId, legalEntityCode, fromDate, asOfDate));
    }

    /**
     * 在一个销售事务内核对来源动作并登记收件和投影。
     *
     * @param event 已解析的来源结果
     * @param raw 原始事件
     */
    @Transactional(rollbackFor = Exception.class)
    public void receive(StockPostingEvent event, Map<String, Object> raw) {
        Long tenantId = event.tenantId();
        if (postingMapper.recordEvent(tenantId, event.eventType(), event.eventId(),
                StockPostingEvent.encode(raw, objectMapper)) == 0) {
            String existing = postingMapper.storedEvent(tenantId, event.eventType(), event.eventId());
            if (existing == null || !event.equals(event.restore(existing, objectMapper))) {
                throw new BusinessException(409, "销售过账投影收到不同的同 ID 事件");
            }
            return;
        }

        String actionType = "SALES_COGS".equals(event.postingType()) ? "DELIVER" : "RETURN";
        SalFulfillment fulfillment = fulfillmentMapper.selectOne(new LambdaQueryWrapper<SalFulfillment>()
                .eq(SalFulfillment::getTenantId, tenantId)
                .eq(SalFulfillment::getActionId, event.sourceActionId())
                .eq(SalFulfillment::getActionType, actionType)
                .eq(SalFulfillment::getStatus, "POSTED"));
        if (fulfillment == null) {
            throw new BusinessException(409, "销售过账结果尚未关联已提交的履约动作");
        }
        if (event.movementId() != null && (!event.movementId().equals(fulfillment.getInventoryRefId())
                || event.sourceDocumentId() != null
                    && !event.sourceDocumentId().equals("SO-" + fulfillment.getOrderId()))) {
            throw new BusinessException(409, "库存移动与销售履约的源单或移动引用不一致");
        }
        String kind = event.sourceKind().name();
        postingMapper.reserve(tenantId, kind, fulfillment.getId(), event.sourceActionId(), event.postingType());
        SalStockPosting result = postingMapper.lockAction(tenantId, kind, event.sourceActionId(), event.postingType());
        if (result.apply(fulfillment.getId(), event)) {
            postingMapper.updateById(result);
        }
    }

    /**
     * 查询已由上游订单权限检查的履约行。
     *
     * @param tenantId 当前用户租户
     * @param fulfillmentIds 本次可见的履约行
     * @return 履约行到已处理结果的映射
     */
    public Map<Long, List<StockPostingProjection.View>> byFulfillments(Long tenantId, Collection<Long> fulfillmentIds) {
        if (fulfillmentIds.isEmpty()) {
            return Map.of();
        }
        return postingMapper.selectList(new LambdaQueryWrapper<>(SalStockPosting.class)
                        .eq(SalStockPosting::getTenantId, tenantId)
                        .eq(SalStockPosting::getSourceKind, StockPostingEvent.SourceKind.SALES_FULFILLMENT.name())
                        .in(SalStockPosting::getSourceId, fulfillmentIds)
                        .orderByAsc(SalStockPosting::getId))
                .stream().collect(Collectors.groupingBy(SalStockPosting::getSourceId,
                        Collectors.mapping(SalStockPosting::toView, Collectors.toList())));
    }
}
