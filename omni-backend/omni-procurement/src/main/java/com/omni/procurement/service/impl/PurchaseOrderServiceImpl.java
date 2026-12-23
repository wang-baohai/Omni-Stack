package com.omni.procurement.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.internal.InternalUserDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.common.service.erp.OrderOpeningStore;
import com.omni.procurement.client.AuthInternalClient;
import com.omni.procurement.client.FinanceBudgetClient;
import com.omni.procurement.client.MasterInternalClient;
import com.omni.procurement.client.OpeningStockClient;
import com.omni.procurement.client.SrmInternalClient;
import com.omni.procurement.domain.PurchaseOrderStateMachine;
import com.omni.procurement.domain.RfqStateMachine;
import com.omni.procurement.dto.GoodsReceiptContracts;
import com.omni.procurement.dto.GoodsReceiptContracts.ReceivedTotal;
import com.omni.procurement.dto.PurchaseOrderContracts;
import com.omni.procurement.dto.PurchaseOrderRequests;
import com.omni.procurement.dto.PurchaseOrderViews;
import com.omni.procurement.dto.PurchaseReturnViews;
import com.omni.procurement.dto.SrmSupplierContracts;
import com.omni.procurement.entity.ProcContract;
import com.omni.procurement.entity.ProcMaterial;
import com.omni.procurement.entity.ProcMaterialCategory;
import com.omni.procurement.entity.ProcPurchaseOrder;
import com.omni.procurement.entity.ProcPurchaseOrderClose;
import com.omni.procurement.entity.ProcPurchaseOrderCloseLine;
import com.omni.procurement.entity.ProcPurchaseOrderLine;
import com.omni.procurement.entity.ProcPurchaseReturn;
import com.omni.procurement.entity.ProcRfq;
import com.omni.procurement.entity.ProcRfqLine;
import com.omni.procurement.mapper.ProcGoodsReceiptLineMapper;
import com.omni.procurement.mapper.ProcGoodsReceiptMapper;
import com.omni.procurement.mapper.ProcContractMapper;
import com.omni.procurement.mapper.ProcMaterialCategoryMapper;
import com.omni.procurement.mapper.ProcMaterialMapper;
import com.omni.procurement.mapper.ProcPurchaseOrderCloseLineMapper;
import com.omni.procurement.mapper.ProcPurchaseOrderCloseMapper;
import com.omni.procurement.mapper.ProcPurchaseOrderLineMapper;
import com.omni.procurement.mapper.ProcPurchaseOrderMapper;
import com.omni.procurement.mapper.ProcPurchaseReturnMapper;
import com.omni.common.service.finance.ApprovedTaxProjection;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.procurement.service.PurchaseOrderService;
import com.omni.procurement.service.support.ProcAuditSupport;
import com.omni.procurement.service.support.ProcRecordAccessGuard;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 采购订单服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseOrderServiceImpl implements PurchaseOrderService {

    private static final String DOMAIN_BINDING = "procurement-domain-out-0";
    private static final String CREATED_EVENT = "procurement.purchase-order.created.v1";
    private static final String CONFIRMED_EVENT = "procurement.purchase-order.confirmed.v1";
    private static final BigDecimal ZERO_QUANTITY = new BigDecimal("0.000000");

    private final ProcPurchaseOrderMapper orderMapper;
    private final ProcPurchaseOrderLineMapper lineMapper;
    private final ProcGoodsReceiptLineMapper receiptLineMapper;
    private final ProcGoodsReceiptMapper receiptMapper;
    private final ProcPurchaseReturnMapper purchaseReturnMapper;
    private final ProcPurchaseOrderCloseMapper closeMapper;
    private final ProcPurchaseOrderCloseLineMapper closeLineMapper;
    private final ProcMaterialMapper materialMapper;
    private final ProcMaterialCategoryMapper categoryMapper;
    private final ProcContractMapper contractMapper;
    private final SrmInternalClient srmInternalClient;
    private final MasterInternalClient masterInternalClient;
    private final FinanceBudgetClient financeBudgetClient;
    private final AuthInternalClient authInternalClient;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ProcRecordAccessGuard accessGuard;
    private final ProjectOrderAccess projectAccess;
    private final ApprovedTaxProjection taxes;
    private final OrderOpeningStore openingStore;
    private final OpeningStockClient openingStock;

    /** 试点期允许的法人编码；多法人上线后由 Master 授权范围替换。 */
    @Value("${omni.procurement.pilot-legal-entity:LE-PILOT-01}")
    private String pilotLegalEntity = "LE-PILOT-01";

    @Value("${omni.erp.opening-base-currency:CNY}")
    private String openingCurrency = "CNY";

    @Value("${omni.procurement.budget-code:PROC-PILOT}")
    private String budgetCode = "PROC-PILOT";

    @Value("${omni.procurement.budget-ledger:LEDGER-PILOT-01}")
    private String budgetLedger = "LEDGER-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public OrderOpeningDtos.Receipt importOpeningOrders(OrderOpeningDtos.Batch request) {
        if (!pilotLegalEntity.equals(request.legalEntityCode()) || !openingCurrency.equals(request.currencyCode())) {
            throw new BusinessException(403, "未结采购必须属于当前试点法人及本位币");
        }
        var actor = ServiceIdentityContext.require();
        var receipt = openingStore.importOrders(actor, request, 4, (batchId, batch) -> {
            Map<Long, ProcMaterial> materials = requireOpeningStock(actor.tenantId(), batch);
            Map<Long, SrmSupplierContracts.Summary> suppliers = new LinkedHashMap<>();
            Map<Long, Long> units = new LinkedHashMap<>();
            Set<Long> projects = new LinkedHashSet<>();
            List<OrderOpeningDtos.ImportedOrder> result = new ArrayList<>();
            for (var source : batch.orders()) {
                var delivery = source.delivery();
                if (delivery == null) {
                    throw new BusinessException(400, "未结采购缺少交付资料");
                }
                Long owner = delivery.ownerUserId() == null ? actor.userId() : delivery.ownerUserId();
                Long unit = units.computeIfAbsent(owner, id -> requireOwnerUnit(actor.tenantId(), id));
                var supplier = suppliers.computeIfAbsent(source.partnerId(), id -> requireSupplier(actor.tenantId(), batch.legalEntityCode(), id));
                var order = saveOpeningOrder(batchId, batch, source, supplier, actor.tenantId(), owner, unit);
                var lines = saveOpeningLines(batch, source, order, actor, projects, materials);
                result.add(new OrderOpeningDtos.ImportedOrder(order.getId(), order.getPoNo(), source.sourceOrderId(),
                        source.sourceOrderNo(), source.orderDate(), supplier.getId(), lines));
            }
            return result;
        });
        return requireOpeningReceiptAccess(actor.tenantId(), receipt);
    }

    /** {@inheritDoc} */
    @Override
    public OrderOpeningDtos.Receipt openingReceipt(String batchKey) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return requireOpeningReceiptAccess(tenantId, openingStore.receipt(tenantId, batchKey));
    }

    private OrderOpeningDtos.Receipt requireOpeningReceiptAccess(Long tenantId, OrderOpeningDtos.Receipt receipt) {
        List<Long> orders = receipt.orders().stream().map(OrderOpeningDtos.ImportedOrder::orderId).toList();
        Long accessible = orderMapper.selectCount(new LambdaQueryWrapper<ProcPurchaseOrder>()
                .eq(ProcPurchaseOrder::getTenantId, tenantId).in(ProcPurchaseOrder::getId, orders));
        if (accessible != orders.size()) {
            throw new BusinessException(404, "未找到该切换批次");
        }
        return receipt;
    }

    private Map<Long, ProcMaterial> requireOpeningStock(Long tenantId, OrderOpeningDtos.Batch batch) {
        Map<Long, ProcMaterial> materials = new LinkedHashMap<>();
        Map<String, String> units = new LinkedHashMap<>();
        for (var order : batch.orders()) {
            for (var line : order.lines()) {
                if (line.openQty().signum() > 0) {
                    ProcMaterial material = materials.computeIfAbsent(line.itemId(), id -> requireDirectMaterial(id, line.unit()));
                    if (!line.unit().equals(material.getUnit())) {
                        throw new BusinessException(400, "采购单位与物料基本单位不一致");
                    }
                    units.put(material.getMaterialCode(), material.getUnit());
                }
            }
        }
        List<String> codes = new ArrayList<>(units.keySet());
        int lookupSize = 12;
        for (int from = 0; from < codes.size(); from += lookupSize) {
            // 限制每批 URL 的参数长度，避免切换清单的长编码被代理截断。
            List<String> group = codes.subList(from, Math.min(from + lookupSize, codes.size()));
            Map<String, String> actual = openingScope(tenantId, batch, group);
            if (group.stream().anyMatch(code -> !units.get(code).equals(actual.get(code)))) {
                throw new BusinessException(409, "采购物料缺少同名启用 SKU，或库存基本单位不符");
            }
        }
        return materials;
    }

    private Map<String, String> openingScope(Long tenantId, OrderOpeningDtos.Batch batch, List<String> codes) {
        R<InventoryOpeningContracts.MasterScope> response;
        try {
            response = openingStock.scope(tenantId, tenantId, batch.legalEntityCode(), codes);
        } catch (FeignException exception) {
            throw new BusinessException(503, "主数据校验暂不可用，请按原采购批次重试");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "未结采购的法人或 SKU 尚未与库存主数据核对");
        }
        var scope = response.getData();
        if (!tenantId.equals(scope.tenantId()) || !batch.legalEntityCode().equals(scope.legalEntityCode())
                || !batch.currencyCode().equals(scope.baseCurrency()) || scope.skus() == null) {
            throw new BusinessException(409, "未结采购与库存法人的核对范围不一致");
        }
        Map<String, String> actual = new LinkedHashMap<>();
        for (var sku : scope.skus()) {
            actual.put(sku.code(), sku.baseUnit());
        }
        return actual;
    }

    private ProcPurchaseOrder saveOpeningOrder(Long batchId, OrderOpeningDtos.Batch batch, OrderOpeningDtos.Order source,
            SrmSupplierContracts.Summary supplier, Long tenantId, Long owner, Long unit) {
        var delivery = source.delivery();
        BigDecimal net = source.lines().stream().map(line -> line.netAmount(4))
                .reduce(BigDecimal.ZERO.setScale(4), BigDecimal::add);
        if (net.signum() <= 0) {
            throw new BusinessException(409, "未结采购金额必须大于零");
        }
        var order = new ProcPurchaseOrder();
        order.setTenantId(tenantId);
        order.setPoNo("TMP-" + UUID.randomUUID());
        order.setSourceType("OPENING");
        order.setOpeningSourceKey(batch.sourceSystem() + ":" + source.sourceOrderId());
        order.setOpeningDate(batch.cutoverDate());
        order.setLegalEntityCode(batch.legalEntityCode());
        order.setRequestId("OPENING:" + batchId + ":" + source.sourceOrderId());
        order.setCurrencyCode(batch.currencyCode());
        order.setSupplierId(supplier.getId());
        order.setSupplierNameSnapshot(requiredText(supplier.getName(), "供应商名称", 200));
        order.setTitle(delivery.title().strip());
        order.setExpectedDeliveryDate(delivery.expectedDate());
        order.setDeliveryAddress(delivery.address().strip());
        order.setContactName(delivery.contactName().strip());
        order.setContactPhone(delivery.contactPhone().strip());
        order.setTotalAmount(net);
        order.setStatus(PurchaseOrderStateMachine.CONFIRMED);
        order.setOwnerUserId(owner);
        order.setOwnerUnitId(unit);
        order.setVersion(0);
        order.setDeleted(0);
        ProcAuditSupport.created(order);
        orderMapper.insert(order);
        assignOrderNumber(order);
        return order;
    }

    private List<OrderOpeningDtos.ImportedLine> saveOpeningLines(OrderOpeningDtos.Batch batch,
            OrderOpeningDtos.Order source, ProcPurchaseOrder order, ServiceRequestIdentity actor, Set<Long> projects,
            Map<Long, ProcMaterial> materials) {
        List<OrderOpeningDtos.ImportedLine> result = new ArrayList<>();
        for (var line : source.lines()) {
            if (line.discountRate().signum() != 0) {
                throw new BusinessException(409, "采购原价须使用已确认的未税净单价");
            }
            BigDecimal net = line.netAmount(4);
            Long orderLineId = null;
            if (line.openQty().signum() > 0) {
                if (net.signum() <= 0) {
                    throw new BusinessException(409, "有待交数量的采购行金额必须大于零");
                }
                if (line.projectId() != null && projects.add(line.projectId())) {
                    projectAccess.require(actor, batch.legalEntityCode(), line.projectId());
                }
                ProcMaterial material = materials.get(line.itemId());
                ProcMaterialCategory category = requireDirectCategory(material);
                String tax = taxes.freeze(actor.tenantId(), line.taxConfigurationId(), batch.legalEntityCode(),
                        batch.currencyCode(), batch.cutoverDate(), net);
                var prepared = new PreparedDirectLine(material, category, line.projectId(), line.openQty(),
                        line.unitPrice(), net, 0, order.getExpectedDeliveryDate(), null, tax);
                orderLineId = insertDirectLine(actor.tenantId(), order.getId(), line.lineNo(), prepared).getId();
            }
            result.add(new OrderOpeningDtos.ImportedLine(orderLineId, line, net.toPlainString()));
        }
        return result;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public PageResult<PurchaseOrderViews.Summary> page(PurchaseOrderRequests.Query query) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LambdaQueryWrapper<ProcPurchaseOrder> wrapper = new LambdaQueryWrapper<ProcPurchaseOrder>()
                .eq(ProcPurchaseOrder::getTenantId, tenantId);
        String keyword = trimToNull(query.getKeyword());
        if (keyword != null) {
            wrapper.and(nested -> nested.like(ProcPurchaseOrder::getPoNo, keyword)
                    .or().like(ProcPurchaseOrder::getTitle, keyword)
                    .or().like(ProcPurchaseOrder::getSupplierNameSnapshot, keyword));
        }
        if (query.getRfqId() != null) {
            wrapper.eq(ProcPurchaseOrder::getRfqId, query.getRfqId());
        }
        if (query.getSupplierId() != null) {
            wrapper.eq(ProcPurchaseOrder::getSupplierId, query.getSupplierId());
        }
        if (trimToNull(query.getStatus()) != null) {
            wrapper.eq(ProcPurchaseOrder::getStatus, query.getStatus());
        }
        if (query.getExpectedDeliveryFrom() != null) {
            wrapper.ge(ProcPurchaseOrder::getExpectedDeliveryDate,
                    query.getExpectedDeliveryFrom());
        }
        if (query.getExpectedDeliveryTo() != null) {
            wrapper.le(ProcPurchaseOrder::getExpectedDeliveryDate,
                    query.getExpectedDeliveryTo());
        }
        if (query.getExpectedDeliveryFrom() != null && query.getExpectedDeliveryTo() != null
                && query.getExpectedDeliveryFrom().isAfter(query.getExpectedDeliveryTo())) {
            throw new BusinessException(400, "预计交付日期范围无效");
        }
        wrapper.orderByDesc(ProcPurchaseOrder::getCreateTime)
                .orderByDesc(ProcPurchaseOrder::getId);
        Page<ProcPurchaseOrder> page = orderMapper.selectPage(
                new Page<>(query.getPage(), query.getSize()), wrapper);
        List<PurchaseOrderViews.Summary> records = page.getRecords().stream()
                .map(this::toSummary).toList();
        return new PageResult<>(records, page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public PurchaseOrderViews.Detail get(Long id) {
        return loadVisibleDetail(ServiceIdentityContext.requireTenantId(), id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PurchaseOrderViews.Detail createFromAward(
            ProcRfq rfq,
            List<ProcRfqLine> rfqLines,
            PurchaseOrderContracts.QuotationSnapshot quotation,
            PurchaseOrderRequests.AwardTerms terms) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireAwardInput(tenantId, rfq, rfqLines, quotation, terms);
        ProcPurchaseOrder existing = orderMapper.selectForUpdateByRfq(tenantId, rfq.getId());
        LocalDateTime awardTime = resolveAwardTime(existing);
        PreparedAward prepared = prepareAward(
                rfqLines, quotation, terms, awardTime.toLocalDate());
        if (existing != null) {
            requireSameAward(
                    new ExistingAward(existing, loadLines(tenantId, existing.getId())),
                    rfq, quotation, prepared, terms);
            return loadVisibleDetail(tenantId, existing.getId());
        }
        if (rfq.getLegalEntityCode() != null && !pilotLegalEntity.equals(rfq.getLegalEntityCode())) {
            throw new BusinessException(403, "询价来源法人与当前采购授权法人不一致");
        }

        ProcPurchaseOrder order = new ProcPurchaseOrder();
        order.setTenantId(tenantId);
        order.setPoNo("TMP-" + UUID.randomUUID());
        order.setSourceType("RFQ");
        order.setLegalEntityCode(pilotLegalEntity);
        order.setRfqId(rfq.getId());
        order.setSupplierId(quotation.getSupplierId());
        order.setSupplierNameSnapshot(requiredText(
                quotation.getSupplierNameSnapshot(), "供应商名称", 200));
        order.setQuotationId(quotation.getId());
        order.setQuotationVersion(quotation.getVersion());
        order.setTitle(requiredText(terms.getTitle(), "订单标题", 200));
        order.setTotalAmount(prepared.totalAmount());
        order.setCurrencyCode(rfq.getCurrencyCode());
        order.setStatus(PurchaseOrderStateMachine.DRAFT);
        order.setExpectedDeliveryDate(prepared.headerExpectedDeliveryDate());
        order.setDeliveryAddress(requiredText(terms.getDeliveryAddress(), "收货地址", 500));
        order.setContactName(requiredText(terms.getContactName(), "收货联系人", 100));
        order.setContactPhone(requiredText(terms.getContactPhone(), "收货联系电话", 50));
        order.setOwnerUserId(rfq.getOwnerUserId());
        order.setOwnerUnitId(rfq.getOwnerUnitId());
        order.setVersion(0);
        order.setDeleted(0);
        ProcAuditSupport.created(order);
        order.setCreateTime(awardTime);
        order.setUpdateTime(awardTime);
        orderMapper.insert(order);

        assignOrderNumber(order);
        List<ProcPurchaseOrderLine> lines = insertAwardLines(tenantId, order.getId(), prepared.lines());
        publishCreated(order, lines);
        return toDetail(order, lines, Map.of(), Map.of());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void createClosedOrderReplacement(ProcPurchaseOrder original, ProcPurchaseReturn returned) {
        Long tenantId = original.getTenantId();
        if (!PurchaseOrderStateMachine.CLOSED.equals(original.getStatus())
                || !"REPLACEMENT".equals(returned.getReturnType())
                || !"CONFIRMED".equals(returned.getStatus())
                || !tenantId.equals(returned.getTenantId()) || !original.getId().equals(returned.getPoId())) {
            throw new BusinessException(409, "补货单缺少原关单及已确认换货依据");
        }
        ProcPurchaseOrderLine originalLine = lineMapper.selectOne(new LambdaQueryWrapper<ProcPurchaseOrderLine>()
                .eq(ProcPurchaseOrderLine::getTenantId, tenantId)
                .eq(ProcPurchaseOrderLine::getPoId, original.getId())
                .eq(ProcPurchaseOrderLine::getId, returned.getPoLineId()));
        if (originalLine == null || !originalLine.getMaterialId().equals(returned.getMaterialId())) {
            throw new BusinessException(409, "补货来源与原采购行不一致");
        }
        BigDecimal total = originalLine.getUnitPrice().multiply(returned.getQuantity()).setScale(4, RoundingMode.HALF_UP);
        ProcPurchaseOrder order = new ProcPurchaseOrder();
        order.setTenantId(tenantId);
        order.setPoNo("TMP-" + UUID.randomUUID());
        order.setSourceType("REPLACEMENT");
        order.setReplacementReturnId(returned.getId());
        order.setLegalEntityCode(original.getLegalEntityCode());
        order.setSupplierId(original.getSupplierId());
        order.setSupplierNameSnapshot(original.getSupplierNameSnapshot());
        order.setTitle("换货补发 " + returned.getReturnNo());
        order.setTotalAmount(total);
        order.setCurrencyCode(original.getCurrencyCode());
        order.setStatus(PurchaseOrderStateMachine.DRAFT);
        order.setDeliveryAddress(original.getDeliveryAddress());
        order.setContactName(original.getContactName());
        order.setContactPhone(original.getContactPhone());
        order.setOwnerUserId(original.getOwnerUserId());
        order.setOwnerUnitId(original.getOwnerUnitId());
        order.setVersion(0);
        order.setDeleted(0);
        ProcAuditSupport.created(order);
        orderMapper.insert(order);
        assignOrderNumber(order);

        ProcPurchaseOrderLine line = new ProcPurchaseOrderLine();
        line.setTenantId(tenantId);
        line.setPoId(order.getId());
        line.setLineNo(1);
        line.setMaterialId(originalLine.getMaterialId());
        line.setProjectId(originalLine.getProjectId());
        line.setMaterialCode(originalLine.getMaterialCode());
        line.setMaterialName(originalLine.getMaterialName());
        line.setCategoryCode(originalLine.getCategoryCode());
        line.setUnit(originalLine.getUnit());
        line.setQuantity(returned.getQuantity());
        line.setUnitPrice(originalLine.getUnitPrice());
        line.setTotalPrice(total);
        line.setTaxSnapshotJson(taxes.inherit(originalLine.getTaxSnapshotJson(), total));
        line.setDeliveryDays(originalLine.getDeliveryDays());
        line.setVersion(0);
        line.setDeleted(0);
        ProcAuditSupport.created(line);
        lineMapper.insert(line);
        publishCreated(order, List.of(line));
    }

    private void assignOrderNumber(ProcPurchaseOrder order) {
        String poNo = "PO-" + order.getTenantId() + "-" + order.getId();
        int numbered = orderMapper.update(null, new LambdaUpdateWrapper<ProcPurchaseOrder>()
                .eq(ProcPurchaseOrder::getTenantId, order.getTenantId())
                .eq(ProcPurchaseOrder::getId, order.getId())
                .eq(ProcPurchaseOrder::getDeleted, 0)
                .set(ProcPurchaseOrder::getPoNo, poNo));
        accessGuard.requireAffected(numbered, "生成采购订单号失败");
        order.setPoNo(poNo);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PurchaseOrderViews.Detail createDirect(
            PurchaseOrderRequests.DirectCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String legalEntityCode = requiredText(request.getLegalEntityCode(), "法人编码", 64);
        if (!pilotLegalEntity.equals(legalEntityCode)) {
            throw new BusinessException(403, "法人不在当前试点授权范围");
        }
        String requestId = requiredText(request.getRequestId(), "请求 ID", 128);
        String fingerprint = directFingerprint(request);
        ProcPurchaseOrder existing = orderMapper.selectOne(
                new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .eq(ProcPurchaseOrder::getRequestId, requestId)
                        .last("LIMIT 1"));
        if (existing != null) {
            return replayDirect(tenantId, existing, fingerprint);
        }
        SrmSupplierContracts.Summary supplier =
                requireSupplier(tenantId, legalEntityCode, request.getSupplierId());
        List<PreparedDirectLine> prepared = prepareDirectLines(tenantId, request, legalEntityCode);
        BigDecimal totalAmount = prepared.stream()
                .map(PreparedDirectLine::totalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(4, RoundingMode.HALF_UP);
        ProcContract contract = requireContract(tenantId, request.getContractId(),
                request.getSupplierId(), legalEntityCode, request.getCurrencyCode(), totalAmount);
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long ownerUnitId = requireOwnerUnit(tenantId, identity.userId());

        ProcPurchaseOrder order = new ProcPurchaseOrder();
        order.setTenantId(tenantId);
        order.setPoNo("TMP-" + UUID.randomUUID());
        order.setSourceType("DIRECT");
        order.setLegalEntityCode(legalEntityCode);
        order.setRequestId(requestId);
        order.setRequestFingerprint(fingerprint);
        order.setSupplierId(supplier.getId());
        order.setSupplierNameSnapshot(requiredText(supplier.getName(), "供应商名称", 200));
        if (contract != null) {
            order.setContractId(contract.getId());
            order.setContractNoSnapshot(contract.getContractNo());
            order.setContractTermsSnapshot(contract.getTerms());
        }
        order.setTitle(requiredText(request.getTitle(), "订单标题", 200));
        order.setTotalAmount(totalAmount);
        order.setCurrencyCode(request.getCurrencyCode());
        order.setStatus(PurchaseOrderStateMachine.DRAFT);
        order.setExpectedDeliveryDate(request.getExpectedDeliveryDate());
        order.setDeliveryAddress(requiredText(request.getDeliveryAddress(), "收货地址", 500));
        order.setContactName(requiredText(request.getContactName(), "收货联系人", 100));
        order.setContactPhone(requiredText(request.getContactPhone(), "收货联系电话", 50));
        order.setOwnerUserId(identity.userId());
        order.setOwnerUnitId(ownerUnitId);
        order.setVersion(0);
        order.setDeleted(0);
        ProcAuditSupport.created(order);
        try {
            orderMapper.insert(order);
        } catch (DuplicateKeyException exception) {
            ProcPurchaseOrder concurrent = orderMapper.selectOne(
                    new LambdaQueryWrapper<ProcPurchaseOrder>()
                            .eq(ProcPurchaseOrder::getTenantId, tenantId)
                            .eq(ProcPurchaseOrder::getRequestId, requestId)
                            .last("LIMIT 1"));
            if (concurrent == null) {
                throw exception;
            }
            return replayDirect(tenantId, concurrent, fingerprint);
        }

        assignOrderNumber(order);
        List<ProcPurchaseOrderLine> lines = insertDirectLines(tenantId, order.getId(), prepared);
        publishCreated(order, lines);
        return toDetail(order, lines, Map.of(), Map.of());
    }

    private PurchaseOrderViews.Detail replayDirect(
            Long tenantId, ProcPurchaseOrder existing, String fingerprint) {
        if (!Objects.equals(existing.getRequestFingerprint(), fingerprint)) {
            throw new BusinessException(409, "相同请求 ID 提交了不同内容");
        }
        return loadVisibleDetail(tenantId, existing.getId());
    }

    private ProcContract requireContract(
            Long tenantId, Long contractId, Long supplierId, String legalEntityCode,
            String currencyCode, BigDecimal amount) {
        if (contractId == null) {
            return null;
        }
        ProcContract contract = contractMapper.selectOne(new LambdaQueryWrapper<ProcContract>()
                .eq(ProcContract::getTenantId, tenantId)
                .eq(ProcContract::getId, contractId)
                .eq(ProcContract::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        if (contract == null) {
            throw new BusinessException(409, "合同不存在或未生效");
        }
        LocalDate today = LocalDate.now();
        if (today.isBefore(contract.getValidFrom()) || today.isAfter(contract.getValidTo())) {
            throw new BusinessException(409, "合同不在有效期内");
        }
        if (!supplierId.equals(contract.getSupplierId())
                || !legalEntityCode.equals(contract.getLegalEntityCode())
                || !currencyCode.equals(contract.getCurrencyCode())) {
            throw new BusinessException(409, "合同与订单供应商、法人或币种不一致");
        }
        BigDecimal consumed = orderMapper.selectList(new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .eq(ProcPurchaseOrder::getContractId, contractId)
                        .in(ProcPurchaseOrder::getStatus,
                                List.of("CONFIRMED", "PARTIAL_RECEIVED", "RECEIVED", "CLOSED")))
                .stream().map(ProcPurchaseOrder::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (consumed.add(amount).compareTo(contract.getTotalLimit()) > 0) {
            throw new BusinessException(409, "订单金额超过合同剩余额度");
        }
        return contract;
    }

    private void commitBudget(Long tenantId, ProcPurchaseOrder order) {
        FinanceBudgetClient.CommitCommand command = new FinanceBudgetClient.CommitCommand();
        command.setLedgerCode(budgetLedger);
        command.setBudgetCode(budgetCode);
        command.setPeriodCode(YearMonth.now().toString());
        command.setSourceActionId("PO:" + order.getPoNo());
        command.setAmount(order.getTotalAmount().setScale(2, RoundingMode.HALF_UP));
        try {
            R<FinanceBudgetClient.Commitment> response =
                    financeBudgetClient.commit(tenantId, tenantId, command);
            if (response == null || response.getCode() != 200) {
                throw new BusinessException(409,
                        response == null || response.getMessage() == null
                                ? "预算承诺失败" : response.getMessage());
            }
        } catch (FeignException exception) {
            if (exception.status() == 409) {
                throw new BusinessException(409, "预算余额不足或承诺冲突");
            }
            throw new BusinessException(503, "预算服务暂时不可用");
        }
    }

    private void releaseBudget(Long tenantId, ProcPurchaseOrder order) {
        try {
            financeBudgetClient.release(tenantId, tenantId, "PO:" + order.getPoNo());
        } catch (FeignException exception) {
            throw new BusinessException(503, "预算释放失败，请重试取消");
        }
    }

    private SrmSupplierContracts.Summary requireSupplier(Long tenantId, String legalEntityCode, Long supplierId) {
        SrmSupplierContracts.BatchRequest batch = new SrmSupplierContracts.BatchRequest();
        batch.setTenantId(tenantId);
        batch.setSupplierIds(List.of(supplierId));
        R<List<SrmSupplierContracts.Summary>> response;
        try {
            response = srmInternalClient.batch(tenantId, batch);
        } catch (FeignException exception) {
            throw new BusinessException(503, "SRM 供应商校验服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "SRM 供应商校验服务暂时不可用");
        }
        SrmSupplierContracts.Summary supplier = response.getData().stream()
                .filter(item -> item != null && supplierId.equals(item.getId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(409, "供应商不存在或不在当前租户"));
        if (!"APPROVED".equals(supplier.getStatus())) {
            throw new BusinessException(409, "供应商未通过准入，不能直接下单");
        }
        requireBoundSupplierUsable(tenantId, legalEntityCode, supplierId);
        return supplier;
    }

    /** 若供应商存在主数据映射，则复核其目标法人绑定未停用且未拉黑（兼容无绑定/无主数据）。 */
    private void requireBoundSupplierUsable(Long tenantId, String legalEntityCode, Long supplierId) {
        if (masterInternalClient == null || legalEntityCode == null || legalEntityCode.isBlank()) {
            return;
        }
        Long partnerId = resolveSupplierPartner(tenantId, supplierId);
        if (partnerId == null) {
            return;
        }
        R<MasterInternalClient.PartnerLegalEntityBinding> response;
        try {
            response = masterInternalClient.partnerLegalEntityBinding(
                    tenantId, tenantId, partnerId, legalEntityCode, "SUPPLIER");
        } catch (FeignException exception) {
            log.warn("主数据法人绑定复核不可用，按独立预设语义失败关闭: supplierId={}, message={}",
                    supplierId, exception.getMessage());
            throw new BusinessException(503, "主数据法人绑定复核服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            return;
        }
        MasterInternalClient.PartnerLegalEntityBinding binding = response.getData();
        if (Integer.valueOf(1).equals(binding.getBlacklisted())) {
            throw new BusinessException(403, "供应商已被列入黑名单，不能直接下单");
        }
        if (!Integer.valueOf(1).equals(binding.getPartnerStatus())) {
            throw new BusinessException(403, "供应商主数据已停用，不能直接下单");
        }
        if (binding.getBusinessStatus() != null && !binding.getBusinessStatus().isBlank() && !"ACTIVE".equals(binding.getBusinessStatus())) {
            throw new BusinessException(409, "供应商业务状态不是活跃，不能直接下单");
        }
        if (binding.getApprovalStatus() != null && !binding.getApprovalStatus().isBlank() && !"APPROVED".equals(binding.getApprovalStatus())) {
            throw new BusinessException(409, "供应商未通过审批，不能直接下单");
        }
        if (binding.isBound()) {
            if (binding.getCooperationStatus() != null && !binding.getCooperationStatus().isBlank() && !"ACTIVE".equals(binding.getCooperationStatus())) {
                throw new BusinessException(409, "供应商在该法人下已停用，不能直接下单");
            }
        }
    }

    private Long resolveSupplierPartner(Long tenantId, Long supplierId) {
        R<MasterInternalClient.SourceMapping> response;
        try {
            response = masterInternalClient.resolve(
                    tenantId, tenantId, "SRM", "SUPPLIER", String.valueOf(supplierId));
        } catch (FeignException exception) {
            log.warn("主数据供应商映射解析不可用，跳过法人绑定复核: supplierId={}, message={}",
                    supplierId, exception.getMessage());
            return null;
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            return null;
        }
        return response.getData().getTargetId();
    }

    private Long requireOwnerUnit(Long tenantId, Long userId) {
        R<InternalUserDTO> response;
        try {
            response = authInternalClient.getUser(userId, tenantId);
        } catch (FeignException exception) {
            throw new BusinessException(503, "Auth 用户组织服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "Auth 用户组织服务暂时不可用");
        }
        Long unitId = response.getData().getPrimaryUnitId();
        if (unitId == null) {
            throw new BusinessException(409, "当前用户缺少主组织，无法直接下单");
        }
        return unitId;
    }

    private List<PreparedDirectLine> prepareDirectLines(
            Long tenantId, PurchaseOrderRequests.DirectCreateRequest request, String legalEntityCode) {
        List<PreparedDirectLine> result = new ArrayList<>();
        Set<MaterialProject> lineKeys = new LinkedHashSet<>();
        Set<Long> verifiedProjects = new LinkedHashSet<>();
        LocalDate orderDate = LocalDate.now();
        for (PurchaseOrderRequests.DirectLine line : request.getLines()) {
            Long projectId = line.getProjectId();
            if (!lineKeys.add(new MaterialProject(line.getMaterialId(), projectId))) {
                throw new BusinessException(400, "同一物料不能重复出现在直接采购行中");
            }
            if (projectId != null && verifiedProjects.add(projectId)) {
                projectAccess.require(ServiceIdentityContext.require(), legalEntityCode, projectId);
            }
            ProcMaterial material = requireDirectMaterial(line.getMaterialId(), trimToNull(line.getUnit()));
            ProcMaterialCategory category = requireDirectCategory(material);
            BigDecimal quantity = line.getQuantity().setScale(6, RoundingMode.HALF_UP);
            BigDecimal unitPrice = line.getUnitPrice().setScale(6, RoundingMode.HALF_UP);
            BigDecimal totalPrice = quantity.multiply(unitPrice).setScale(4, RoundingMode.HALF_UP);
            if (totalPrice.signum() <= 0) {
                throw new BusinessException(400, "采购行金额必须大于零");
            }
            LocalDate expectedDate = line.getExpectedDeliveryDate() != null
                    ? line.getExpectedDeliveryDate() : request.getExpectedDeliveryDate();
            String tax = taxes.freeze(tenantId, line.getTaxConfigurationId(), legalEntityCode,
                    request.getCurrencyCode(), orderDate, totalPrice);
            result.add(new PreparedDirectLine(material, category, projectId, quantity, unitPrice,
                    totalPrice, line.getDeliveryDays() == null ? 0 : line.getDeliveryDays(),
                    expectedDate, trimToNull(line.getRemark()), tax));
        }
        return result;
    }

    private ProcMaterial requireDirectMaterial(Long materialId, String unit) {
        ProcMaterial material = materialMapper.selectById(materialId);
        if (material == null) {
            throw new BusinessException(409, "采购物料不存在");
        }
        if (!"ACTIVE".equals(material.getStatus())) {
            throw new BusinessException(409, "采购物料已停用，不能直接下单");
        }
        if (unit != null && !unit.equals(material.getUnit())) {
            throw new BusinessException(400, "采购单位与物料基本单位不一致");
        }
        return material;
    }

    private ProcMaterialCategory requireDirectCategory(ProcMaterial material) {
        ProcMaterialCategory category = categoryMapper.selectById(material.getCategoryId());
        if (category == null || !Integer.valueOf(1).equals(category.getStatus())) {
            throw new BusinessException(409, "采购物料品类不存在或已停用");
        }
        return category;
    }

    private List<ProcPurchaseOrderLine> insertDirectLines(
            Long tenantId, Long poId, List<PreparedDirectLine> prepared) {
        List<ProcPurchaseOrderLine> result = new ArrayList<>();
        int lineNo = 1;
        for (PreparedDirectLine source : prepared) {
            result.add(insertDirectLine(tenantId, poId, lineNo++, source));
        }
        return List.copyOf(result);
    }

    private ProcPurchaseOrderLine insertDirectLine(Long tenantId, Long poId, int lineNo, PreparedDirectLine source) {
        ProcPurchaseOrderLine line = new ProcPurchaseOrderLine();
        line.setTenantId(tenantId);
        line.setPoId(poId);
        line.setLineNo(lineNo);
        line.setMaterialId(source.material().getId());
        line.setProjectId(source.projectId());
        line.setMaterialCode(source.material().getMaterialCode());
        line.setMaterialName(source.material().getMaterialName());
        line.setCategoryCode(source.category().getCategoryCode());
        line.setUnit(source.material().getUnit());
        line.setQuantity(source.quantity());
        line.setUnitPrice(source.unitPrice());
        line.setTotalPrice(source.totalPrice());
        line.setTaxSnapshotJson(source.taxSnapshot());
        line.setDeliveryDays(source.deliveryDays());
        line.setExpectedDeliveryDate(source.expectedDeliveryDate());
        line.setRemark(source.remark());
        line.setVersion(0);
        line.setDeleted(0);
        ProcAuditSupport.created(line);
        lineMapper.insert(line);
        return line;
    }

    private String directFingerprint(PurchaseOrderRequests.DirectCreateRequest request) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(request.getRequestId()).append('|')
                .append(request.getLegalEntityCode()).append('|')
                .append(request.getSupplierId()).append('|')
                .append(request.getContractId()).append('|')
                .append(request.getTitle()).append('|')
                .append(request.getCurrencyCode()).append('|')
                .append(request.getExpectedDeliveryDate()).append('|')
                .append(request.getDeliveryAddress()).append('|')
                .append(request.getContactName()).append('|')
                .append(request.getContactPhone());
        for (PurchaseOrderRequests.DirectLine line : request.getLines()) {
            canonical.append("||")
                    .append(line.getMaterialId()).append('|')
                    .append(line.getQuantity().stripTrailingZeros().toPlainString()).append('|')
                    .append(line.getUnitPrice().stripTrailingZeros().toPlainString()).append('|')
                    .append(line.getUnit()).append('|')
                    .append(line.getDeliveryDays()).append('|')
                    .append(line.getExpectedDeliveryDate()).append('|')
                    .append(line.getRemark());
            if (line.getProjectId() != null) {
                canonical.append("|project:").append(line.getProjectId());
            }
            if (line.getTaxConfigurationId() != null) {
                canonical.append("|tax:").append(line.getTaxConfigurationId());
            }
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private record MaterialProject(Long materialId, Long projectId) {
    }

    private record PreparedDirectLine(ProcMaterial material, ProcMaterialCategory category, Long projectId,
                                      BigDecimal quantity, BigDecimal unitPrice,
                                      BigDecimal totalPrice, Integer deliveryDays,
                                      LocalDate expectedDeliveryDate, String remark, String taxSnapshot) {
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PurchaseOrderViews.Detail close(
            Long id, PurchaseOrderRequests.CloseRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseOrder current = requireLocked(tenantId, id);
        if (!Set.of(PurchaseOrderStateMachine.CONFIRMED,
                PurchaseOrderStateMachine.PARTIAL_RECEIVED,
                PurchaseOrderStateMachine.RECEIVED).contains(current.getStatus())) {
            throw new BusinessException(409, "当前订单状态不允许关单");
        }
        requireVersion(current, request.getVersion());
        if (receiptMapper.countUnfinishedForOrder(tenantId, id) > 0) {
            throw new BusinessException(409, "存在草稿收货或待质检收货，不能关单");
        }
        if (purchaseReturnMapper.countRequestedForOrder(tenantId, id) > 0) {
            throw new BusinessException(409, "存在待确认退货，不能关单");
        }
        PurchaseReturnViews.MatchContextVO context = buildMatchContext(tenantId, current);
        boolean hasRemaining = context.getLines().stream()
                .anyMatch(line -> new BigDecimal(line.getRemainingQty()).signum() > 0);
        if (hasRemaining && !Boolean.TRUE.equals(request.getWaiveRemaining())) {
            throw new BusinessException(409, "仍有待交数量，请确认核销后关单");
        }
        LocalDateTime now = LocalDateTime.now();
        ProcPurchaseOrderClose close = new ProcPurchaseOrderClose();
        close.setTenantId(tenantId);
        close.setPoId(id);
        close.setCloseNo("TMP-" + UUID.randomUUID());
        close.setReason(requiredText(request.getReason(), "关单原因", 500));
        close.setWaivedRemaining(Boolean.TRUE.equals(request.getWaiveRemaining()));
        close.setClosedTime(now);
        close.setClosedByUserId(ServiceIdentityContext.require().userId());
        close.setOwnerUserId(current.getOwnerUserId());
        close.setOwnerUnitId(current.getOwnerUnitId());
        close.setVersion(0);
        close.setDeleted(0);
        ProcAuditSupport.created(close);
        closeMapper.insert(close);
        String closeNo = "PC-" + tenantId + "-" + close.getId();
        closeMapper.update(null, new LambdaUpdateWrapper<ProcPurchaseOrderClose>()
                .eq(ProcPurchaseOrderClose::getTenantId, tenantId)
                .eq(ProcPurchaseOrderClose::getId, close.getId())
                .set(ProcPurchaseOrderClose::getCloseNo, closeNo));
        for (PurchaseReturnViews.MatchLineVO line : context.getLines()) {
            ProcPurchaseOrderCloseLine snapshot = new ProcPurchaseOrderCloseLine();
            snapshot.setTenantId(tenantId);
            snapshot.setCloseId(close.getId());
            snapshot.setPoLineId(line.getPoLineId());
            snapshot.setOrderedQty(new BigDecimal(line.getOrderedQty()));
            snapshot.setReceivedQty(new BigDecimal(line.getReceivedQty()));
            snapshot.setReturnedQty(new BigDecimal(line.getReturnedQty()));
            snapshot.setRemainingQty(new BigDecimal(line.getRemainingQty()));
            snapshot.setInvoiceEligibleQty(new BigDecimal(line.getInvoiceEligibleQty()));
            snapshot.setVersion(0);
            snapshot.setDeleted(0);
            ProcAuditSupport.created(snapshot);
            closeLineMapper.insert(snapshot);
        }
        LambdaUpdateWrapper<ProcPurchaseOrder> update = versioned(current, request.getVersion())
                .set(ProcPurchaseOrder::getStatus, PurchaseOrderStateMachine.CLOSED)
                .set(ProcPurchaseOrder::getCloseId, close.getId())
                .set(ProcPurchaseOrder::getClosedTime, now);
        audit(update);
        accessGuard.requireAffected(orderMapper.update(null, update), "采购订单已被其他请求修改");
        return loadVisibleDetail(tenantId, id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PurchaseReturnViews.MatchContextVO matchContext(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseOrder order = accessGuard.requireVisible(orderMapper.selectOne(
                new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .eq(ProcPurchaseOrder::getId, id)
                        .eq(ProcPurchaseOrder::getDeleted, 0)), "采购订单不存在");
        return buildMatchContext(tenantId, order);
    }

    private PurchaseReturnViews.MatchContextVO buildMatchContext(
            Long tenantId, ProcPurchaseOrder order) {
        Map<Long, BigDecimal> received = passReceivedTotals(tenantId, order.getId());
        Map<Long, BigDecimal> returned = returnedTotals(tenantId, order.getId());
        Map<Long, BigDecimal> requested = new LinkedHashMap<>();
        for (ReceivedTotal total : purchaseReturnMapper.selectRequestedTotals(tenantId, order.getId())) {
            requested.put(total.getPoLineId(), total.getTotalQuantity());
        }
        Map<Long, BigDecimal> replacement = replacementReturnedTotals(tenantId, order.getId());
        PurchaseReturnViews.MatchContextVO context = new PurchaseReturnViews.MatchContextVO();
        context.setPoId(order.getId());
        context.setPoNo(order.getPoNo());
        context.setSupplierId(order.getSupplierId());
        context.setCurrencyCode(order.getCurrencyCode());
        context.setLegalEntityCode(order.getLegalEntityCode());
        context.setOpeningDate(order.getOpeningDate());
        context.setStatus(order.getStatus());
        context.setLines(loadLines(tenantId, order.getId()).stream().map(line -> {
            BigDecimal receivedQty = received.getOrDefault(line.getId(), ZERO_QUANTITY);
            BigDecimal returnedQty = returned.getOrDefault(line.getId(), ZERO_QUANTITY);
            BigDecimal replacementQty = replacement.getOrDefault(line.getId(), ZERO_QUANTITY);
            BigDecimal remaining = PurchaseOrderStateMachine.CLOSED.equals(order.getStatus())
                    ? BigDecimal.ZERO : line.getQuantity().subtract(receivedQty).add(replacementQty).max(BigDecimal.ZERO);
            BigDecimal invoiceEligible = receivedQty.subtract(returnedQty);
            if (invoiceEligible.signum() < 0) {
                invoiceEligible = BigDecimal.ZERO;
            }
            PurchaseReturnViews.MatchLineVO view = new PurchaseReturnViews.MatchLineVO();
            view.setPoLineId(line.getId());
            view.setProjectId(line.getProjectId());
            view.setTaxSnapshot(taxes.snapshot(line.getTaxSnapshotJson()));
            view.setLineNo(line.getLineNo());
            view.setMaterialCode(line.getMaterialCode());
            view.setUnit(line.getUnit());
            view.setUnitPrice(line.getUnitPrice().setScale(6, RoundingMode.UNNECESSARY)
                    .toPlainString());
            view.setOrderedQty(line.getQuantity().setScale(6, RoundingMode.UNNECESSARY).toPlainString());
            view.setReceivedQty(receivedQty.setScale(6, RoundingMode.UNNECESSARY).toPlainString());
            view.setReturnedQty(returnedQty.setScale(6, RoundingMode.UNNECESSARY).toPlainString());
            view.setRequestedReturnQty(requested.getOrDefault(line.getId(), ZERO_QUANTITY)
                    .setScale(6, RoundingMode.UNNECESSARY).toPlainString());
            view.setReplacementReturnedQty(
                    replacementQty.setScale(6, RoundingMode.UNNECESSARY).toPlainString());
            view.setRemainingQty(remaining.setScale(6, RoundingMode.UNNECESSARY).toPlainString());
            view.setInvoiceEligibleQty(
                    invoiceEligible.setScale(6, RoundingMode.UNNECESSARY).toPlainString());
            return view;
        }).toList());
        return context;
    }

    private Map<Long, BigDecimal> passReceivedTotals(Long tenantId, Long poId) {
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        for (ReceivedTotal total : receiptLineMapper.selectConfirmedPassTotals(tenantId, poId)) {
            if (total != null && total.getPoLineId() != null && total.getTotalQuantity() != null) {
                result.put(total.getPoLineId(), total.getTotalQuantity());
            }
        }
        return result;
    }

    private Map<Long, BigDecimal> returnedTotals(Long tenantId, Long poId) {
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        for (ReceivedTotal total : purchaseReturnMapper.selectConfirmedTotals(tenantId, poId)) {
            if (total != null && total.getPoLineId() != null && total.getTotalQuantity() != null) {
                result.put(total.getPoLineId(), total.getTotalQuantity());
            }
        }
        return result;
    }

    private Map<Long, BigDecimal> replacementReturnedTotals(Long tenantId, Long poId) {
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        for (ReceivedTotal total :
                purchaseReturnMapper.selectConfirmedReplacementTotals(tenantId, poId)) {
            if (total != null && total.getPoLineId() != null && total.getTotalQuantity() != null) {
                result.put(total.getPoLineId(), total.getTotalQuantity());
            }
        }
        return result;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PurchaseOrderViews.Detail update(Long id, PurchaseOrderRequests.UpdateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseOrder current = requireLocked(tenantId, id);
        PurchaseOrderStateMachine.requireEditable(current.getStatus());
        requireVersion(current, request.getVersion());
        if (request.getTaxSelections() != null && !request.getTaxSelections().isEmpty()) {
            updateDraftTaxes(current, request.getTaxSelections());
        }
        LambdaUpdateWrapper<ProcPurchaseOrder> update = versioned(current, request.getVersion())
                .set(ProcPurchaseOrder::getTitle,
                        requiredText(request.getTitle(), "订单标题", 200))
                .set(ProcPurchaseOrder::getExpectedDeliveryDate,
                        request.getExpectedDeliveryDate())
                .set(ProcPurchaseOrder::getDeliveryAddress,
                        requiredText(request.getDeliveryAddress(), "收货地址", 500))
                .set(ProcPurchaseOrder::getContactName,
                        requiredText(request.getContactName(), "收货联系人", 100))
                .set(ProcPurchaseOrder::getContactPhone,
                        requiredText(request.getContactPhone(), "收货联系电话", 50));
        audit(update);
        accessGuard.requireAffected(orderMapper.update(null, update), "采购订单已被其他请求修改");
        return loadVisibleDetail(tenantId, id);
    }

    /** {@inheritDoc} */
    @Override
    public List<TaxConfigurationContracts.Version> availableTaxConfigurations(String currency) {
        return taxes.active(ServiceIdentityContext.requireTenantId(), pilotLegalEntity, currency, LocalDate.now());
    }

    private void updateDraftTaxes(ProcPurchaseOrder order, List<PurchaseOrderRequests.TaxSelection> selections) {
        if (!PurchaseOrderStateMachine.DRAFT.equals(order.getStatus())) {
            throw new BusinessException(409, "仅允许在采购草稿中变更税务配置");
        }
        Map<Long, ProcPurchaseOrderLine> lines = new LinkedHashMap<>();
        for (ProcPurchaseOrderLine line : loadLines(order.getTenantId(), order.getId())) {
            lines.put(line.getId(), line);
        }
        LocalDate today = LocalDate.now();
        for (PurchaseOrderRequests.TaxSelection selection : selections) {
            ProcPurchaseOrderLine line = lines.remove(selection.poLineId());
            if (line == null) {
                throw new BusinessException(400, "订单行不存在于本单或重复选择税务配置");
            }
            String snapshot = taxes.freeze(order.getTenantId(), selection.taxConfigurationId(),
                    order.getLegalEntityCode(), order.getCurrencyCode(), today, line.getTotalPrice());
            accessGuard.requireAffected(lineMapper.update(null, new LambdaUpdateWrapper<ProcPurchaseOrderLine>()
                    .eq(ProcPurchaseOrderLine::getTenantId, order.getTenantId())
                    .eq(ProcPurchaseOrderLine::getPoId, order.getId())
                    .eq(ProcPurchaseOrderLine::getId, line.getId())
                    .set(ProcPurchaseOrderLine::getTaxSnapshotJson, snapshot)
                    .set(ProcPurchaseOrderLine::getUpdateTime, LocalDateTime.now())
                    .set(ProcPurchaseOrderLine::getUpdateBy, operator())
                    .setSql("version = version + 1")), "采购行已被其他请求修改");
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public void delete(Long id, Integer version) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseOrder current = requireLocked(tenantId, id);
        PurchaseOrderStateMachine.requireDeletable(current.getStatus());
        if (current.getReplacementReturnId() != null) {
            throw new BusinessException(409, "退货补货草稿应通过取消保留来源记录");
        }
        requireVersion(current, version);
        lineMapper.update(null, new LambdaUpdateWrapper<ProcPurchaseOrderLine>()
                .eq(ProcPurchaseOrderLine::getTenantId, tenantId)
                .eq(ProcPurchaseOrderLine::getPoId, id)
                .eq(ProcPurchaseOrderLine::getDeleted, 0)
                .set(ProcPurchaseOrderLine::getDeleted, 1)
                .set(ProcPurchaseOrderLine::getUpdateTime, LocalDateTime.now())
                .set(ProcPurchaseOrderLine::getUpdateBy, operator())
                .setSql("version = version + 1"));
        LambdaUpdateWrapper<ProcPurchaseOrder> update = versioned(current, version)
                .set(ProcPurchaseOrder::getDeleted, 1);
        audit(update);
        accessGuard.requireAffected(orderMapper.update(null, update), "采购订单已被其他请求修改");
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PurchaseOrderViews.Detail send(Long id, Integer version) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseOrder current = requireLocked(tenantId, id);
        PurchaseOrderStateMachine.requireSendable(current.getStatus());
        requireVersion(current, version);
        LocalDateTime now = LocalDateTime.now();
        requireEffectiveTaxes(current, now.toLocalDate());
        LambdaUpdateWrapper<ProcPurchaseOrder> update = versioned(current, version)
                .set(ProcPurchaseOrder::getStatus, PurchaseOrderStateMachine.SENT)
                .set(ProcPurchaseOrder::getOrderTime, now);
        audit(update);
        accessGuard.requireAffected(orderMapper.update(null, update), "采购订单已被其他请求修改");
        return loadVisibleDetail(tenantId, id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PurchaseOrderViews.Detail confirm(Long id, Integer version) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseOrder current = requireLocked(tenantId, id);
        PurchaseOrderStateMachine.requireConfirmable(current.getStatus());
        requireVersion(current, version);
        requireBoundSupplierUsable(tenantId, current.getLegalEntityCode(), current.getSupplierId());
        LocalDateTime now = LocalDateTime.now();
        requireEffectiveTaxes(current, current.getOrderTime() == null
                ? now.toLocalDate() : current.getOrderTime().toLocalDate());
        if (current.getContractId() != null) {
            requireContract(tenantId, current.getContractId(), current.getSupplierId(),
                    current.getLegalEntityCode(), current.getCurrencyCode(), current.getTotalAmount());
        }
        if (current.getReplacementReturnId() == null) {
            commitBudget(tenantId, current);
        }
        LambdaUpdateWrapper<ProcPurchaseOrder> update = versioned(current, version)
                .set(ProcPurchaseOrder::getStatus, PurchaseOrderStateMachine.CONFIRMED);
        audit(update);
        accessGuard.requireAffected(orderMapper.update(null, update), "采购订单已被其他请求修改");
        publishConfirmed(current, now);
        return loadVisibleDetail(tenantId, id);
    }

    private void requireEffectiveTaxes(ProcPurchaseOrder order, LocalDate date) {
        for (ProcPurchaseOrderLine line : loadLines(order.getTenantId(), order.getId())) {
            taxes.requireEffective(line.getTaxSnapshotJson(), date);
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PurchaseOrderViews.Detail cancel(Long id, Integer version) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseOrder current = requireLocked(tenantId, id);
        PurchaseOrderStateMachine.requireCancellable(current.getStatus());
        requireVersion(current, version);
        boolean confirmed = "CONFIRMED".equals(current.getStatus());
        LambdaUpdateWrapper<ProcPurchaseOrder> update = versioned(current, version)
                .set(ProcPurchaseOrder::getStatus, PurchaseOrderStateMachine.CANCELLED);
        audit(update);
        accessGuard.requireAffected(orderMapper.update(null, update), "采购订单已被其他请求修改");
        if (confirmed && current.getReplacementReturnId() == null) {
            releaseBudget(tenantId, current);
        }
        return loadVisibleDetail(tenantId, id);
    }

    private PreparedAward prepareAward(
            List<ProcRfqLine> rfqLines,
            PurchaseOrderContracts.QuotationSnapshot quotation,
            PurchaseOrderRequests.AwardTerms terms,
            LocalDate awardDate) {
        Map<Long, PurchaseOrderContracts.QuotationLineSnapshot> quotedByRfqLine =
                new LinkedHashMap<>();
        if (quotation.getLines() == null) {
            throw new BusinessException(409, "中标报价缺少有效行快照");
        }
        for (PurchaseOrderContracts.QuotationLineSnapshot line : quotation.getLines()) {
            if (line == null || line.getRfqLineId() == null
                    || quotedByRfqLine.putIfAbsent(line.getRfqLineId(), line) != null) {
                throw new BusinessException(409, "中标报价行快照无效或重复");
            }
        }
        if (quotedByRfqLine.size() != rfqLines.size()) {
            throw new BusinessException(409, "中标报价行与 RFQ 行集合不一致");
        }

        BigDecimal total = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        List<PreparedLine> preparedLines = new ArrayList<>(rfqLines.size());
        LocalDate maxExpectedDate = awardDate;
        List<ProcRfqLine> orderedRfqLines = rfqLines.stream()
                .sorted(Comparator.comparing(ProcRfqLine::getLineNo))
                .toList();
        for (ProcRfqLine rfqLine : orderedRfqLines) {
            PurchaseOrderContracts.QuotationLineSnapshot quoted = quotedByRfqLine.get(rfqLine.getId());
            if (quoted == null) {
                throw new BusinessException(409, "中标报价缺少 RFQ 行 " + rfqLine.getId());
            }
            requireSameSnapshot(rfqLine, quoted);
            BigDecimal unitPrice = requirePositiveDecimal(quoted.getUnitPrice(), "中标单价");
            BigDecimal lineTotal = unitPrice.multiply(rfqLine.getQuantity())
                    .setScale(4, RoundingMode.HALF_UP);
            requireAmountFits(lineTotal, "中标报价行金额");
            if (quoted.getLineAmount() == null
                    || lineTotal.compareTo(quoted.getLineAmount()) != 0) {
                throw new BusinessException(409, "中标报价行金额校验失败");
            }
            int deliveryDays = quoted.getDeliveryDays() == null ? -1 : quoted.getDeliveryDays();
            if (deliveryDays < 0 || deliveryDays > 3650) {
                throw new BusinessException(409, "中标报价交付天数无效");
            }
            LocalDate expectedDate = awardDate.plusDays(deliveryDays);
            if (expectedDate.isAfter(maxExpectedDate)) {
                maxExpectedDate = expectedDate;
            }
            preparedLines.add(new PreparedLine(rfqLine, unitPrice, lineTotal,
                    deliveryDays, expectedDate, normalizeRemark(quoted.getRemark())));
            total = total.add(lineTotal);
        }
        total = total.setScale(4, RoundingMode.HALF_UP);
        requireAmountFits(total, "中标报价总金额");
        if (quotation.getTotalAmount() == null || total.compareTo(quotation.getTotalAmount()) != 0) {
            throw new BusinessException(409, "中标报价总金额校验失败");
        }
        LocalDate headerExpected = terms.getExpectedDeliveryDate() == null
                ? maxExpectedDate : terms.getExpectedDeliveryDate();
        if (headerExpected.isBefore(maxExpectedDate)) {
            throw new BusinessException(409, "订单预计交付日期不得早于报价最长交付日期");
        }
        return new PreparedAward(List.copyOf(preparedLines), total, headerExpected);
    }

    private LocalDateTime resolveAwardTime(ProcPurchaseOrder existing) {
        if (existing == null) {
            return LocalDateTime.now();
        }
        if (existing.getCreateTime() == null) {
            throw new BusinessException(409, "既有采购订单缺少创建时间快照");
        }
        return existing.getCreateTime();
    }

    private void requireAwardInput(
            Long tenantId,
            ProcRfq rfq,
            List<ProcRfqLine> rfqLines,
            PurchaseOrderContracts.QuotationSnapshot quotation,
            PurchaseOrderRequests.AwardTerms terms) {
        if (rfq == null || !tenantId.equals(rfq.getTenantId()) || rfq.getId() == null) {
            throw new BusinessException(403, "RFQ 不属于当前租户");
        }
        if (rfq.getOwnerUserId() == null || rfq.getOwnerUserId() <= 0
                || rfq.getOwnerUnitId() == null || rfq.getOwnerUnitId() <= 0) {
            throw new BusinessException(409, "RFQ 缺少有效负责人快照");
        }
        if (!RfqStateMachine.SENT.equals(rfq.getStatus())) {
            throw new BusinessException(409, "仅已发送 RFQ 可以定点生成采购订单");
        }
        if (rfqLines == null || rfqLines.isEmpty()
                || rfqLines.stream().anyMatch(line -> line == null
                || line.getId() == null || line.getId() <= 0
                || !tenantId.equals(line.getTenantId())
                || !rfq.getId().equals(line.getRfqId()))) {
            throw new BusinessException(409, "RFQ 行快照无效");
        }
        if (new LinkedHashSet<>(rfqLines.stream().map(ProcRfqLine::getId).toList()).size()
                != rfqLines.size()) {
            throw new BusinessException(409, "RFQ 行快照重复");
        }
        if (rfqLines.stream().anyMatch(line -> line.getLineNo() == null
                || line.getLineNo() <= 0)
                || new LinkedHashSet<>(rfqLines.stream()
                .map(ProcRfqLine::getLineNo).toList()).size() != rfqLines.size()) {
            throw new BusinessException(409, "RFQ 行号快照无效或重复");
        }
        if (quotation == null || quotation.getId() == null || quotation.getId() <= 0
                || quotation.getVersion() == null || quotation.getVersion() <= 0
                || quotation.getSupplierId() == null || quotation.getSupplierId() <= 0
                || !rfq.getId().equals(quotation.getRfqId())
                || !Objects.equals(rfq.getRfqNo(), quotation.getRfqNo())
                || !Objects.equals(rfq.getCurrencyCode(), quotation.getCurrencyCode())
                || !"SUBMITTED".equals(quotation.getStatus())) {
            throw new BusinessException(409, "中标报价与 RFQ 不匹配");
        }
        if (quotation.getValidUntil() == null
                || !quotation.getValidUntil().isAfter(LocalDateTime.now())) {
            throw new BusinessException(409, "中标报价已失效");
        }
        if (terms == null) {
            throw new BusinessException(400, "订单交付条款不能为空");
        }
        requiredText(terms.getTitle(), "订单标题", 200);
        requiredText(terms.getDeliveryAddress(), "收货地址", 500);
        requiredText(terms.getContactName(), "收货联系人", 100);
        requiredText(terms.getContactPhone(), "收货联系电话", 50);
    }

    private void requireSameSnapshot(
            ProcRfqLine rfqLine,
            PurchaseOrderContracts.QuotationLineSnapshot quoted) {
        if (!Objects.equals(rfqLine.getMaterialCode(), quoted.getMaterialCode())
                || !Objects.equals(rfqLine.getMaterialName(), quoted.getMaterialName())
                || !Objects.equals(rfqLine.getUnit(), quoted.getUnit())
                || quoted.getQuantity() == null
                || rfqLine.getQuantity() == null
                || rfqLine.getQuantity().compareTo(quoted.getQuantity()) != 0) {
            throw new BusinessException(409, "中标报价行快照与 RFQ 不一致");
        }
    }

    private void requireSameAward(
            ExistingAward existingAward,
            ProcRfq rfq,
            PurchaseOrderContracts.QuotationSnapshot quotation,
            PreparedAward prepared,
            PurchaseOrderRequests.AwardTerms terms) {
        ProcPurchaseOrder existing = existingAward.order();
        if (!Objects.equals(existing.getQuotationId(), quotation.getId())
                || !Objects.equals(existing.getQuotationVersion(), quotation.getVersion())
                || !Objects.equals(existing.getSupplierId(), quotation.getSupplierId())
                || !Objects.equals(existing.getSupplierNameSnapshot(),
                trimToNull(quotation.getSupplierNameSnapshot()))
                || !Objects.equals(existing.getCurrencyCode(), rfq.getCurrencyCode())
                || existing.getTotalAmount().compareTo(prepared.totalAmount()) != 0
                || !Objects.equals(existing.getExpectedDeliveryDate(),
                prepared.headerExpectedDeliveryDate())
                || !Objects.equals(existing.getTitle(), trimToNull(terms.getTitle()))
                || !Objects.equals(existing.getDeliveryAddress(),
                trimToNull(terms.getDeliveryAddress()))
                || !Objects.equals(existing.getContactName(), trimToNull(terms.getContactName()))
                || !Objects.equals(existing.getContactPhone(), trimToNull(terms.getContactPhone()))) {
            throw new BusinessException(409, "该 RFQ 已绑定不同的采购订单快照");
        }
        Map<Long, ProcPurchaseOrderLine> existingByRfqLine = new LinkedHashMap<>();
        for (ProcPurchaseOrderLine line : existingAward.lines()) {
            if (line == null || line.getRfqLineId() == null
                    || existingByRfqLine.putIfAbsent(line.getRfqLineId(), line) != null) {
                throw new BusinessException(409, "既有采购订单行快照无效或重复");
            }
        }
        if (existingByRfqLine.size() != prepared.lines().size()) {
            throw new BusinessException(409, "既有采购订单与中标报价行集合不一致");
        }
        for (PreparedLine expected : prepared.lines()) {
            ProcRfqLine source = expected.rfqLine();
            ProcPurchaseOrderLine actual = existingByRfqLine.get(source.getId());
            if (actual == null
                    || !Objects.equals(actual.getLineNo(), source.getLineNo())
                    || !Objects.equals(actual.getMaterialId(), source.getMaterialId())
                    || !Objects.equals(actual.getProjectId(), source.getProjectId())
                    || !Objects.equals(actual.getMaterialCode(), source.getMaterialCode())
                    || !Objects.equals(actual.getMaterialName(), source.getMaterialName())
                    || !Objects.equals(actual.getCategoryCode(), source.getCategoryCode())
                    || !Objects.equals(actual.getUnit(), source.getUnit())
                    || !sameDecimal(actual.getQuantity(), source.getQuantity())
                    || !sameDecimal(actual.getUnitPrice(), expected.unitPrice())
                    || !sameDecimal(actual.getTotalPrice(), expected.totalPrice())
                    || !Objects.equals(actual.getDeliveryDays(), expected.deliveryDays())
                    || !Objects.equals(actual.getExpectedDeliveryDate(),
                    expected.expectedDeliveryDate())
                    || !Objects.equals(actual.getRemark(), expected.remark())) {
                throw new BusinessException(409, "既有采购订单与中标报价行快照不一致");
            }
        }
    }

    private List<ProcPurchaseOrderLine> insertAwardLines(
            Long tenantId, Long poId, List<PreparedLine> preparedLines) {
        List<ProcPurchaseOrderLine> result = new ArrayList<>(preparedLines.size());
        for (PreparedLine prepared : preparedLines) {
            ProcRfqLine source = prepared.rfqLine();
            ProcPurchaseOrderLine line = new ProcPurchaseOrderLine();
            line.setTenantId(tenantId);
            line.setPoId(poId);
            line.setLineNo(source.getLineNo());
            line.setRfqLineId(source.getId());
            line.setProjectId(source.getProjectId());
            line.setMaterialId(source.getMaterialId());
            line.setMaterialCode(source.getMaterialCode());
            line.setMaterialName(source.getMaterialName());
            line.setCategoryCode(source.getCategoryCode());
            line.setUnit(source.getUnit());
            line.setQuantity(source.getQuantity());
            line.setUnitPrice(prepared.unitPrice());
            line.setTotalPrice(prepared.totalPrice());
            line.setDeliveryDays(prepared.deliveryDays());
            line.setExpectedDeliveryDate(prepared.expectedDeliveryDate());
            line.setRemark(prepared.remark());
            line.setVersion(0);
            line.setDeleted(0);
            ProcAuditSupport.created(line);
            lineMapper.insert(line);
            result.add(line);
        }
        return List.copyOf(result);
    }

    private PurchaseOrderViews.Detail loadVisibleDetail(Long tenantId, Long id) {
        ProcPurchaseOrder order = accessGuard.requireVisible(orderMapper.selectOne(
                new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .eq(ProcPurchaseOrder::getId, id)), "采购订单不存在");
        List<ProcPurchaseOrderLine> lines = loadLines(tenantId, id);
        Map<Long, BigDecimal> received = receivedTotals(tenantId, id);
        Map<Long, BigDecimal> replacements = replacementReturnedTotals(tenantId, id);
        PurchaseOrderViews.Detail detail = toDetail(order, lines, received, replacements);
        if (order.getCloseId() != null) {
            detail.setClose(closeSnapshot(tenantId, order.getCloseId()));
        }
        if (order.getReplacementReturnId() != null) {
            ProcPurchaseReturn origin = purchaseReturnMapper.selectOne(new LambdaQueryWrapper<ProcPurchaseReturn>()
                    .eq(ProcPurchaseReturn::getTenantId, tenantId)
                    .eq(ProcPurchaseReturn::getId, order.getReplacementReturnId()));
            if (origin != null) {
                detail.setReplacementSource(new PurchaseOrderViews.ReplacementSource(origin.getPoId(),
                        origin.getPoLineId(), origin.getId(), origin.getReturnNo(), origin.getQuantity().toPlainString()));
            }
        }
        return detail;
    }

    private PurchaseOrderViews.CloseSnapshot closeSnapshot(Long tenantId, Long closeId) {
        ProcPurchaseOrderClose header = closeMapper.selectOne(new LambdaQueryWrapper<ProcPurchaseOrderClose>()
                .eq(ProcPurchaseOrderClose::getTenantId, tenantId).eq(ProcPurchaseOrderClose::getId, closeId));
        if (header == null) {
            return null;
        }
        List<PurchaseOrderViews.CloseLine> lines = closeLineMapper.selectList(
                        new LambdaQueryWrapper<ProcPurchaseOrderCloseLine>()
                                .eq(ProcPurchaseOrderCloseLine::getTenantId, tenantId)
                                .eq(ProcPurchaseOrderCloseLine::getCloseId, closeId)
                                .orderByAsc(ProcPurchaseOrderCloseLine::getPoLineId))
                .stream().map(line -> new PurchaseOrderViews.CloseLine(line.getPoLineId(),
                        line.getOrderedQty().toPlainString(), line.getReceivedQty().toPlainString(),
                        line.getReturnedQty().toPlainString(), line.getRemainingQty().toPlainString(),
                        line.getInvoiceEligibleQty().toPlainString())).toList();
        return new PurchaseOrderViews.CloseSnapshot(header.getCloseNo(), header.getReason(),
                Boolean.TRUE.equals(header.getWaivedRemaining()), header.getClosedTime(),
                header.getClosedByUserId(), header.getCreateBy(), lines);
    }

    private ProcPurchaseOrder requireLocked(Long tenantId, Long id) {
        return accessGuard.requireVisible(orderMapper.selectForUpdate(tenantId, id),
                "采购订单不存在");
    }

    private List<ProcPurchaseOrderLine> loadLines(Long tenantId, Long poId) {
        return lineMapper.selectList(new LambdaQueryWrapper<ProcPurchaseOrderLine>()
                .eq(ProcPurchaseOrderLine::getTenantId, tenantId)
                .eq(ProcPurchaseOrderLine::getPoId, poId)
                .orderByAsc(ProcPurchaseOrderLine::getLineNo));
    }

    private Map<Long, BigDecimal> receivedTotals(Long tenantId, Long poId) {
        Map<Long, BigDecimal> result = new LinkedHashMap<>();
        for (ReceivedTotal total : receiptLineMapper.selectConfirmedTotals(tenantId, poId)) {
            if (total != null && total.getPoLineId() != null && total.getTotalQuantity() != null) {
                result.put(total.getPoLineId(), total.getTotalQuantity());
            }
        }
        return result;
    }

    private PurchaseOrderViews.Summary toSummary(ProcPurchaseOrder order) {
        PurchaseOrderViews.Summary result = new PurchaseOrderViews.Summary();
        fillSummary(result, order);
        return result;
    }

    private PurchaseOrderViews.Detail toDetail(
            ProcPurchaseOrder order,
            List<ProcPurchaseOrderLine> lines,
            Map<Long, BigDecimal> receivedTotals,
            Map<Long, BigDecimal> replacements) {
        PurchaseOrderViews.Detail result = new PurchaseOrderViews.Detail();
        fillSummary(result, order);
        result.setQuotationId(order.getQuotationId());
        result.setQuotationVersion(order.getQuotationVersion());
        result.setDeliveryAddress(order.getDeliveryAddress());
        result.setContactName(order.getContactName());
        result.setContactPhone(order.getContactPhone());
        boolean closed = PurchaseOrderStateMachine.CLOSED.equals(order.getStatus());
        result.setLines(lines.stream().map(line -> toLine(line,
                receivedTotals.getOrDefault(line.getId(), ZERO_QUANTITY),
                replacements.getOrDefault(line.getId(), ZERO_QUANTITY), closed)).toList());
        return result;
    }

    private void fillSummary(PurchaseOrderViews.Summary result, ProcPurchaseOrder order) {
        result.setId(order.getId());
        result.setPoNo(order.getPoNo());
        result.setSourceType(order.getSourceType());
        result.setOpeningSourceKey(order.getOpeningSourceKey());
        result.setOpeningDate(order.getOpeningDate());
        result.setLegalEntityCode(order.getLegalEntityCode());
        result.setRfqId(order.getRfqId());
        result.setSupplierId(order.getSupplierId());
        result.setSupplierNameSnapshot(order.getSupplierNameSnapshot());
        result.setTitle(order.getTitle());
        result.setTotalAmount(order.getTotalAmount());
        result.setCurrencyCode(order.getCurrencyCode());
        result.setStatus(order.getStatus());
        result.setOrderTime(order.getOrderTime());
        result.setExpectedDeliveryDate(order.getExpectedDeliveryDate());
        result.setActualDeliveryDate(order.getActualDeliveryDate());
        result.setDeliveryAddressMasked(maskAddress(order.getDeliveryAddress()));
        result.setContactNameMasked(maskName(order.getContactName()));
        result.setContactPhoneMasked(maskPhone(order.getContactPhone()));
        result.setOwnerUserId(order.getOwnerUserId());
        result.setOwnerUnitId(order.getOwnerUnitId());
        result.setVersion(order.getVersion());
        result.setCreateTime(order.getCreateTime());
        result.setUpdateTime(order.getUpdateTime());
    }

    private PurchaseOrderViews.Line toLine(
            ProcPurchaseOrderLine line, BigDecimal received, BigDecimal replacement, boolean closed) {
        PurchaseOrderViews.Line result = new PurchaseOrderViews.Line();
        result.setId(line.getId());
        result.setLineNo(line.getLineNo());
        result.setRfqLineId(line.getRfqLineId());
        result.setProjectId(line.getProjectId());
        result.setMaterialId(line.getMaterialId());
        result.setMaterialCode(line.getMaterialCode());
        result.setMaterialName(line.getMaterialName());
        result.setCategoryCode(line.getCategoryCode());
        result.setUnit(line.getUnit());
        result.setQuantity(line.getQuantity());
        result.setUnitPrice(line.getUnitPrice());
        result.setTotalPrice(line.getTotalPrice());
        result.setTaxSnapshot(taxes.snapshot(line.getTaxSnapshotJson()));
        result.setDeliveryDays(line.getDeliveryDays());
        result.setExpectedDeliveryDate(line.getExpectedDeliveryDate());
        result.setReceivedQuantity(received.setScale(6, RoundingMode.UNNECESSARY));
        BigDecimal remaining = closed ? BigDecimal.ZERO
                : line.getQuantity().subtract(received).add(replacement).max(BigDecimal.ZERO);
        result.setRemainingQuantity(remaining.setScale(6, RoundingMode.UNNECESSARY));
        result.setRemark(line.getRemark());
        result.setVersion(line.getVersion());
        return result;
    }

    private void publishCreated(ProcPurchaseOrder order, List<ProcPurchaseOrderLine> lines) {
        LocalDateTime now = LocalDateTime.now();
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("purchaseOrderId", order.getId());
        payload.put("poNo", order.getPoNo());
        payload.put("sourceType", order.getSourceType());
        payload.put("legalEntityCode", order.getLegalEntityCode());
        payload.put("rfqId", order.getRfqId());
        payload.put("supplierId", order.getSupplierId());
        payload.put("quotationId", order.getQuotationId());
        payload.put("quotationVersion", order.getQuotationVersion());
        payload.put("totalAmount", order.getTotalAmount().toPlainString());
        payload.put("currencyCode", order.getCurrencyCode());
        payload.put("status", order.getStatus());
        payload.put("lineCount", lines.size());
        reliableMessageRelay.send(DOMAIN_BINDING,
                event(eventId, CREATED_EVENT, now, order.getTenantId(), payload),
                order.getTenantId(), eventId);
    }

    private void publishConfirmed(ProcPurchaseOrder order, LocalDateTime occurredAt) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("purchaseOrderId", order.getId());
        payload.put("poNo", order.getPoNo());
        payload.put("sourceType", order.getSourceType());
        payload.put("legalEntityCode", order.getLegalEntityCode());
        payload.put("rfqId", order.getRfqId());
        payload.put("supplierId", order.getSupplierId());
        payload.put("status", PurchaseOrderStateMachine.CONFIRMED);
        payload.put("confirmedTime", occurredAt);
        reliableMessageRelay.send(DOMAIN_BINDING,
                event(eventId, CONFIRMED_EVENT, occurredAt, order.getTenantId(), payload),
                order.getTenantId(), eventId);
    }

    private GoodsReceiptContracts.DomainEvent event(
            String eventId, String eventType, LocalDateTime occurredAt,
            Long tenantId, Map<String, Object> payload) {
        return GoodsReceiptContracts.DomainEvent.builder()
                .eventId(eventId)
                .eventType(eventType)
                .occurredAt(occurredAt)
                .tenantId(tenantId)
                .payload(payload)
                .build();
    }

    private LambdaUpdateWrapper<ProcPurchaseOrder> versioned(
            ProcPurchaseOrder current, Integer version) {
        return new LambdaUpdateWrapper<ProcPurchaseOrder>()
                .eq(ProcPurchaseOrder::getTenantId, current.getTenantId())
                .eq(ProcPurchaseOrder::getId, current.getId())
                .eq(ProcPurchaseOrder::getVersion, version)
                .eq(ProcPurchaseOrder::getStatus, current.getStatus())
                .eq(ProcPurchaseOrder::getDeleted, 0)
                .setSql("version = version + 1");
    }

    private void audit(LambdaUpdateWrapper<ProcPurchaseOrder> update) {
        update.set(ProcPurchaseOrder::getUpdateTime, LocalDateTime.now())
                .set(ProcPurchaseOrder::getUpdateBy, operator());
    }

    private void requireVersion(ProcPurchaseOrder current, Integer version) {
        if (version == null || version < 0) {
            throw new BusinessException(400, "乐观锁版本不能为空且不能小于 0");
        }
        if (!version.equals(current.getVersion())) {
            throw new BusinessException(409, "采购订单已被其他请求修改");
        }
    }

    private BigDecimal requirePositiveDecimal(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0 || value.precision() - value.scale() > 13
                || Math.max(value.scale(), 0) > 6) {
            throw new BusinessException(409, field + "格式或范围无效");
        }
        return value.setScale(6, RoundingMode.UNNECESSARY);
    }

    private boolean sameDecimal(BigDecimal left, BigDecimal right) {
        return left != null && right != null && left.compareTo(right) == 0;
    }

    private void requireAmountFits(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0
                || value.precision() - value.scale() > 15
                || Math.max(value.scale(), 0) > 4) {
            throw new BusinessException(409, field + "超出允许范围");
        }
    }

    private String requiredText(String value, String field, int maxLength) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            throw new BusinessException(400, field + "不能为空");
        }
        if (normalized.length() > maxLength) {
            throw new BusinessException(400, field + "不能超过 " + maxLength + " 个字符");
        }
        return normalized;
    }

    private String normalizeRemark(String value) {
        String normalized = trimToNull(value);
        if (normalized != null && normalized.length() > 500) {
            throw new BusinessException(409, "中标报价行备注不能超过 500 个字符");
        }
        return normalized;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private String maskAddress(String value) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            return null;
        }
        return normalized.length() <= 2 ? "**" : normalized.substring(0, 2) + "***";
    }

    private String maskName(String value) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            return null;
        }
        return normalized.substring(0, 1) + "**";
    }

    private String maskPhone(String value) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            return null;
        }
        if (normalized.length() <= 7) {
            return "***";
        }
        return normalized.substring(0, 3) + "****"
                + normalized.substring(normalized.length() - 4);
    }

    private String operator() {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        return identity.username() == null || identity.username().isBlank()
                ? String.valueOf(identity.userId()) : identity.username();
    }

    private record PreparedAward(
            List<PreparedLine> lines,
            BigDecimal totalAmount,
            LocalDate headerExpectedDeliveryDate) {
    }

    private record PreparedLine(
            ProcRfqLine rfqLine,
            BigDecimal unitPrice,
            BigDecimal totalPrice,
            Integer deliveryDays,
            LocalDate expectedDeliveryDate,
            String remark) {
    }

    /**
     * 已存在采购订单及其明细快照。
     */
    private record ExistingAward(
            ProcPurchaseOrder order,
            List<ProcPurchaseOrderLine> lines) {
    }
}
