package com.omni.manufacturing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.manufacturing.client.MasterInternalClient;
import com.omni.manufacturing.dto.ManufacturingDtos;
import com.omni.manufacturing.entity.ManufacturingBom;
import com.omni.manufacturing.entity.ManufacturingBomLine;
import com.omni.manufacturing.entity.ManufacturingRouting;
import com.omni.manufacturing.entity.ManufacturingRoutingOperation;
import com.omni.manufacturing.entity.ManufacturingWorkCenter;
import com.omni.manufacturing.mapper.ManufacturingBomLineMapper;
import com.omni.manufacturing.mapper.ManufacturingBomMapper;
import com.omni.manufacturing.mapper.ManufacturingRoutingMapper;
import com.omni.manufacturing.mapper.ManufacturingRoutingOperationMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkCenterMapper;
import com.omni.manufacturing.service.ManufacturingEngineeringService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 制造工程数据实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class ManufacturingEngineeringServiceImpl implements ManufacturingEngineeringService {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ManufacturingWorkCenterMapper workCenterMapper;
    private final ManufacturingBomMapper bomMapper;
    private final ManufacturingBomLineMapper lineMapper;
    private final ManufacturingRoutingMapper routingMapper;
    private final ManufacturingRoutingOperationMapper operationMapper;
    private final MasterInternalClient masterInternalClient;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingDtos.WorkCenterView createWorkCenter(
            ManufacturingDtos.WorkCenterCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkCenter existing = workCenterMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingWorkCenter>()
                        .eq(ManufacturingWorkCenter::getTenantId, tenantId)
                        .eq(ManufacturingWorkCenter::getLegalEntityCode,
                                request.getLegalEntityCode())
                        .eq(ManufacturingWorkCenter::getWorkCenterCode,
                                request.getWorkCenterCode())
                        .last("LIMIT 1"));
        if (existing != null) {
            return workCenterView(existing);
        }
        ManufacturingWorkCenter workCenter = new ManufacturingWorkCenter();
        workCenter.setTenantId(tenantId);
        workCenter.setLegalEntityCode(request.getLegalEntityCode());
        workCenter.setWorkCenterCode(request.getWorkCenterCode());
        workCenter.setWorkCenterName(request.getWorkCenterName());
        workCenter.setCapacityPerDay(request.getCapacityPerDay());
        workCenter.setStatus("ACTIVE");
        workCenter.setVersion(0);
        workCenter.setDeleted(0);
        workCenter.setCreateBy("manufacturing");
        workCenter.setUpdateBy("manufacturing");
        workCenterMapper.insert(workCenter);
        return workCenterView(workCenter);
    }

    /** {@inheritDoc} */
    @Override
    public List<ManufacturingDtos.WorkCenterView> workCenters() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return workCenterMapper.selectList(new LambdaQueryWrapper<ManufacturingWorkCenter>()
                        .eq(ManufacturingWorkCenter::getTenantId, tenantId)
                        .orderByAsc(ManufacturingWorkCenter::getWorkCenterCode))
                .stream().map(this::workCenterView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingDtos.BomView createBom(ManufacturingDtos.BomCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingBom existing = bomMapper.selectOne(new LambdaQueryWrapper<ManufacturingBom>()
                .eq(ManufacturingBom::getTenantId, tenantId)
                .eq(ManufacturingBom::getRequestId, request.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            return view(existing);
        }
        if (request.getEffectiveTo() != null
                && request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new BusinessException(409, "BOM 失效日期不能早于生效日期");
        }
        MasterInternalClient.SkuSummary product = sku(tenantId, request.getProductSkuId());
        if (!request.getUnit().equals(product.getBaseUnit())) {
            throw new BusinessException(409, "BOM 产出单位必须与 SKU 基本单位一致");
        }
        ManufacturingBom bom = new ManufacturingBom();
        bom.setTenantId(tenantId);
        bom.setLegalEntityCode(request.getLegalEntityCode());
        bom.setBomNo("BOM-" + tenantId + "-" + request.getProductSkuId()
                + "-V" + request.getVersionNo());
        bom.setProductSkuId(product.getId());
        bom.setProductSkuCode(product.getSkuCode());
        bom.setProductSkuName(product.getSkuName());
        bom.setVersionNo(request.getVersionNo());
        bom.setOutputQty(request.getOutputQty());
        bom.setUnit(request.getUnit());
        bom.setEffectiveFrom(request.getEffectiveFrom());
        bom.setEffectiveTo(request.getEffectiveTo());
        bom.setStatus("DRAFT");
        bom.setRequestId(request.getRequestId());
        bom.setVersion(0);
        bom.setDeleted(0);
        bom.setCreateBy("manufacturing");
        bom.setUpdateBy("manufacturing");
        try {
            bomMapper.insert(bom);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "同一 SKU 的 BOM 版本号已存在");
        }
        int lineNo = 1;
        for (ManufacturingDtos.BomLineInput input : request.getLines()) {
            MasterInternalClient.SkuSummary component = sku(tenantId, input.getComponentSkuId());
            if (!input.getUnit().equals(component.getBaseUnit())) {
                throw new BusinessException(409, "组成件单位必须与 SKU 基本单位一致");
            }
            ManufacturingBomLine line = new ManufacturingBomLine();
            line.setTenantId(tenantId);
            line.setBomId(bom.getId());
            line.setLineNo(lineNo++);
            line.setComponentSkuId(component.getId());
            line.setComponentSkuCode(component.getSkuCode());
            line.setComponentSkuName(component.getSkuName());
            line.setQuantity(input.getQuantity());
            line.setLossRate(input.getLossRate() == null ? BigDecimal.ZERO : input.getLossRate());
            line.setUnit(input.getUnit());
            line.setVersion(0);
            line.setDeleted(0);
            line.setCreateBy("manufacturing");
            line.setUpdateBy("manufacturing");
            lineMapper.insert(line);
        }
        if (request.getOperations() != null && !request.getOperations().isEmpty()) {
            ManufacturingRouting routing = new ManufacturingRouting();
            routing.setTenantId(tenantId);
            routing.setBomId(bom.getId());
            routing.setRoutingNo("RT-" + bom.getBomNo());
            routing.setStatus("DRAFT");
            routing.setVersion(0);
            routing.setDeleted(0);
            routing.setCreateBy("manufacturing");
            routing.setUpdateBy("manufacturing");
            routingMapper.insert(routing);
            for (ManufacturingDtos.OperationInput input : request.getOperations()) {
                requireWorkCenter(tenantId, input.getWorkCenterId());
                ManufacturingRoutingOperation operation = new ManufacturingRoutingOperation();
                operation.setTenantId(tenantId);
                operation.setRoutingId(routing.getId());
                operation.setOperationNo(input.getOperationNo());
                operation.setOperationName(input.getOperationName());
                operation.setWorkCenterId(input.getWorkCenterId());
                operation.setSetupMinutes(input.getSetupMinutes() == null
                        ? BigDecimal.ZERO : input.getSetupMinutes());
                operation.setRunMinutesPerUnit(input.getRunMinutesPerUnit() == null
                        ? BigDecimal.ZERO : input.getRunMinutesPerUnit());
                operation.setVersion(0);
                operation.setDeleted(0);
                operation.setCreateBy("manufacturing");
                operation.setUpdateBy("manufacturing");
                operationMapper.insert(operation);
            }
        }
        return view(bom);
    }

    /** {@inheritDoc} */
    @Override
    public ManufacturingDtos.BomView bom(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingBom bom = bomMapper.selectOne(new LambdaQueryWrapper<ManufacturingBom>()
                .eq(ManufacturingBom::getTenantId, tenantId)
                .eq(ManufacturingBom::getId, id)
                .last("LIMIT 1"));
        if (bom == null) {
            throw new BusinessException(404, "BOM 不存在");
        }
        return view(bom);
    }

    /** {@inheritDoc} */
    @Override
    public List<ManufacturingDtos.BomView> boms() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return bomMapper.selectList(new LambdaQueryWrapper<ManufacturingBom>()
                        .eq(ManufacturingBom::getTenantId, tenantId)
                        .orderByAsc(ManufacturingBom::getProductSkuId)
                        .orderByAsc(ManufacturingBom::getVersionNo))
                .stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingDtos.BomView publish(Long id, ManufacturingDtos.PublishRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingBom bom = bomMapper.selectOne(new LambdaQueryWrapper<ManufacturingBom>()
                .eq(ManufacturingBom::getTenantId, tenantId)
                .eq(ManufacturingBom::getId, id)
                .last("LIMIT 1"));
        if (bom == null) {
            throw new BusinessException(404, "BOM 不存在");
        }
        if ("PUBLISHED".equals(bom.getStatus())) {
            return view(bom);
        }
        List<ManufacturingBomLine> lines = lines(tenantId, bom.getId());
        if (lines.isEmpty()) {
            throw new BusinessException(409, "BOM 至少需要一个组成件");
        }
        for (ManufacturingBom published : bomMapper.selectList(
                new LambdaQueryWrapper<ManufacturingBom>()
                        .eq(ManufacturingBom::getTenantId, tenantId)
                        .eq(ManufacturingBom::getLegalEntityCode, bom.getLegalEntityCode())
                        .eq(ManufacturingBom::getProductSkuId, bom.getProductSkuId())
                        .eq(ManufacturingBom::getStatus, "PUBLISHED")
                        .ne(ManufacturingBom::getId, bom.getId()))) {
            if (overlaps(bom, published)) {
                throw new BusinessException(409, "同一产品存在生效期重叠的已发布 BOM");
            }
        }
        validateNoCycle(tenantId, bom, lines);
        bom.setStatus("PUBLISHED");
        bom.setPublishedTime(LocalDateTime.now());
        bom.setPublishedBy(ServiceIdentityContext.require().userId());
        int updated = bomMapper.update(null, new LambdaUpdateWrapper<ManufacturingBom>()
                .eq(ManufacturingBom::getTenantId, tenantId)
                .eq(ManufacturingBom::getId, bom.getId())
                .eq(ManufacturingBom::getStatus, "DRAFT")
                .set(ManufacturingBom::getStatus, "PUBLISHED")
                .set(ManufacturingBom::getPublishedTime, bom.getPublishedTime())
                .set(ManufacturingBom::getPublishedBy, bom.getPublishedBy())
                .setSql("version = version + 1"));
        if (updated == 0) {
            throw new BusinessException(409, "BOM 状态已被其他请求修改");
        }
        routingMapper.update(null, new LambdaUpdateWrapper<ManufacturingRouting>()
                .eq(ManufacturingRouting::getTenantId, tenantId)
                .eq(ManufacturingRouting::getBomId, bom.getId())
                .set(ManufacturingRouting::getStatus, "PUBLISHED")
                .setSql("version = version + 1"));
        return view(bom);
    }

    /** {@inheritDoc} */
    @Override
    public ManufacturingDtos.ExpansionView expand(
            Long productSkuId, LocalDate businessDate, BigDecimal quantity) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BigDecimal requested = quantity == null ? BigDecimal.ONE : quantity;
        if (requested.signum() <= 0) {
            throw new BusinessException(400, "展开数量必须大于零");
        }
        ManufacturingBom root = effectiveBom(tenantId, productSkuId, businessDate);
        if (root == null) {
            throw new BusinessException(404, "指定日期没有生效的 BOM");
        }
        List<ManufacturingDtos.ExpansionLine> result = new ArrayList<>();
        expandNode(tenantId, root, requested, businessDate, 1,
                String.valueOf(productSkuId), result, new HashSet<>());
        ManufacturingDtos.ExpansionView view = new ManufacturingDtos.ExpansionView();
        view.setProductSkuId(productSkuId);
        view.setBusinessDate(businessDate.toString());
        view.setRequestedQty(requested.setScale(6, RoundingMode.HALF_UP).toPlainString());
        view.setLines(result);
        return view;
    }

    private void expandNode(
            Long tenantId, ManufacturingBom bom, BigDecimal parentQty, LocalDate date,
            int level, String path, List<ManufacturingDtos.ExpansionLine> result,
            Set<Long> visiting) {
        if (!visiting.add(bom.getProductSkuId())) {
            throw new BusinessException(409, "BOM 存在循环引用");
        }
        BigDecimal factor = parentQty.divide(bom.getOutputQty(), 6, RoundingMode.HALF_UP);
        for (ManufacturingBomLine line : lines(tenantId, bom.getId())) {
            BigDecimal required = factor.multiply(line.getQuantity())
                    .multiply(BigDecimal.ONE.add(line.getLossRate()))
                    .setScale(6, RoundingMode.HALF_UP);
            ManufacturingDtos.ExpansionLine row = new ManufacturingDtos.ExpansionLine();
            row.setLevel(level);
            row.setPath(path + ">" + line.getComponentSkuId());
            row.setBomVersionId(bom.getId());
            row.setParentSkuId(bom.getProductSkuId());
            row.setSkuId(line.getComponentSkuId());
            row.setSkuCode(line.getComponentSkuCode());
            row.setSkuName(line.getComponentSkuName());
            row.setRequiredQty(required.toPlainString());
            row.setUnit(line.getUnit());
            row.setEffectiveFrom(bom.getEffectiveFrom().toString());
            row.setEffectiveTo(bom.getEffectiveTo() == null
                    ? null : bom.getEffectiveTo().toString());
            result.add(row);
            ManufacturingBom child = effectiveBom(tenantId, line.getComponentSkuId(), date);
            if (child != null) {
                expandNode(tenantId, child, required, date, level + 1,
                        row.getPath(), result, visiting);
            }
        }
        visiting.remove(bom.getProductSkuId());
    }

    private ManufacturingBom effectiveBom(Long tenantId, Long skuId, LocalDate date) {
        return bomMapper.selectOne(new LambdaQueryWrapper<ManufacturingBom>()
                .eq(ManufacturingBom::getTenantId, tenantId)
                .eq(ManufacturingBom::getProductSkuId, skuId)
                .eq(ManufacturingBom::getStatus, "PUBLISHED")
                .le(ManufacturingBom::getEffectiveFrom, date)
                .and(query -> query.isNull(ManufacturingBom::getEffectiveTo)
                        .or().ge(ManufacturingBom::getEffectiveTo, date))
                .orderByDesc(ManufacturingBom::getVersionNo)
                .last("LIMIT 1"));
    }

    private void validateNoCycle(
            Long tenantId, ManufacturingBom candidate, List<ManufacturingBomLine> lines) {
        Map<Long, List<ManufacturingBomLine>> graph = new LinkedHashMap<>();
        for (ManufacturingBom published : bomMapper.selectList(
                new LambdaQueryWrapper<ManufacturingBom>()
                        .eq(ManufacturingBom::getTenantId, tenantId)
                        .eq(ManufacturingBom::getStatus, "PUBLISHED"))) {
            graph.put(published.getProductSkuId(), new ArrayList<>(lines(tenantId, published.getId())));
        }
        graph.put(candidate.getProductSkuId(), lines);
        Set<Long> visited = new LinkedHashSet<>();
        Set<Long> stack = new LinkedHashSet<>();
        if (hasCycle(candidate.getProductSkuId(), candidate.getProductSkuId(),
                graph, visited, stack, true)) {
            throw new BusinessException(409, "BOM 存在循环引用");
        }
    }

    private boolean hasCycle(
            Long root, Long current, Map<Long, List<ManufacturingBomLine>> graph,
            Set<Long> visited, Set<Long> stack, boolean first) {
        if (!first && current.equals(root)) {
            return true;
        }
        if (!stack.add(current)) {
            return true;
        }
        for (ManufacturingBomLine line : graph.getOrDefault(current, List.of())) {
            if (hasCycle(root, line.getComponentSkuId(), graph, visited, stack, false)) {
                return true;
            }
        }
        stack.remove(current);
        visited.add(current);
        return false;
    }

    private boolean overlaps(ManufacturingBom left, ManufacturingBom right) {
        LocalDate leftEnd = left.getEffectiveTo() == null ? LocalDate.MAX : left.getEffectiveTo();
        LocalDate rightEnd = right.getEffectiveTo() == null ? LocalDate.MAX : right.getEffectiveTo();
        return !left.getEffectiveFrom().isAfter(rightEnd)
                && !right.getEffectiveFrom().isAfter(leftEnd);
    }

    private ManufacturingWorkCenter requireWorkCenter(Long tenantId, Long id) {
        ManufacturingWorkCenter center = workCenterMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingWorkCenter>()
                        .eq(ManufacturingWorkCenter::getTenantId, tenantId)
                        .eq(ManufacturingWorkCenter::getId, id)
                        .eq(ManufacturingWorkCenter::getStatus, "ACTIVE")
                        .last("LIMIT 1"));
        if (center == null) {
            throw new BusinessException(409, "工作中心不存在或未启用");
        }
        return center;
    }

    private MasterInternalClient.SkuSummary sku(Long tenantId, Long skuId) {
        R<MasterInternalClient.SkuSummary> response;
        try {
            response = masterInternalClient.sku(tenantId, tenantId, skuId);
        } catch (FeignException exception) {
            throw new BusinessException(503, "主数据服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "SKU 不存在或不可用: " + skuId);
        }
        return response.getData();
    }

    private List<ManufacturingBomLine> lines(Long tenantId, Long bomId) {
        return lineMapper.selectList(new LambdaQueryWrapper<ManufacturingBomLine>()
                .eq(ManufacturingBomLine::getTenantId, tenantId)
                .eq(ManufacturingBomLine::getBomId, bomId)
                .orderByAsc(ManufacturingBomLine::getLineNo));
    }

    private ManufacturingDtos.WorkCenterView workCenterView(ManufacturingWorkCenter center) {
        ManufacturingDtos.WorkCenterView view = new ManufacturingDtos.WorkCenterView();
        view.setId(center.getId());
        view.setLegalEntityCode(center.getLegalEntityCode());
        view.setWorkCenterCode(center.getWorkCenterCode());
        view.setWorkCenterName(center.getWorkCenterName());
        view.setCapacityPerDay(center.getCapacityPerDay().toPlainString());
        view.setStatus(center.getStatus());
        return view;
    }

    private ManufacturingDtos.BomView view(ManufacturingBom bom) {
        Long tenantId = bom.getTenantId();
        ManufacturingDtos.BomView view = new ManufacturingDtos.BomView();
        view.setId(bom.getId());
        view.setBomNo(bom.getBomNo());
        view.setLegalEntityCode(bom.getLegalEntityCode());
        view.setProductSkuId(bom.getProductSkuId());
        view.setProductSkuCode(bom.getProductSkuCode());
        view.setProductSkuName(bom.getProductSkuName());
        view.setVersionNo(bom.getVersionNo());
        view.setOutputQty(bom.getOutputQty().toPlainString());
        view.setUnit(bom.getUnit());
        view.setEffectiveFrom(bom.getEffectiveFrom().toString());
        view.setEffectiveTo(bom.getEffectiveTo() == null ? null : bom.getEffectiveTo().toString());
        view.setStatus(bom.getStatus());
        view.setPublishedTime(bom.getPublishedTime() == null ? null
                : bom.getPublishedTime().format(DATE_TIME));
        view.setLines(lines(tenantId, bom.getId()).stream().map(line -> {
            ManufacturingDtos.BomLineView row = new ManufacturingDtos.BomLineView();
            row.setLineNo(line.getLineNo());
            row.setComponentSkuId(line.getComponentSkuId());
            row.setComponentSkuCode(line.getComponentSkuCode());
            row.setComponentSkuName(line.getComponentSkuName());
            row.setQuantity(line.getQuantity().toPlainString());
            row.setLossRate(line.getLossRate().toPlainString());
            row.setUnit(line.getUnit());
            return row;
        }).toList());
        ManufacturingRouting routing = routingMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingRouting>()
                        .eq(ManufacturingRouting::getTenantId, tenantId)
                        .eq(ManufacturingRouting::getBomId, bom.getId())
                        .last("LIMIT 1"));
        view.setOperations(routing == null ? List.of()
                : operationMapper.selectList(new LambdaQueryWrapper<ManufacturingRoutingOperation>()
                                .eq(ManufacturingRoutingOperation::getTenantId, tenantId)
                                .eq(ManufacturingRoutingOperation::getRoutingId, routing.getId())
                                .orderByAsc(ManufacturingRoutingOperation::getOperationNo))
                        .stream().map(operation -> {
                            ManufacturingDtos.OperationView row = new ManufacturingDtos.OperationView();
                            row.setOperationNo(operation.getOperationNo());
                            row.setOperationName(operation.getOperationName());
                            row.setWorkCenterId(operation.getWorkCenterId());
                            row.setSetupMinutes(operation.getSetupMinutes().toPlainString());
                            row.setRunMinutesPerUnit(
                                    operation.getRunMinutesPerUnit().toPlainString());
                            return row;
                        }).toList());
        return view;
    }
}
