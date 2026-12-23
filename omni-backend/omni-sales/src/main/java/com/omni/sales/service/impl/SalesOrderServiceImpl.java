package com.omni.sales.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.common.service.erp.OrderOpeningStore;
import com.omni.common.service.finance.ApprovedTaxProjection;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.sales.client.CrmInternalClient;
import com.omni.sales.client.FinanceInternalClient;
import com.omni.sales.client.MasterInternalClient;
import com.omni.sales.dto.SalesDtos;
import com.omni.sales.dto.SalesInternalDtos;
import com.omni.sales.entity.SalOrder;
import com.omni.sales.entity.SalOrderLine;
import com.omni.sales.entity.SalQuote;
import com.omni.sales.entity.SalQuoteLine;
import com.omni.sales.mapper.SalOrderLineMapper;
import com.omni.sales.mapper.SalOrderMapper;
import com.omni.sales.mapper.SalQuoteLineMapper;
import com.omni.sales.mapper.SalQuoteMapper;
import com.omni.sales.service.SalesOrderService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 销售报价与订单服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SalesOrderServiceImpl implements SalesOrderService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal ONE = BigDecimal.ONE;

    private final SalQuoteMapper quoteMapper;
    private final SalQuoteLineMapper quoteLineMapper;
    private final SalOrderMapper orderMapper;
    private final SalOrderLineMapper orderLineMapper;
    private final CrmInternalClient crmClient;
    private final MasterInternalClient masterClient;
    private final FinanceInternalClient financeInternalClient;
    private final ProjectOrderAccess projectAccess;
    private final ApprovedTaxProjection taxes;
    private final OrderOpeningStore openingStore;

    @Value("${omni.sales.pilot-legal-entity:LE-PILOT-01}")
    private String pilotLegalEntity = "LE-PILOT-01";

    @Value("${omni.erp.opening-base-currency:CNY}")
    private String openingCurrency = "CNY";

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public OrderOpeningDtos.Receipt importOpeningOrders(OrderOpeningDtos.Batch request) {
        if (!pilotLegalEntity.equals(request.legalEntityCode()) || !openingCurrency.equals(request.currencyCode())) {
            throw new BusinessException(403, "未结销售必须属于当前试点法人及本位币");
        }
        var actor = ServiceIdentityContext.require();
        return openingStore.importOrders(actor, request, 2, (batchId, batch) -> {
            Set<Long> partners = new HashSet<>();
            Set<Long> projects = new HashSet<>();
            Map<Long, MasterInternalClient.SkuSummary> skus = new HashMap<>();
            List<OrderOpeningDtos.ImportedOrder> result = new ArrayList<>();
            for (var source : batch.orders()) {
                if (source.delivery() != null) {
                    throw new BusinessException(400, "销售切换清单使用销售订单的交付入口");
                }
                if (partners.add(source.partnerId())) {
                    requireSalesCustomer(actor.tenantId(), source.partnerId());
                }
                var order = saveOpeningOrder(batchId, batch, source, actor);
                var lines = saveOpeningLines(batch, source, order, actor, projects, skus);
                result.add(new OrderOpeningDtos.ImportedOrder(order.getId(), order.getOrderNo(), source.sourceOrderId(),
                        source.sourceOrderNo(), source.orderDate(), order.getPartnerId(), lines));
            }
            return result;
        });
    }

    /** {@inheritDoc} */
    @Override
    public OrderOpeningDtos.Receipt openingReceipt(String batchKey) {
        return openingStore.receipt(ServiceIdentityContext.requireTenantId(), batchKey);
    }

    private SalOrder saveOpeningOrder(Long batchId, OrderOpeningDtos.Batch batch, OrderOpeningDtos.Order source,
                                      ServiceRequestIdentity actor) {
        var order = new SalOrder();
        order.setTenantId(actor.tenantId());
        order.setLegalEntityCode(batch.legalEntityCode());
        order.setCurrencyCode(batch.currencyCode());
        order.setPartnerId(source.partnerId());
        order.setOpeningSourceKey(batch.sourceSystem() + ":" + source.sourceOrderId());
        order.setOpeningDate(batch.cutoverDate());
        order.setOrderNo("TMP-" + UUID.randomUUID());
        order.setStatus("CONFIRMED");
        order.setTotalAmount(source.lines().stream().map(line -> line.netAmount(2)).reduce(ZERO, BigDecimal::add));
        order.setConfirmRequestId("OPENING:" + batchId + ":" + source.sourceOrderId());
        order.setVersion(0);
        order.setDeleted(0);
        order.setCreateBy(actor.username());
        order.setUpdateBy(actor.username());
        orderMapper.insert(order);
        assignOrderNo(order);
        return order;
    }

    private List<OrderOpeningDtos.ImportedLine> saveOpeningLines(OrderOpeningDtos.Batch batch,
            OrderOpeningDtos.Order source, SalOrder order, ServiceRequestIdentity actor, Set<Long> projects,
            Map<Long, MasterInternalClient.SkuSummary> skus) {
        List<OrderOpeningDtos.ImportedLine> result = new ArrayList<>();
        for (var line : source.lines()) {
            BigDecimal net = line.netAmount(2);
            Long orderLineId = null;
            if (line.openQty().signum() > 0) {
                var sku = skus.computeIfAbsent(line.itemId(), id -> loadSku(actor.tenantId(), id));
                if (!line.itemId().equals(sku.getId()) || !Integer.valueOf(1).equals(sku.getStatus())
                        || !line.unit().equals(sku.getBaseUnit())) {
                    throw new BusinessException(409, "未结销售行须对应启用的 SKU 和基本单位");
                }
                if (line.projectId() != null && projects.add(line.projectId())) {
                    projectAccess.require(actor, batch.legalEntityCode(), line.projectId());
                }
                orderLineId = saveOpeningLine(batch, order, actor, line, sku, net).getId();
            }
            result.add(new OrderOpeningDtos.ImportedLine(orderLineId, line, net.toPlainString()));
        }
        return result;
    }

    private SalOrderLine saveOpeningLine(OrderOpeningDtos.Batch batch, SalOrder order, ServiceRequestIdentity actor,
            OrderOpeningDtos.Line source, MasterInternalClient.SkuSummary sku, BigDecimal net) {
        var line = new SalOrderLine();
        line.setTenantId(actor.tenantId());
        line.setOrderId(order.getId());
        line.setLineNo(source.lineNo());
        line.setProjectId(source.projectId());
        line.setSkuId(sku.getId());
        line.setSkuCode(sku.getSkuCode());
        line.setSkuName(sku.getSkuName());
        line.setUnit(sku.getBaseUnit());
        line.setQuantity(source.openQty());
        line.setUnitPrice(source.unitPrice());
        line.setDiscountRate(source.discountRate());
        line.setTotalAmount(net);
        line.setTaxSnapshotJson(taxes.freeze(actor.tenantId(), source.taxConfigurationId(), batch.legalEntityCode(),
                batch.currencyCode(), batch.cutoverDate(), net));
        line.setFulfilledQty(ZERO);
        line.setReturnedQty(ZERO);
        line.setVersion(0);
        line.setDeleted(0);
        line.setCreateBy(actor.username());
        line.setUpdateBy(actor.username());
        orderLineMapper.insert(line);
        return line;
    }

    private void requireSalesCustomer(Long tenantId, Long partnerId) {
        var partner = loadPartner(tenantId, partnerId);
        if (!partnerId.equals(partner.getId()) || !Integer.valueOf(1).equals(partner.getStatus())
                || partner.getRoles() == null || !partner.getRoles().contains("CUSTOMER")) {
            throw new BusinessException(409, "未结销售须对应本租户启用的客户");
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SalesDtos.QuoteView createQuote(
            Long tenantId, SalesDtos.CreateQuoteRequest request) {
        requireLegalEntityAccess(tenantId, request.getLegalEntityCode());
        SalQuote existing = quoteMapper.selectOne(new LambdaQueryWrapper<SalQuote>()
                .eq(SalQuote::getTenantId, tenantId)
                .eq(SalQuote::getRequestId, request.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            if (!fingerprint(request).equals(quoteFingerprint(existing, tenantId))) {
                throw new BusinessException(409, "相同请求 ID 提交了不同内容");
            }
            return quoteView(tenantId, existing);
        }
        CrmInternalClient.OpportunitySummary opportunity = loadOpportunity(
                tenantId, request.getOpportunityId());
        if ("LOST".equals(opportunity.getStatus())) {
            throw new BusinessException(409, "输单商机不能创建报价");
        }
        Long partnerId = resolveCustomerPartner(tenantId, opportunity.getCustomerId());
        MasterInternalClient.PartnerSummary partner = loadPartner(tenantId, partnerId);
        if (partner.getStatus() == null || partner.getStatus() != 1
                || partner.getRoles() == null || !partner.getRoles().contains("CUSTOMER")) {
            throw new BusinessException(403, "伙伴不具备客户角色，不能引用");
        }
        requirePartnerAdmission(tenantId, partner, request.getLegalEntityCode());
        List<PreparedLine> prepared = new ArrayList<>();
        Set<Long> verifiedProjects = new HashSet<>();
        BigDecimal total = ZERO;
        LocalDate quoteDate = LocalDate.now();
        int lineNo = 1;
        for (SalesDtos.Line line : request.getLines()) {
            Long projectId = line.getProjectId();
            if (projectId != null && verifiedProjects.add(projectId)) {
                projectAccess.require(ServiceIdentityContext.require(), request.getLegalEntityCode(), projectId);
            }
            MasterInternalClient.SkuSummary sku = loadSku(tenantId, line.getSkuId());
            if (sku.getStatus() == null || sku.getStatus() != 1) {
                throw new BusinessException(409, "SKU 已停用: " + line.getSkuId());
            }
            BigDecimal quantity = line.getQuantity().setScale(6, RoundingMode.HALF_UP);
            BigDecimal price = line.getUnitPrice().setScale(6, RoundingMode.HALF_UP);
            BigDecimal discount = line.getDiscountRate() == null
                    ? ZERO : line.getDiscountRate().setScale(6, RoundingMode.HALF_UP);
            BigDecimal amount = quantity.multiply(price)
                    .multiply(ONE.subtract(discount)).setScale(2, RoundingMode.HALF_UP);
            total = total.add(amount);
            String taxSnapshot = taxes.freeze(tenantId, line.getTaxConfigurationId(), request.getLegalEntityCode(),
                    request.getCurrencyCode(), quoteDate, amount);
            prepared.add(new PreparedLine(lineNo++, sku, projectId, quantity, price, discount, amount, taxSnapshot));
        }
        if (total.signum() <= 0) {
            throw new BusinessException(400, "报价金额必须大于零");
        }
        SalQuote quote = new SalQuote();
        quote.setTenantId(tenantId);
        quote.setLegalEntityCode(request.getLegalEntityCode());
        quote.setOpportunityId(opportunity.getId());
        quote.setOpportunityVersion(opportunity.getVersion());
        quote.setCustomerId(opportunity.getCustomerId());
        quote.setPartnerId(partnerId);
        quote.setQuoteNo("TMP-" + UUID.randomUUID());
        quote.setStatus("DRAFT");
        quote.setCurrencyCode(request.getCurrencyCode());
        quote.setTotalAmount(total);
        quote.setRequestId(request.getRequestId());
        quote.setMemo(request.getMemo());
        quote.setVersion(0);
        quote.setDeleted(0);
        quote.setCreateBy("sales");
        quote.setUpdateBy("sales");
        quoteMapper.insert(quote);
        String quoteNo = "SQ-" + tenantId + "-" + quote.getId();
        quoteMapper.update(null, new LambdaUpdateWrapper<SalQuote>()
                .eq(SalQuote::getTenantId, tenantId)
                .eq(SalQuote::getId, quote.getId())
                .set(SalQuote::getQuoteNo, quoteNo));
        quote.setQuoteNo(quoteNo);
        for (PreparedLine line : prepared) {
            SalQuoteLine entity = new SalQuoteLine();
            entity.setTenantId(tenantId);
            entity.setQuoteId(quote.getId());
            entity.setLineNo(line.lineNo());
            entity.setSkuId(line.sku().getId());
            entity.setProjectId(line.projectId());
            entity.setSkuCode(line.sku().getSkuCode());
            entity.setSkuName(line.sku().getSkuName());
            entity.setUnit(line.sku().getBaseUnit());
            entity.setQuantity(line.quantity());
            entity.setUnitPrice(line.price());
            entity.setDiscountRate(line.discount());
            entity.setTotalAmount(line.amount());
            entity.setTaxSnapshotJson(line.taxSnapshot());
            entity.setVersion(0);
            entity.setDeleted(0);
            entity.setCreateBy("sales");
            entity.setUpdateBy("sales");
            quoteLineMapper.insert(entity);
        }
        return quoteView(tenantId, quote);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SalesDtos.OrderView confirmQuote(
            Long tenantId, Long quoteId, SalesDtos.ConfirmRequest request) {
        SalQuote quote = quoteMapper.selectForUpdate(tenantId, quoteId);
        if (quote == null) {
            throw new BusinessException(404, "报价不存在");
        }
        SalOrder existingOrder = orderMapper.selectOne(new LambdaQueryWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, tenantId)
                .eq(SalOrder::getQuoteId, quoteId)
                .last("LIMIT 1"));
        if (existingOrder != null) {
            if (!existingOrder.getConfirmRequestId().equals(request.getConfirmRequestId())) {
                throw new BusinessException(409, "报价已用其他确认动作生成订单");
            }
            return orderView(tenantId, existingOrder);
        }
        if (!"DRAFT".equals(quote.getStatus())) {
            throw new BusinessException(409, "报价状态不允许确认");
        }
        requireLegalEntityAccess(tenantId, quote.getLegalEntityCode());
        CrmInternalClient.OpportunitySummary opportunity = loadOpportunity(
                tenantId, quote.getOpportunityId());
        if ("LOST".equals(opportunity.getStatus())) {
            throw new BusinessException(409, "输单商机不能确认订单");
        }
        List<SalQuoteLine> quoteLines = quoteLineMapper.selectList(
                new LambdaQueryWrapper<SalQuoteLine>()
                        .eq(SalQuoteLine::getTenantId, tenantId)
                        .eq(SalQuoteLine::getQuoteId, quoteId)
                        .orderByAsc(SalQuoteLine::getLineNo));
        if (quoteLines.isEmpty()) {
            throw new BusinessException(409, "报价没有明细");
        }
        LocalDate confirmationDate = LocalDate.now();
        quoteLines.forEach(line -> taxes.requireEffective(line.getTaxSnapshotJson(), confirmationDate));
        MasterInternalClient.PartnerLegalEntityBinding binding = requireConfirmedCustomer(
                tenantId, quote.getPartnerId(), quote.getLegalEntityCode());
        requireOverdueGuard(tenantId, quote.getPartnerId(), quote.getLegalEntityCode(), binding);
        SalOrder order = new SalOrder();
        order.setTenantId(tenantId);
        order.setLegalEntityCode(quote.getLegalEntityCode());
        order.setQuoteId(quoteId);
        order.setOpportunityId(quote.getOpportunityId());
        order.setPartnerId(quote.getPartnerId());
        order.setOrderNo("TMP-" + UUID.randomUUID());
        order.setStatus("CONFIRMED");
        order.setCurrencyCode(quote.getCurrencyCode());
        order.setTotalAmount(quote.getTotalAmount());
        order.setConfirmRequestId(request.getConfirmRequestId());
        order.setVersion(0);
        order.setDeleted(0);
        order.setCreateBy("sales");
        order.setUpdateBy("sales");
        orderMapper.insert(order);
        assignOrderNo(order);
        for (SalQuoteLine source : quoteLines) {
            SalOrderLine line = new SalOrderLine();
            line.setTenantId(tenantId);
            line.setOrderId(order.getId());
            line.setLineNo(source.getLineNo());
            line.setProjectId(source.getProjectId());
            line.setQuoteLineId(source.getId());
            line.setQuoteVersion(quote.getVersion());
            line.setSkuId(source.getSkuId());
            line.setSkuCode(source.getSkuCode());
            line.setSkuName(source.getSkuName());
            line.setUnit(source.getUnit());
            line.setQuantity(source.getQuantity());
            line.setUnitPrice(source.getUnitPrice());
            line.setDiscountRate(source.getDiscountRate());
            line.setTotalAmount(source.getTotalAmount());
            line.setTaxSnapshotJson(source.getTaxSnapshotJson());
            line.setFulfilledQty(BigDecimal.ZERO);
            line.setReturnedQty(BigDecimal.ZERO);
            line.setVersion(0);
            line.setDeleted(0);
            line.setCreateBy("sales");
            line.setUpdateBy("sales");
            orderLineMapper.insert(line);
        }
        if (!Integer.valueOf(1).equals(binding.getIsInternal())
                && requireCreditFreeze(tenantId, order, quoteId, request.getConfirmRequestId())) {
            order.setCreditFrozen(1);
            orderMapper.update(null, new LambdaUpdateWrapper<SalOrder>()
                    .eq(SalOrder::getTenantId, tenantId).eq(SalOrder::getId, order.getId())
                    .set(SalOrder::getCreditFrozen, 1));
        }
        quoteMapper.update(null, new LambdaUpdateWrapper<SalQuote>()
                .eq(SalQuote::getTenantId, tenantId)
                .eq(SalQuote::getId, quoteId)
                .eq(SalQuote::getStatus, "DRAFT")
                .set(SalQuote::getStatus, "CONFIRMED")
                .setSql("version = version + 1"));
        return orderView(tenantId, order);
    }

    /** {@inheritDoc} */
    @Override
    public SalesInternalDtos.OpenUnbilledSummary openUnbilledSummary(
            Long tenantId, String legalEntityCode, Long partnerId, String currencyCode) {
        List<SalOrder> orders = orderMapper.selectList(new LambdaQueryWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, tenantId)
                .eq(SalOrder::getLegalEntityCode, legalEntityCode)
                .eq(SalOrder::getPartnerId, partnerId)
                .eq(SalOrder::getCurrencyCode, currencyCode)
                .eq(SalOrder::getStatus, "CONFIRMED")
                .eq(SalOrder::getCreditFrozen, 1));
        SalesInternalDtos.OpenUnbilledSummary summary = new SalesInternalDtos.OpenUnbilledSummary();
        summary.setOrderCount(orders.size());
        if (orders.isEmpty()) {
            summary.setTotalAmount("0.00");
            return summary;
        }
        List<Long> orderIds = orders.stream().map(SalOrder::getId).toList();
        List<SalOrderLine> lines = orderLineMapper.selectList(new LambdaQueryWrapper<SalOrderLine>()
                .eq(SalOrderLine::getTenantId, tenantId)
                .in(SalOrderLine::getOrderId, orderIds));
        BigDecimal total = BigDecimal.ZERO;
        for (SalOrderLine line : lines) {
            BigDecimal quantity = line.getQuantity() == null ? BigDecimal.ZERO : line.getQuantity();
            BigDecimal returned = line.getReturnedQty() == null ? BigDecimal.ZERO : line.getReturnedQty();
            BigDecimal remaining = quantity.subtract(returned).max(BigDecimal.ZERO);
            if (quantity.signum() > 0 && line.getTotalAmount() != null) {
                total = total.add(line.getTotalAmount().multiply(remaining)
                        .divide(quantity, 2, java.math.RoundingMode.HALF_UP));
            }
        }
        summary.setTotalAmount(total.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        return summary;
    }

    private void assignOrderNo(SalOrder order) {
        String orderNo = "SO-" + order.getTenantId() + "-" + order.getId();
        int updated = orderMapper.update(null, new LambdaUpdateWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, order.getTenantId()).eq(SalOrder::getId, order.getId())
                .set(SalOrder::getOrderNo, orderNo));
        if (updated != 1) {
            throw new BusinessException(409, "销售订单编号写入失败");
        }
        order.setOrderNo(orderNo);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<SalesDtos.QuoteView> quotePage(Long tenantId, SalesDtos.Query query) {
        int current = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 10
                : Math.min(query.getSize(), 100);
        LambdaQueryWrapper<SalQuote> wrapper = new LambdaQueryWrapper<SalQuote>()
                .eq(SalQuote::getTenantId, tenantId);
        if (query.getStatus() != null && !query.getStatus().isBlank()) {
            wrapper.eq(SalQuote::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(SalQuote::getId);
        Page<SalQuote> page = quoteMapper.selectPage(new Page<>(current, size), wrapper);
        return new PageResult<>(page.getRecords().stream()
                .map(quote -> quoteView(tenantId, quote)).toList(),
                page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public SalesDtos.QuoteView quoteGet(Long tenantId, Long id) {
        SalQuote quote = quoteMapper.selectOne(new LambdaQueryWrapper<SalQuote>()
                .eq(SalQuote::getTenantId, tenantId)
                .eq(SalQuote::getId, id)
                .last("LIMIT 1"));
        if (quote == null) {
            throw new BusinessException(404, "报价不存在");
        }
        return quoteView(tenantId, quote);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<SalesDtos.OrderView> orderPage(Long tenantId, SalesDtos.Query query) {
        int current = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 10
                : Math.min(query.getSize(), 100);
        LambdaQueryWrapper<SalOrder> wrapper = new LambdaQueryWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, tenantId);
        if (query.getStatus() != null && !query.getStatus().isBlank()) {
            wrapper.eq(SalOrder::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(SalOrder::getId);
        Page<SalOrder> page = orderMapper.selectPage(new Page<>(current, size), wrapper);
        return new PageResult<>(page.getRecords().stream()
                .map(order -> orderView(tenantId, order)).toList(),
                page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public SalesDtos.OrderView orderGet(Long tenantId, Long id) {
        SalOrder order = orderMapper.selectOne(new LambdaQueryWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, tenantId)
                .eq(SalOrder::getId, id)
                .last("LIMIT 1"));
        if (order == null) {
            throw new BusinessException(404, "销售订单不存在");
        }
        return orderView(tenantId, order);
    }

    /** {@inheritDoc} */
    @Override
    public List<TaxConfigurationContracts.Version> availableTaxConfigurations(Long tenantId, String currency) {
        return availableTaxConfigurations(tenantId, currency, pilotLegalEntity);
    }

    /** {@inheritDoc} */
    @Override
    public List<TaxConfigurationContracts.Version> availableTaxConfigurations(
            Long tenantId, String currency, String legalEntityCode) {
        String entityCode = StringUtils.hasText(legalEntityCode) ? legalEntityCode.trim() : pilotLegalEntity;
        return taxes.active(tenantId, entityCode, currency, LocalDate.now());
    }

    private CrmInternalClient.OpportunitySummary loadOpportunity(Long tenantId, Long id) {
        R<CrmInternalClient.OpportunitySummary> response;
        try {
            response = crmClient.opportunity(tenantId, tenantId, id);
        } catch (FeignException exception) {
            throw new BusinessException(503, "CRM 商机服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "商机不存在或不可访问");
        }
        return response.getData();
    }

    private Long resolveCustomerPartner(Long tenantId, Long customerId) {
        R<MasterInternalClient.SourceMapping> response;
        try {
            response = masterClient.resolve(tenantId, tenantId, "CRM", "CUSTOMER",
                    String.valueOf(customerId));
        } catch (FeignException exception) {
            throw new BusinessException(503, "主数据映射服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null
                || response.getData().getTargetId() == null) {
            throw new BusinessException(409,
                    "MASTER_MAPPING_MISSING:CRM:CUSTOMER:" + customerId + " CRM 客户未映射到主数据伙伴");
        }
        return response.getData().getTargetId();
    }

    private MasterInternalClient.PartnerSummary loadPartner(Long tenantId, Long id) {
        R<MasterInternalClient.PartnerSummary> response;
        try {
            response = masterClient.partner(tenantId, tenantId, id);
        } catch (FeignException exception) {
            throw new BusinessException(503, "主数据伙伴服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "伙伴不存在");
        }
        return response.getData();
    }

    /** 确认下单前重新校验伙伴启停、三态准入与法人绑定，防止停用/拉黑后继续成单。 */
    private MasterInternalClient.PartnerLegalEntityBinding requireConfirmedCustomer(
            Long tenantId, Long partnerId, String legalEntityCode) {
        MasterInternalClient.PartnerSummary partner = loadPartner(tenantId, partnerId);
        if (partner.getStatus() == null || partner.getStatus() != 1
                || partner.getRoles() == null || !partner.getRoles().contains("CUSTOMER")) {
            throw new BusinessException(403, "伙伴已停用或不再具备客户角色，不能确认下单");
        }
        return requirePartnerAdmission(tenantId, partner, legalEntityCode);
    }

    /** 客商准入守防线：三态校验（内部客商豁免审批/黑名单）与目标法人 ACTIVE 角色绑定校验。 */
    private MasterInternalClient.PartnerLegalEntityBinding requirePartnerAdmission(
            Long tenantId, MasterInternalClient.PartnerSummary partner, String legalEntityCode) {
        if (partner.getStatus() == null || partner.getStatus() != 1) {
            throw new BusinessException(403, "伙伴已停用，不能交易");
        }
        if (!Integer.valueOf(1).equals(partner.getIsInternal())) {
            if (!"APPROVED".equals(partner.getApprovalStatus())
                    || !"ACTIVE".equals(partner.getBusinessStatus())
                    || Integer.valueOf(1).equals(partner.getBlacklisted())) {
                throw new BusinessException(403, "伙伴未通过准入、已停用或已列入黑名单，不能交易");
            }
        }
        MasterInternalClient.PartnerLegalEntityBinding binding =
                loadBinding(tenantId, partner.getId(), legalEntityCode, "CUSTOMER");
        if (!binding.isBound()) {
            throw new BusinessException(409,
                    "PARTNER_LEGAL_ENTITY_NOT_BOUND:" + partner.getId() + ":" + legalEntityCode);
        }
        if (!"ACTIVE".equals(binding.getCooperationStatus())) {
            throw new BusinessException(409,
                    "PARTNER_LEGAL_ENTITY_NOT_ACTIVE:" + partner.getId() + ":" + legalEntityCode);
        }
        return binding;
    }

    /** 下单逾期硬拦截：非 PREPAID 且非内部客商时查询财务逾期摘要，命中拦截返回 409 PARTNER_AR_OVERDUE。 */
    private void requireOverdueGuard(Long tenantId, Long partnerId, String legalEntityCode,
                                     MasterInternalClient.PartnerLegalEntityBinding binding) {
        if (binding == null || "PREPAID".equals(binding.getSettlementMode())) {
            return;
        }
        MasterInternalClient.PartnerSummary partner = loadPartner(tenantId, partnerId);
        if (Integer.valueOf(1).equals(partner.getIsInternal())) {
            return;
        }
        R<FinanceInternalClient.OverdueSummary> response;
        try {
            response = financeInternalClient.overdueSummary(tenantId, tenantId, legalEntityCode, partnerId);
        } catch (FeignException exception) {
            throw new BusinessException(503, "财务逾期校验服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "财务逾期校验服务返回异常");
        }
        FinanceInternalClient.OverdueSummary summary = response.getData();
        if (summary.isBlockTriggered()) {
            throw new BusinessException(409, "PARTNER_AR_OVERDUE:" + partnerId
                    + " count=" + summary.getOverdueCount()
                    + " amount=" + summary.getOverdueAmount()
                    + " maxOverdueDays=" + summary.getMaxOverdueDays());
        }
    }

    /** 下单确认时按订单净额同步冻结信控额度，采用与 quoteId 绑定的确定性幂等键并在事务回滚时补偿解冻。 */
    private boolean requireCreditFreeze(Long tenantId, SalOrder order, Long quoteId, String confirmRequestId) {
        String actionId = "SO_FREEZE:Q" + (quoteId == null ? order.getId() : quoteId) + ":" + confirmRequestId;
        FinanceInternalClient.CreditFreezeRequest freeze = new FinanceInternalClient.CreditFreezeRequest();
        freeze.setPartnerId(order.getPartnerId());
        freeze.setLegalEntityCode(order.getLegalEntityCode());
        freeze.setCurrencyCode(order.getCurrencyCode());
        freeze.setRoleCode("CUSTOMER");
        freeze.setAmount(order.getTotalAmount());
        freeze.setSourceType("SALES_ORDER");
        freeze.setSourceId(order.getId());
        freeze.setOrderId(order.getId());
        freeze.setSourceNo(order.getOrderNo());
        freeze.setActionId(actionId);
        R<FinanceInternalClient.CreditFreezeResult> response;
        try {
            response = financeInternalClient.precheckAndFreeze(tenantId, freeze);
        } catch (FeignException exception) {
            throw new BusinessException(503, "信控服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "信控服务返回异常");
        }
        if (!response.getData().isAllowed()) {
            throw new BusinessException(409, "CREDIT_INSUFFICIENT:" + response.getData().getReason());
        }
        if (response.getData().isManaged() && TransactionSynchronizationManager.isActualTransactionActive()) {
            registerRollbackUnfreeze(tenantId, order, quoteId, confirmRequestId);
        }
        return response.getData().isManaged();
    }

    private void registerRollbackUnfreeze(Long tenantId, SalOrder order, Long quoteId, String confirmRequestId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) {
                    return;
                }
                FinanceInternalClient.CreditFreezeRequest comp = new FinanceInternalClient.CreditFreezeRequest();
                comp.setPartnerId(order.getPartnerId());
                comp.setLegalEntityCode(order.getLegalEntityCode());
                comp.setCurrencyCode(order.getCurrencyCode());
                comp.setRoleCode("CUSTOMER");
                comp.setAmount(order.getTotalAmount());
                comp.setSourceType("SALES_ORDER");
                comp.setSourceId(order.getId());
                comp.setOrderId(order.getId());
                comp.setSourceNo(order.getOrderNo());
                comp.setActionId("SO_FREEZE_COMP:Q" + (quoteId == null ? order.getId() : quoteId)
                        + ":" + confirmRequestId);
                comp.setRemark("销售成单事务回滚补偿解冻");
                try {
                    financeInternalClient.unfreeze(tenantId, comp);
                } catch (RuntimeException exception) {
                    log.error("销售成单回滚补偿解冻失败，需由信控对账或手工重置兜底: tenantId={}, quoteId={}, actionId={}, message={}",
                            tenantId, quoteId, comp.getActionId(), exception.getMessage());
                }
            }
        });
    }

    private void requireLegalEntityAccess(Long tenantId, String legalEntityCode) {
        Long userId;
        try {
            userId = ServiceIdentityContext.require().userId();
        } catch (BusinessException ignored) {
            return;
        }
        if (userId == null || userId <= 0) {
            return;
        }
        if (!loadLegalEntityAccess(tenantId, userId, legalEntityCode)) {
            throw new BusinessException(403, "法人不在当前用户授权范围");
        }
    }

    private MasterInternalClient.PartnerLegalEntityBinding loadBinding(
            Long tenantId, Long partnerId, String legalEntityCode, String roleCode) {
        R<MasterInternalClient.PartnerLegalEntityBinding> response;
        try {
            response = masterClient.partnerLegalEntityBinding(
                    tenantId, tenantId, partnerId, legalEntityCode, roleCode);
        } catch (FeignException exception) {
            throw new BusinessException(503, "主数据法人绑定服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "主数据法人绑定服务返回异常");
        }
        return response.getData();
    }

    /** 校验当前用户是否被授权使用指定法人；主数据不可用时失败关闭。 */
    private boolean loadLegalEntityAccess(Long tenantId, Long userId, String legalEntityCode) {
        R<Boolean> response;
        try {
            response = masterClient.legalEntityAccess(tenantId, tenantId, userId, legalEntityCode);
        } catch (FeignException exception) {
            throw new BusinessException(503, "主数据法人授权服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "主数据法人授权服务返回异常");
        }
        return response.getData();
    }

    /** {@inheritDoc} */
    @Override
    public long activeReferenceCountByPartner(Long tenantId, Long partnerId) {
        Long openQuotes = quoteMapper.selectCount(new LambdaQueryWrapper<SalQuote>()
                .eq(SalQuote::getTenantId, tenantId)
                .eq(SalQuote::getPartnerId, partnerId)
                .eq(SalQuote::getStatus, "DRAFT"));
        List<SalOrder> candidateOrders = orderMapper.selectList(new LambdaQueryWrapper<SalOrder>()
                .eq(SalOrder::getTenantId, tenantId)
                .eq(SalOrder::getPartnerId, partnerId)
                .notIn(SalOrder::getStatus, "CLOSED", "CANCELLED"));
        long unfulfilledOrders = 0L;
        if (!candidateOrders.isEmpty()) {
            List<Long> orderIds = candidateOrders.stream().map(SalOrder::getId).toList();
            List<SalOrderLine> lines = orderLineMapper.selectList(new LambdaQueryWrapper<SalOrderLine>()
                    .eq(SalOrderLine::getTenantId, tenantId)
                    .in(SalOrderLine::getOrderId, orderIds));
            Set<Long> ordersWithUnfulfilledLines = new HashSet<>();
            for (SalOrderLine line : lines) {
                BigDecimal qty = line.getQuantity() == null ? ZERO : line.getQuantity();
                BigDecimal fulfilled = line.getFulfilledQty() == null ? ZERO : line.getFulfilledQty();
                if (fulfilled.compareTo(qty) < 0) {
                    ordersWithUnfulfilledLines.add(line.getOrderId());
                }
            }
            unfulfilledOrders = ordersWithUnfulfilledLines.size();
        }
        return (openQuotes == null ? 0L : openQuotes) + unfulfilledOrders;
    }

    private MasterInternalClient.SkuSummary loadSku(Long tenantId, Long id) {
        R<MasterInternalClient.SkuSummary> response;
        try {
            response = masterClient.sku(tenantId, tenantId, id);
        } catch (FeignException exception) {
            throw new BusinessException(503, "主数据 SKU 服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "SKU 不存在");
        }
        return response.getData();
    }

    private SalesDtos.QuoteView quoteView(Long tenantId, SalQuote quote) {
        SalesDtos.QuoteView view = new SalesDtos.QuoteView();
        view.setId(quote.getId());
        view.setQuoteNo(quote.getQuoteNo());
        view.setOpportunityId(quote.getOpportunityId());
        view.setOpportunityVersion(quote.getOpportunityVersion());
        view.setCustomerId(quote.getCustomerId());
        view.setPartnerId(quote.getPartnerId());
        view.setStatus(quote.getStatus());
        view.setCurrencyCode(quote.getCurrencyCode());
        view.setTotalAmount(quote.getTotalAmount().toPlainString());
        view.setMemo(quote.getMemo());
        view.setLines(quoteLineMapper.selectList(new LambdaQueryWrapper<SalQuoteLine>()
                        .eq(SalQuoteLine::getTenantId, tenantId)
                        .eq(SalQuoteLine::getQuoteId, quote.getId())
                        .orderByAsc(SalQuoteLine::getLineNo))
                .stream().map(line -> {
                    SalesDtos.LineView lineView = new SalesDtos.LineView();
                    lineView.setProjectId(line.getProjectId());
                    lineView.setTaxSnapshot(taxes.snapshot(line.getTaxSnapshotJson()));
                    fillLine(lineView, line.getLineNo(), line.getSkuId(), line.getSkuCode(),
                            line.getSkuName(), line.getUnit(), line.getQuantity(),
                            line.getUnitPrice(), line.getDiscountRate(), line.getTotalAmount());
                    return lineView;
                }).toList());
        return view;
    }

    private SalesDtos.OrderView orderView(Long tenantId, SalOrder order) {
        SalesDtos.OrderView view = new SalesDtos.OrderView();
        view.setId(order.getId());
        view.setOrderNo(order.getOrderNo());
        view.setQuoteId(order.getQuoteId());
        view.setOpportunityId(order.getOpportunityId());
        view.setOpeningSourceKey(order.getOpeningSourceKey());
        view.setOpeningDate(order.getOpeningDate());
        view.setPartnerId(order.getPartnerId());
        view.setStatus(order.getStatus());
        view.setCurrencyCode(order.getCurrencyCode());
        view.setLegalEntityCode(order.getLegalEntityCode());
        view.setTotalAmount(order.getTotalAmount().toPlainString());
        view.setLines(orderLineMapper.selectList(new LambdaQueryWrapper<SalOrderLine>()
                        .eq(SalOrderLine::getTenantId, tenantId)
                        .eq(SalOrderLine::getOrderId, order.getId())
                        .orderByAsc(SalOrderLine::getLineNo))
                .stream().map(line -> {
                    SalesDtos.OrderLineView lineView = new SalesDtos.OrderLineView();
                    lineView.setId(line.getId());
                    lineView.setProjectId(line.getProjectId());
                    lineView.setQuoteLineId(line.getQuoteLineId());
                    lineView.setTaxSnapshot(taxes.snapshot(line.getTaxSnapshotJson()));
                    lineView.setQuoteVersion(line.getQuoteVersion());
                    fillLine(lineView, line.getLineNo(), line.getSkuId(), line.getSkuCode(),
                            line.getSkuName(), line.getUnit(), line.getQuantity(),
                            line.getUnitPrice(), line.getDiscountRate(), line.getTotalAmount());
                    lineView.setFulfilledQty(line.getFulfilledQty().toPlainString());
                    lineView.setReturnedQty(line.getReturnedQty().toPlainString());
                    return lineView;
                }).toList());
        return view;
    }

    private void fillLine(SalesDtos.LineView view, Integer lineNo, Long skuId, String skuCode,
                          String skuName, String unit, BigDecimal quantity, BigDecimal price,
                          BigDecimal discount, BigDecimal amount) {
        view.setLineNo(lineNo);
        view.setSkuId(skuId);
        view.setSkuCode(skuCode);
        view.setSkuName(skuName);
        view.setUnit(unit);
        view.setQuantity(quantity.toPlainString());
        view.setUnitPrice(price.toPlainString());
        view.setDiscountRate(discount.toPlainString());
        view.setTotalAmount(amount.toPlainString());
    }

    private String fingerprint(SalesDtos.CreateQuoteRequest request) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(request.getOpportunityId()).append('|')
                .append(request.getLegalEntityCode()).append('|')
                .append(request.getCurrencyCode());
        for (SalesDtos.Line line : request.getLines()) {
            appendFingerprintLine(canonical, line.getSkuId(), line.getQuantity(), line.getUnitPrice(),
                    line.getDiscountRate(), line.getProjectId(), line.getTaxConfigurationId());
        }
        return sha256(canonical.toString());
    }

    private String quoteFingerprint(SalQuote quote, Long tenantId) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(quote.getOpportunityId()).append('|')
                .append(quote.getLegalEntityCode()).append('|')
                .append(quote.getCurrencyCode());
        for (SalQuoteLine line : quoteLineMapper.selectList(
                new LambdaQueryWrapper<SalQuoteLine>()
                        .eq(SalQuoteLine::getTenantId, tenantId)
                        .eq(SalQuoteLine::getQuoteId, quote.getId())
                        .orderByAsc(SalQuoteLine::getLineNo))) {
            var configuration = taxes.snapshot(line.getTaxSnapshotJson());
            appendFingerprintLine(canonical, line.getSkuId(), line.getQuantity(), line.getUnitPrice(),
                    line.getDiscountRate(), line.getProjectId(),
                    configuration == null ? null : configuration.configuration().id());
        }
        return sha256(canonical.toString());
    }

    private void appendFingerprintLine(StringBuilder canonical, Long skuId, BigDecimal quantity,
                                       BigDecimal price, BigDecimal discount, Long projectId, Long taxConfigurationId) {
        BigDecimal normalizedDiscount = discount == null ? ZERO : discount;
        canonical.append("||").append(skuId).append('|')
                .append(quantity.stripTrailingZeros().toPlainString()).append('|')
                .append(price.stripTrailingZeros().toPlainString()).append('|')
                .append(normalizedDiscount.stripTrailingZeros().toPlainString()).append('|')
                .append(projectId);
        if (taxConfigurationId != null) {
            canonical.append("|tax:").append(taxConfigurationId);
        }
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("报价摘要失败", exception);
        }
    }

    private record PreparedLine(int lineNo, MasterInternalClient.SkuSummary sku, Long projectId,
                                BigDecimal quantity, BigDecimal price,
                                BigDecimal discount, BigDecimal amount, String taxSnapshot) {
    }
}
