package com.omni.common.service.erp;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BiFunction;

/** 在调用服务自己的 Schema 上校验、登记并重放未结订单导入。 */
@RequiredArgsConstructor
public final class OrderOpeningStore {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    /** 持有同一批次锁，订单、订单行和回执加入调用方的本地事务。 */
    public OrderOpeningDtos.Receipt importOrders(ServiceRequestIdentity actor, OrderOpeningDtos.Batch request,
            int amountScale, BiFunction<Long, OrderOpeningDtos.Batch, List<OrderOpeningDtos.ImportedOrder>> writer) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("未结订单导入需要本地事务");
        }
        OrderOpeningDtos.Batch batch = normalize(request, amountScale);
        String hash = fingerprint(batch);
        Long tenantId = actor.tenantId();
        jdbc.update("""
                INSERT INTO erp_order_opening_batch (tenant_id, batch_key, payload_sha256, create_by)
                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE id = id
                """, tenantId, batch.batchKey(), hash, actor.username());
        BatchRecord record = get(tenantId, batch.batchKey(), true);
        if (!hash.equals(record.hash())) {
            throw new BusinessException(409, "相同切换批次已关联不同订单清单");
        }
        if (record.receipt() != null) {
            return decode(record);
        }
        List<OrderOpeningDtos.ImportedOrder> orders;
        try {
            orders = writer.apply(record.id(), batch);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "该旧账订单或来源键已在本法人导入");
        }
        var receipt = new OrderOpeningDtos.Receipt(record.id(), "MATCHED", batch.batchKey(), batch.sourceSystem(),
                batch.legalEntityCode(), batch.currencyCode(), batch.cutoverDate(), batch.approvalRef(),
                batch.expectedOrderCount(), batch.expectedOpenLineCount(), batch.expectedNetAmount().toPlainString(), orders);
        int updated = jdbc.update("""
                UPDATE erp_order_opening_batch SET receipt_json = ?
                WHERE tenant_id = ? AND id = ? AND receipt_json IS NULL
                """, json.writeValueAsString(receipt), tenantId, record.id());
        if (updated != 1) {
            throw new BusinessException(409, "切换回执写入冲突，请按原批次回查");
        }
        return receipt;
    }

    /** 查询本租户的已落地回执。 */
    public OrderOpeningDtos.Receipt receipt(Long tenantId, String key) {
        return decode(get(tenantId, key.strip(), false));
    }

    /** 读取同租户、法人和日期的全部已完成批次，只返回控制申报和回执编号。 */
    public List<OrderOpeningDtos.CutoverReceipt> cutoverReceipts(Long tenantId, String entity, LocalDate date) {
        return jdbc.query("""
                SELECT receipt_json FROM erp_order_opening_batch
                WHERE tenant_id = ? AND JSON_UNQUOTE(JSON_EXTRACT(receipt_json, '$.legalEntityCode')) = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(receipt_json, '$.cutoverDate')) = ?
                ORDER BY batch_key
                """, (rs, index) -> {
                    var receipt = json.readValue(rs.getString("receipt_json"), OrderOpeningDtos.Receipt.class);
                    return new OrderOpeningDtos.CutoverReceipt(receipt.id(), receipt.batchKey(),
                            receipt.legalEntityCode(), receipt.currencyCode(), receipt.cutoverDate(),
                            receipt.approvalRef(), receipt.orderCount(), receipt.openLineCount(), receipt.netAmount());
                }, tenantId, entity, date.toString());
    }

    private BatchRecord get(Long tenantId, String key, boolean lock) {
        String query = """
                SELECT id, payload_sha256, receipt_json FROM erp_order_opening_batch
                WHERE tenant_id = ? AND batch_key = ?
                """;
        return jdbc.query(query + (lock ? " FOR UPDATE" : ""), (rs, n) ->
                        new BatchRecord(rs.getLong("id"), rs.getString("payload_sha256"), rs.getString("receipt_json")),
                        tenantId, key)
                .stream().findFirst().orElseThrow(() -> new BusinessException(404, "未找到该切换批次"));
    }

    private OrderOpeningDtos.Receipt decode(BatchRecord record) {
        if (record.receipt() == null) {
            throw new BusinessException(409, "批次未完成，请核对原切换清单");
        }
        return json.readValue(record.receipt(), OrderOpeningDtos.Receipt.class);
    }

    private OrderOpeningDtos.Batch normalize(OrderOpeningDtos.Batch request, int amountScale) {
        if (request.cutoverDate().isAfter(LocalDate.now())) {
            throw new BusinessException(409, "切换日尚未到达");
        }
        List<OrderOpeningDtos.Order> orders = request.orders().stream().map(order -> normalizeOrder(order, request.cutoverDate()))
                .sorted(Comparator.comparing(OrderOpeningDtos.Order::sourceOrderId)).toList();
        long sources = orders.stream().map(OrderOpeningDtos.Order::sourceOrderId).distinct().count();
        if (sources != orders.size()) {
            throw new BusinessException(409, "同批含有重复的旧账订单");
        }
        List<OrderOpeningDtos.Line> lines = orders.stream().flatMap(order -> order.lines().stream()).toList();
        long openLines = lines.stream().filter(line -> line.openQty().signum() > 0).count();
        BigDecimal amount = lines.stream().map(line -> line.netAmount(amountScale))
                .reduce(BigDecimal.ZERO.setScale(amountScale), BigDecimal::add);
        if (lines.size() > 200 || amount.precision() > 19
                || orders.size() != request.expectedOrderCount() || openLines != request.expectedOpenLineCount()
                || amount.compareTo(request.expectedNetAmount()) != 0) {
            throw new BusinessException(409, "订单、待结行或未税控制金额与批准清单不符");
        }
        return new OrderOpeningDtos.Batch(request.batchKey().strip(), request.sourceSystem(), request.legalEntityCode(),
                request.currencyCode(), request.cutoverDate(), request.approvalRef().strip(), orders.size(),
                Math.toIntExact(openLines), amount, orders);
    }

    private OrderOpeningDtos.Order normalizeOrder(OrderOpeningDtos.Order source, LocalDate cutoverDate) {
        if (source.orderDate().isAfter(cutoverDate)) {
            throw new BusinessException(409, "旧账订单日期晚于切换日");
        }
        var ids = new HashSet<String>();
        var numbers = new HashSet<Integer>();
        List<OrderOpeningDtos.Line> lines = source.lines().stream().map(line -> {
            String id = line.sourceLineId().strip();
            if (!ids.add(id) || !numbers.add(line.lineNo())) {
                throw new BusinessException(409, "旧账订单内来源行或行号重复");
            }
            String legacyRef = line.legacyRef() == null ? "" : line.legacyRef().strip();
            BigDecimal consumed = line.fulfilledQty().add(line.waivedQty());
            if (line.orderedQty().subtract(consumed).compareTo(line.openQty()) != 0
                    || (consumed.signum() > 0 && legacyRef.isBlank())) {
                throw new BusinessException(409, "旧账已履约、核销或剩余数量缺少可核对依据");
            }
            BigDecimal discount = line.discountRate() == null ? BigDecimal.ZERO : line.discountRate();
            return new OrderOpeningDtos.Line(id, line.lineNo(), line.itemId(), line.unit().strip(),
                    scale(line.orderedQty()), scale(line.fulfilledQty()), scale(line.waivedQty()), scale(line.openQty()),
                    legacyRef, scale(line.unitPrice()), scale(discount), line.projectId(), line.taxConfigurationId());
        }).sorted(Comparator.comparing(OrderOpeningDtos.Line::lineNo)).toList();
        if (lines.stream().noneMatch(line -> line.openQty().signum() > 0)) {
            throw new BusinessException(409, "旧账订单没有待履约数量");
        }
        return new OrderOpeningDtos.Order(source.sourceOrderId().strip(), source.sourceOrderNo().strip(),
                source.orderDate(), source.partnerId(), source.delivery(), lines);
    }

    private BigDecimal scale(BigDecimal value) {
        return value.setScale(6, RoundingMode.UNNECESSARY);
    }

    private String fingerprint(OrderOpeningDtos.Batch batch) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(batch)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("订单切换摘要创建失败", exception);
        }
    }

    private record BatchRecord(Long id, String hash, String receipt) {
    }
}
