package com.omni.procurement.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.mqlog.posting.StockPostingEvent;
import com.omni.common.mqlog.posting.StockPostingEvent.SourceKind;
import com.omni.common.mqlog.posting.StockPostingProjection;
import com.omni.procurement.entity.ProcEventInbox;
import com.omni.procurement.entity.ProcPurchaseReturn;
import com.omni.procurement.entity.ProcStockPosting;
import com.omni.procurement.mapper.ProcEventInboxMapper;
import com.omni.procurement.mapper.ProcStockPostingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 采购收货和退货的库存与财务结果投影。 */
@Service
@RequiredArgsConstructor
public class ProcStockPostingService {

    private final ProcStockPostingMapper postingMapper;
    private final ProcEventInboxMapper inboxMapper;
    private final ObjectMapper objectMapper;

    /** 返回可供财务按同一日期范围复核的采购收货及退货回执。 */
    public StockClosingContracts.Summary closingStockActions(Long tenantId, String legalEntityCode,
            LocalDate fromDate, LocalDate asOfDate) {
        if (fromDate != null && fromDate.isAfter(asOfDate)) {
            throw new BusinessException(400, "期初日期晚于关账截止日");
        }
        return new StockClosingContracts.Summary(tenantId, legalEntityCode, fromDate, asOfDate,
                postingMapper.closingProgress(tenantId, legalEntityCode, fromDate, asOfDate));
    }

    /**
     * 在采购本地事务登记 Inbox 和源单投影。
     *
     * @param event 已解析的来源结果
     * @param raw 原始事件
     */
    @Transactional(rollbackFor = Exception.class)
    public void receive(StockPostingEvent event, Map<String, Object> raw) {
        ProcEventInbox inbox = toInbox(event, raw);
        if (inboxMapper.insertIgnore(inbox) == 0) {
            ProcEventInbox existing = inboxMapper.selectForUpdate(event.tenantId(), inbox.getEventId());
            if (existing == null || !event.equals(event.restore(existing.getPayload(), objectMapper))) {
                throw new BusinessException(409, "采购过账投影收到不同的同 ID 事件");
            }
            return;
        }

        Long sourceId = event.sourceKind() == SourceKind.PURCHASE_RETURN
                ? verifyReturn(event) : verifyReceiptLine(event);
        String kind = event.sourceKind().name();
        postingMapper.reserve(event.tenantId(), kind, sourceId, event.sourceActionId(), event.postingType());
        ProcStockPosting result = postingMapper.lockAction(
                event.tenantId(), kind, event.sourceActionId(), event.postingType());
        if (result.apply(sourceId, event)) {
            postingMapper.updateById(result);
        }
    }

    /**
     * 查询已由采购详情或退货列表校验可见性的源单。
     *
     * @param tenantId 当前用户租户
     * @param kind 本域源单类型
     * @param sourceIds 已授权的本域记录
     * @return 源单到结果的映射
     */
    public Map<Long, List<StockPostingProjection.View>> bySources(
            Long tenantId, SourceKind kind, Collection<Long> sourceIds) {
        if (sourceIds.isEmpty()) {
            return Map.of();
        }
        return postingMapper.selectList(new LambdaQueryWrapper<>(ProcStockPosting.class)
                        .eq(ProcStockPosting::getTenantId, tenantId)
                        .eq(ProcStockPosting::getSourceKind, kind.name())
                        .in(ProcStockPosting::getSourceId, sourceIds)
                        .orderByAsc(ProcStockPosting::getId))
                .stream().collect(Collectors.groupingBy(ProcStockPosting::getSourceId,
                        Collectors.mapping(ProcStockPosting::toView, Collectors.toList())));
    }

    private Long verifyReceiptLine(StockPostingEvent event) {
        String action = event.sourceActionId();
        if (!action.matches("[1-9][0-9]{0,18}:(RECEIPT|RELEASE)")) {
            throw new BusinessException(409, "过账事件未提供可验证的采购收货动作");
        }
        String lineText = action.substring(0, action.indexOf(':'));
        Long lineId;
        try {
            lineId = Long.valueOf(lineText);
        } catch (NumberFormatException exception) {
            throw new BusinessException(409, "过账事件收货行 ID 超出范围");
        }
        Long documentId = postingMapper.confirmedReceiptId(event.tenantId(), lineId);
        if (documentId == null || event.sourceLineId() != null && !lineText.equals(event.sourceLineId())
                || event.sourceDocumentId() != null && !documentId.toString().equals(event.sourceDocumentId())
                || event.movementType() != null && ("RELEASE".equals(event.movementType()) != action.endsWith(":RELEASE"))) {
            throw new BusinessException(409, "过账结果未关联本租户的已确认收货或放行动作");
        }
        return lineId;
    }

    private Long verifyReturn(StockPostingEvent event) {
        ProcPurchaseReturn returned = postingMapper.pendingOrConfirmedReturn(event.tenantId(), event.sourceActionId());
        if (returned == null || event.sourceDocumentId() != null && !event.sourceDocumentId().equals(returned.getReturnNo())
                || event.sourceLineId() != null && !event.sourceLineId().equals(returned.getReceiptLineId().toString())
                || event.movementId() != null && returned.getInventoryMovementId() != null
                    && !event.movementId().equals(returned.getInventoryMovementId())) {
            throw new BusinessException(409, "过账结果未关联本租户的采购退货");
        }
        return returned.getId();
    }

    private ProcEventInbox toInbox(StockPostingEvent event, Map<String, Object> raw) {
        LocalDateTime now = LocalDateTime.now();
        ProcEventInbox inbox = new ProcEventInbox();
        inbox.setTenantId(event.tenantId());
        // C-04 与 C-05 各自定义事件 ID，按协议命名空间适配已有采购 Inbox 的 64 字符键。
        inbox.setEventId(inboxKey(event));
        inbox.setEventType(event.eventType());
        inbox.setSourceService(event.movementId() != null ? "omni-inventory" : "omni-finance");
        inbox.setAggregateType(event.sourceKind().name());
        inbox.setAggregateId(event.sourceActionId());
        inbox.setPayload(StockPostingEvent.encode(raw, objectMapper));
        inbox.setStatus("PROCESSED");
        inbox.setCreateTime(now);
        inbox.setUpdateTime(now);
        return inbox;
    }

    private String inboxKey(StockPostingEvent event) {
        try {
            byte[] key = (event.eventType() + ":" + event.eventId()).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }
}
