package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAgreement;
import com.omni.pricing.entity.PrcAgreementBasePrice;
import com.omni.pricing.entity.PrcAgreementDateRange;
import com.omni.pricing.entity.PrcAgreementDelete;
import com.omni.pricing.entity.PrcAgreementItem;
import com.omni.pricing.entity.PrcAgreementItemPrice;
import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRatePublishedGroup;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import com.omni.pricing.mapper.PrcAgreementBasePriceMapper;
import com.omni.pricing.mapper.PrcAgreementDateRangeMapper;
import com.omni.pricing.mapper.PrcAgreementDeleteMapper;
import com.omni.pricing.mapper.PrcAgreementItemMapper;
import com.omni.pricing.mapper.PrcAgreementItemPriceMapper;
import com.omni.pricing.mapper.PrcAgreementMapper;
import com.omni.pricing.mapper.PrcRatePublishedGroupMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.service.AreaPrecisionService;
import com.omni.pricing.service.PricingAgreementService;
import com.omni.pricing.service.PricingGroupService;
import com.omni.pricing.service.PricingSerialService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 运价协议全生命周期服务实现：草稿/复制、365 天与重叠校验、精度安全 Diff、草稿直删 vs 审批删除与 3 表发布读模型。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PricingAgreementServiceImpl implements PricingAgreementService {

    private static final long MAX_VALIDITY_DAYS = 365L;
    private static final String EXPIRED_PREFIX = "过期_";

    private final PrcAgreementMapper agreementMapper;
    private final PrcAgreementItemMapper itemMapper;
    private final PrcAgreementItemPriceMapper priceMapper;
    private final PrcAgreementDateRangeMapper dateRangeMapper;
    private final PrcAgreementBasePriceMapper basePriceMapper;
    private final PrcAgreementDeleteMapper deleteMapper;
    private final PrcRatePublishedGroupMapper publishedGroupMapper;
    private final PrcRatePublishedMapper publishedMapper;
    private final PrcRatePublishedPriceMapper publishedPriceMapper;
    private final PricingGroupService groupService;
    private final AreaPrecisionService areaPrecisionService;
    private final PricingSerialService serialService;
    private final PricingWorkflowCoordinator workflowCoordinator;

    /** 价格列统一排序规则：weightBreak 数值升序（null 置前，如 M/N），再按 breakCode 字典升序 */
    public static final Comparator<PrcAgreementItemPrice> PRICE_SORT_COMPARATOR = Comparator
            .comparing(PrcAgreementItemPrice::getWeightBreak, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(p -> p.getBreakCode() != null ? p.getBreakCode() : "");

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcAgreement> pageAgreements(int pageNum, int pageSize, String pricingMeth,
                                                   String salesPolicyCode, String status, String keyword) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcAgreement> wrapper = new LambdaQueryWrapper<PrcAgreement>()
                .orderByDesc(PrcAgreement::getId);
        if (StringUtils.hasText(pricingMeth)) {
            wrapper.eq(PrcAgreement::getPricingMeth, upper(pricingMeth));
        }
        if (StringUtils.hasText(salesPolicyCode)) {
            wrapper.eq(PrcAgreement::getSalesPolicyCode, upper(salesPolicyCode));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcAgreement::getStatus, upper(status));
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(PrcAgreement::getAgreementNo, kw).or().like(PrcAgreement::getAgreementName, kw));
        }
        Page<PrcAgreement> page = agreementMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    public PricingAgreementDtos.AgreementDetailVO getAgreementDetail(Long id) {
        PrcAgreement agreement = agreementMapper.selectById(id);
        if (agreement == null) {
            throw new BusinessException(404, "运价协议不存在: " + id);
        }
        return buildDetailVO(agreement);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingAgreementDtos.AgreementDetailVO saveDraft(Long id, PricingAgreementDtos.AgreementSaveRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        validateValidityWindow(request.getEffectiveDate(), request.getExpireDate());
        validateBasePrices(request.getBasePrices());

        String agreementNo = StringUtils.hasText(request.getAgreementNo())
                ? request.getAgreementNo().trim().toUpperCase(Locale.ROOT)
                : serialService.nextSerial("AGREEMENT");

        Long dup = agreementMapper.selectCount(new LambdaQueryWrapper<PrcAgreement>()
                .eq(PrcAgreement::getAgreementNo, agreementNo)
                .ne(id != null, PrcAgreement::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "运价协议编号已存在: " + agreementNo);
        }

        PrcAgreement entity;
        if (id != null) {
            entity = agreementMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "运价协议不存在");
            }
            if ("PUBLISHED".equalsIgnoreCase(entity.getStatus()) || "APPROVING".equalsIgnoreCase(entity.getStatus())) {
                throw new BusinessException(409, "审批中或已发布的运价协议禁止直接修改，请复制创建新版本草稿");
            }
        } else {
            entity = new PrcAgreement();
            entity.setTenantId(tenantId);
            entity.setStatus("DRAFT");
            entity.setVersionNo(1);
            entity.setApprovalAttempt(0);
        }

        entity.setAgreementNo(agreementNo);
        entity.setAgreementName(request.getAgreementName().trim());
        entity.setTemplateL2Id(request.getTemplateL2Id());
        entity.setPricingMeth(upper(request.getPricingMeth()));
        entity.setSalesPolicyCode(upper(request.getSalesPolicyCode()));
        entity.setDi(upper(request.getDi()));
        entity.setAgentSixCode(StringUtils.hasText(request.getAgentSixCode()) ? upper(request.getAgentSixCode()) : null);
        entity.setAgentGroupId(request.getAgentGroupId());
        entity.setVipCode(StringUtils.hasText(request.getVipCode()) ? upper(request.getVipCode()) : null);
        entity.setProductCode(StringUtils.hasText(request.getProductCode()) ? upper(request.getProductCode()) : null);
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode()) ? upper(request.getCurrencyCode()) : "CNY");
        entity.setAreaCode(StringUtils.hasText(request.getAreaCode()) ? upper(request.getAreaCode()) : "CN");
        entity.setEffectiveDate(request.getEffectiveDate());
        entity.setExpireDate(request.getExpireDate());
        entity.setParentAgreementId(request.getParentAgreementId());
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);
        if ("REJECTED".equalsIgnoreCase(entity.getStatus())) {
            entity.setStatus("DRAFT");
        }

        if (id != null) {
            agreementMapper.updateById(entity);
        } else {
            agreementMapper.insert(entity);
        }

        replaceChildren(tenantId, entity, request);
        return buildDetailVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingAgreementDtos.AgreementDetailVO copyAgreement(Long sourceId) {
        PricingAgreementDtos.AgreementDetailVO src = getAgreementDetail(sourceId);
        PricingAgreementDtos.AgreementSaveRequest req = new PricingAgreementDtos.AgreementSaveRequest();
        req.setAgreementNo(serialService.nextSerial("AGREEMENT"));
        req.setAgreementName(stripExpiredPrefix(src.agreementName()) + "_V" + (src.versionNo() + 1));
        req.setTemplateL2Id(src.templateL2Id());
        req.setPricingMeth(src.pricingMeth());
        req.setSalesPolicyCode(src.salesPolicyCode());
        req.setDi(src.di());
        req.setAgentSixCode(src.agentSixCode());
        req.setAgentGroupId(src.agentGroupId());
        req.setVipCode(src.vipCode());
        req.setProductCode(src.productCode());
        req.setCurrencyCode(src.currencyCode());
        req.setAreaCode(src.areaCode());
        req.setEffectiveDate(src.effectiveDate());
        req.setExpireDate(src.expireDate());
        req.setParentAgreementId(src.id());
        req.setRemark(src.remark());

        req.setItems(src.items().stream().map(it -> {
            PricingAgreementDtos.AgreementItemInput itemInput = new PricingAgreementDtos.AgreementItemInput();
            itemInput.setOrigin(it.origin());
            itemInput.setDest(it.dest());
            itemInput.setOriginGroupId(it.originGroupId());
            itemInput.setDestGroupId(it.destGroupId());
            itemInput.setTransAirports(it.transAirports());
            itemInput.setFlightNo(it.flightNo());
            itemInput.setCargoCode(it.cargoCode());
            itemInput.setSplCode(it.splCode());
            itemInput.setCargoGroupId(it.cargoGroupId());
            itemInput.setUldType(it.uldType());
            itemInput.setIsAllIn(it.isAllIn());
            itemInput.setExtraFlag(it.extraFlag());
            itemInput.setAllowedExtraCodes(it.allowedExtraCodes());
            itemInput.setOptimalFlag(it.optimalFlag());
            itemInput.setPmFlag(it.pmFlag());
            itemInput.setMinCharge(it.minCharge() != null ? new BigDecimal(it.minCharge()) : BigDecimal.ZERO);
            itemInput.setSortOrder(it.sortOrder());
            itemInput.setPrices(it.prices().stream().map(p -> {
                PricingAgreementDtos.AgreementPriceInput pi = new PricingAgreementDtos.AgreementPriceInput();
                pi.setBreakCode(p.breakCode());
                pi.setWeightBreak(p.weightBreak() != null ? new BigDecimal(p.weightBreak()) : null);
                pi.setDensityCode(p.densityCode());
                pi.setUldType(p.uldType());
                pi.setPriceType(p.priceType());
                pi.setUnitPrice(new BigDecimal(p.unitPrice()));
                pi.setSortOrder(p.sortOrder());
                return pi;
            }).toList());
            return itemInput;
        }).toList());

        req.setDateRanges(src.dateRanges().stream().map(dr -> {
            PricingAgreementDtos.AgreementDateRangeInput dri = new PricingAgreementDtos.AgreementDateRangeInput();
            dri.setStartDate(dr.startDate());
            dri.setEndDate(dr.endDate());
            dri.setDayOfWeek(dr.dayOfWeek());
            return dri;
        }).toList());

        req.setBasePrices(src.basePrices().stream().map(bp -> {
            PricingAgreementDtos.AgreementBasePriceInput bpi = new PricingAgreementDtos.AgreementBasePriceInput();
            bpi.setBaseAgreementNo(bp.baseAgreementNo());
            bpi.setSalesPolicyCodeList(bp.salesPolicyCodeList());
            bpi.setDiscountRate(new BigDecimal(bp.discountRate()));
            bpi.setAdjustAmount(new BigDecimal(bp.adjustAmount()));
            return bpi;
        }).toList());

        return saveDraft(null, req);
    }

    /** {@inheritDoc} */
    @Override
    public PricingAgreementDtos.OverlapCheckResult checkOverlaps(Long agreementId) {
        PrcAgreement target = agreementMapper.selectById(agreementId);
        if (target == null) {
            throw new BusinessException(404, "运价协议不存在: " + agreementId);
        }
        List<PrcAgreementItem> targetItems = itemMapper.selectList(
                new LambdaQueryWrapper<PrcAgreementItem>().eq(PrcAgreementItem::getAgreementId, agreementId));
        Set<String> targetRoutes = targetItems.stream()
                .map(i -> safeStr(i.getOrigin()) + "-" + safeStr(i.getDest()))
                .collect(Collectors.toSet());

        List<PrcAgreement> publishedList = agreementMapper.selectList(new LambdaQueryWrapper<PrcAgreement>()
                .eq(PrcAgreement::getStatus, "PUBLISHED")
                .eq(PrcAgreement::getSalesPolicyCode, target.getSalesPolicyCode())
                .eq(PrcAgreement::getDi, target.getDi())
                .eq(PrcAgreement::getPricingMeth, target.getPricingMeth())
                .ne(PrcAgreement::getId, agreementId)
                .le(PrcAgreement::getEffectiveDate, target.getExpireDate())
                .ge(PrcAgreement::getExpireDate, target.getEffectiveDate()));

        List<PricingAgreementDtos.OverlapConflictVO> conflicts = new ArrayList<>();
        for (PrcAgreement existing : publishedList) {
            if (!Objects.equals(safeStr(existing.getAgentSixCode()), safeStr(target.getAgentSixCode()))) {
                continue;
            }
            if (!Objects.equals(safeStr(existing.getProductCode()), safeStr(target.getProductCode()))) {
                continue;
            }
            List<PrcAgreementItem> existingItems = itemMapper.selectList(
                    new LambdaQueryWrapper<PrcAgreementItem>().eq(PrcAgreementItem::getAgreementId, existing.getId()));
            boolean routeOverlaps = existingItems.stream()
                    .map(i -> safeStr(i.getOrigin()) + "-" + safeStr(i.getDest()))
                    .anyMatch(targetRoutes::contains);
            if (!routeOverlaps && !targetRoutes.isEmpty()) {
                continue;
            }
            String normalizedName = stripExpiredPrefix(existing.getAgreementName());
            LocalDate suggestedTruncate = target.getEffectiveDate().minusDays(1);
            String reason = String.format("同政策(%s)/计价方式(%s)/代理(%s) 有效期 [%s ~ %s] 重叠",
                    existing.getSalesPolicyCode(), existing.getPricingMeth(),
                    safeStr(existing.getAgentSixCode()).isEmpty() ? "PUBLIC" : existing.getAgentSixCode(),
                    existing.getEffectiveDate(), existing.getExpireDate());
            conflicts.add(new PricingAgreementDtos.OverlapConflictVO(
                    existing.getId(), existing.getAgreementNo(), normalizedName,
                    existing.getEffectiveDate(), existing.getExpireDate(), suggestedTruncate, reason));
        }
        return new PricingAgreementDtos.OverlapCheckResult(!conflicts.isEmpty(), conflicts);
    }

    /** {@inheritDoc} */
    @Override
    public PricingAgreementDtos.AgreementDiffResult diffAgreements(Long baseAgreementId, Long targetAgreementId) {
        PricingAgreementDtos.AgreementDetailVO base = getAgreementDetail(baseAgreementId);
        PricingAgreementDtos.AgreementDetailVO target = getAgreementDetail(targetAgreementId);
        PricingMasterDataDtos.PrecisionRule rule = areaPrecisionService.resolvePrecision(
                target.areaCode(), target.currencyCode(), "PRICE");
        int scale = rule.decimalScale();

        Map<String, DiffCellSnapshot> baseMap = flattenCells(base);
        Map<String, DiffCellSnapshot> targetMap = flattenCells(target);
        Set<String> allKeys = new LinkedHashSet<>();
        allKeys.addAll(baseMap.keySet());
        allKeys.addAll(targetMap.keySet());

        List<PricingAgreementDtos.PriceCellDiffVO> diffs = new ArrayList<>();
        int added = 0;
        int removed = 0;
        int changed = 0;

        for (String key : allKeys) {
            DiffCellSnapshot oldCell = baseMap.get(key);
            DiffCellSnapshot newCell = targetMap.get(key);
            if (oldCell == null && newCell != null) {
                added++;
                String formattedNew = formatExact(newCell.price, scale);
                diffs.add(new PricingAgreementDtos.PriceCellDiffVO(
                        newCell.routeKey, newCell.breakCode, newCell.densityCode, newCell.uldType,
                        newCell.priceType, "ADDED", null, formattedNew, "+" + formattedNew, null));
            } else if (oldCell != null && newCell == null) {
                removed++;
                String formattedOld = formatExact(oldCell.price, scale);
                diffs.add(new PricingAgreementDtos.PriceCellDiffVO(
                        oldCell.routeKey, oldCell.breakCode, oldCell.densityCode, oldCell.uldType,
                        oldCell.priceType, "REMOVED", formattedOld, null, "-" + formattedOld, null));
            } else if (oldCell != null && newCell != null) {
                BigDecimal oldRounded = oldCell.price.setScale(scale, RoundingMode.HALF_UP);
                BigDecimal newRounded = newCell.price.setScale(scale, RoundingMode.HALF_UP);
                BigDecimal delta = newRounded.subtract(oldRounded).setScale(scale, RoundingMode.HALF_UP);
                int cmp = delta.compareTo(BigDecimal.ZERO);
                String diffType = cmp == 0 ? "UNCHANGED" : (cmp > 0 ? "INCREASED" : "DECREASED");
                if (cmp != 0) {
                    changed++;
                }
                String pct = null;
                if (oldRounded.compareTo(BigDecimal.ZERO) > 0) {
                    pct = delta.multiply(new BigDecimal("100"))
                            .divide(oldRounded, 2, RoundingMode.HALF_UP).toPlainString() + "%";
                }
                String deltaStr = cmp > 0 ? "+" + delta.toPlainString() : delta.toPlainString();
                diffs.add(new PricingAgreementDtos.PriceCellDiffVO(
                        newCell.routeKey, newCell.breakCode, newCell.densityCode, newCell.uldType,
                        newCell.priceType, diffType, oldRounded.toPlainString(), newRounded.toPlainString(),
                        deltaStr, pct));
            }
        }
        return new PricingAgreementDtos.AgreementDiffResult(
                base.id(), base.agreementNo(), target.id(), target.agreementNo(),
                target.currencyCode(), scale, added, removed, changed, diffs);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDraftDirectly(Long id) {
        PrcAgreement agreement = agreementMapper.selectById(id);
        if (agreement == null) {
            throw new BusinessException(404, "运价协议不存在");
        }
        if (agreement.getPublishTime() != null || "PUBLISHED".equalsIgnoreCase(agreement.getStatus())) {
            throw new BusinessException(409, "已发布运价协议禁止直接删除，请提交删除审批流");
        }
        if ("APPROVING".equalsIgnoreCase(agreement.getStatus())) {
            throw new BusinessException(409, "审批中的运价协议禁止直接删除");
        }
        deleteChildren(id);
        agreementMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingAgreementDtos.AgreementDetailVO submitForApproval(Long id) {
        PrcAgreement agreement = agreementMapper.selectById(id);
        if (agreement == null) {
            throw new BusinessException(404, "运价协议不存在");
        }
        if (!"DRAFT".equalsIgnoreCase(agreement.getStatus()) && !"REJECTED".equalsIgnoreCase(agreement.getStatus())) {
            throw new BusinessException(409, "仅草稿或驳回状态的协议允许提审，当前状态: " + agreement.getStatus());
        }
        List<PrcAgreementItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<PrcAgreementItem>().eq(PrcAgreementItem::getAgreementId, id));
        if (items.isEmpty()) {
            throw new BusinessException(400, "协议至少需要包含一条航线与运价明细后才可提审");
        }
        PrcAgreement updated = workflowCoordinator.startAgreementPublishWorkflow(agreement);
        return buildDetailVO(updated);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingAgreementDtos.AgreementDeleteVO submitDeleteApproval(Long id, String reason) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        PrcAgreement agreement = agreementMapper.selectById(id);
        if (agreement == null) {
            throw new BusinessException(404, "运价协议不存在");
        }
        if (!"PUBLISHED".equalsIgnoreCase(agreement.getStatus()) && agreement.getPublishTime() == null) {
            throw new BusinessException(409, "未发布草稿请直接删除，无需发起删除审批流");
        }
        Long pending = deleteMapper.selectCount(new LambdaQueryWrapper<PrcAgreementDelete>()
                .eq(PrcAgreementDelete::getAgreementId, id)
                .eq(PrcAgreementDelete::getStatus, "APPROVING"));
        if (pending != null && pending > 0) {
            throw new BusinessException(409, "该协议已有进行中的删除审批单，请勿重复提交");
        }

        PrcAgreementDelete deleteReq = new PrcAgreementDelete();
        deleteReq.setTenantId(tenantId);
        deleteReq.setDeleteNo("DEL-" + agreement.getAgreementNo() + "-" + System.currentTimeMillis() % 10000);
        deleteReq.setAgreementId(agreement.getId());
        deleteReq.setAgreementNo(agreement.getAgreementNo());
        deleteReq.setReason(reason.trim());
        deleteReq.setStatus("APPROVING");
        deleteReq.setApprovalAttempt(1);
        deleteMapper.insert(deleteReq);

        PrcAgreementDelete started = workflowCoordinator.startAgreementDeleteWorkflow(deleteReq);
        return toDeleteVO(started);
    }

    /** {@inheritDoc} */
    @Override
    public List<PricingAgreementDtos.AgreementDeleteVO> listDeleteRequests(Long agreementId) {
        LambdaQueryWrapper<PrcAgreementDelete> wrapper = new LambdaQueryWrapper<PrcAgreementDelete>()
                .orderByDesc(PrcAgreementDelete::getId);
        if (agreementId != null) {
            wrapper.eq(PrcAgreementDelete::getAgreementId, agreementId);
        }
        return deleteMapper.selectList(wrapper).stream().map(this::toDeleteVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingAgreementDtos.PublishedSummaryVO handlePublishWorkflowCompleted(Long agreementId, String result,
                                                                                  boolean autoTruncate) {
        PrcAgreement agreement = agreementMapper.selectById(agreementId);
        if (agreement == null) {
            throw new BusinessException(404, "运价协议不存在: " + agreementId);
        }
        if (!"APPROVED".equalsIgnoreCase(result)) {
            if (agreement.getPublishTime() == null) {
                agreement.setStatus("REJECTED");
                agreementMapper.updateById(agreement);
            }
            return new PricingAgreementDtos.PublishedSummaryVO(agreement.getId(), agreement.getAgreementNo(),
                    null, 0, 0, agreement.getPublishTime());
        }

        // 幂等守卫：以 publishTime != null 判重，彻底防止工作流先置 END 导致重放重复发布
        if (agreement.getPublishTime() != null && "PUBLISHED".equalsIgnoreCase(agreement.getStatus())) {
            log.info("运价协议已发布，按 publishTime 幂等跳过: agreementId={}, publishTime={}",
                    agreementId, agreement.getPublishTime());
            PrcRatePublishedGroup existingGroup = publishedGroupMapper.selectOne(
                    new LambdaQueryWrapper<PrcRatePublishedGroup>()
                            .eq(PrcRatePublishedGroup::getAgreementId, agreementId)
                            .eq(PrcRatePublishedGroup::getStatus, "ACTIVE")
                            .last("LIMIT 1"));
            return new PricingAgreementDtos.PublishedSummaryVO(
                    agreement.getId(), agreement.getAgreementNo(),
                    existingGroup != null ? existingGroup.getId() : null,
                    0, 0, agreement.getPublishTime());
        }

        if (autoTruncate) {
            truncateOverlappingAgreements(agreement);
        }

        LocalDateTime now = LocalDateTime.now();
        agreement.setStatus("PUBLISHED");
        agreement.setPublishTime(now);
        agreementMapper.updateById(agreement);

        // 清理旧读模型，原子重建 3 表读模型
        deactivatePublishedModel(agreement.getId());

        PrcRatePublishedGroup pubGroup = new PrcRatePublishedGroup();
        pubGroup.setTenantId(agreement.getTenantId());
        pubGroup.setAgreementId(agreement.getId());
        pubGroup.setAgreementNo(agreement.getAgreementNo());
        pubGroup.setVersionNo(agreement.getVersionNo());
        pubGroup.setPricingMeth(agreement.getPricingMeth());
        pubGroup.setSalesPolicyCode(agreement.getSalesPolicyCode());
        pubGroup.setDi(agreement.getDi());
        pubGroup.setAgentSixCode(agreement.getAgentSixCode());
        pubGroup.setVipCode(agreement.getVipCode());
        pubGroup.setProductCode(agreement.getProductCode());
        pubGroup.setCurrencyCode(agreement.getCurrencyCode());
        pubGroup.setAreaCode(agreement.getAreaCode());
        pubGroup.setEffectiveDate(agreement.getEffectiveDate());
        pubGroup.setExpireDate(agreement.getExpireDate());
        pubGroup.setPublishTime(now);
        pubGroup.setStatus("ACTIVE");
        publishedGroupMapper.insert(pubGroup);

        List<PrcAgreementItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<PrcAgreementItem>()
                        .eq(PrcAgreementItem::getAgreementId, agreement.getId())
                        .orderByAsc(PrcAgreementItem::getSortOrder, PrcAgreementItem::getId));
        Map<Long, List<PrcAgreementItemPrice>> pricesByItem = priceMapper.selectList(
                        new LambdaQueryWrapper<PrcAgreementItemPrice>()
                                .eq(PrcAgreementItemPrice::getAgreementId, agreement.getId()))
                .stream().collect(Collectors.groupingBy(PrcAgreementItemPrice::getItemId));

        List<String> agents = resolveGroupOrScalar(agreement.getAgentGroupId(), agreement.getAgentSixCode(), true);
        Set<Long> referencedGroups = new LinkedHashSet<>();
        if (agreement.getAgentGroupId() != null) {
            referencedGroups.add(agreement.getAgentGroupId());
        }

        int totalPublishedRows = 0;
        int totalPublishedPrices = 0;

        for (PrcAgreementItem item : items) {
            if (item.getOriginGroupId() != null) {
                referencedGroups.add(item.getOriginGroupId());
            }
            if (item.getDestGroupId() != null) {
                referencedGroups.add(item.getDestGroupId());
            }
            if (item.getCargoGroupId() != null) {
                referencedGroups.add(item.getCargoGroupId());
            }
            List<String> origins = resolveGroupOrScalar(item.getOriginGroupId(), item.getOrigin(), false);
            List<String> dests = resolveGroupOrScalar(item.getDestGroupId(), item.getDest(), false);
            List<String> spls = resolveGroupOrScalar(item.getCargoGroupId(), item.getSplCode(), true);

            List<PrcAgreementItemPrice> sortedPrices = pricesByItem.getOrDefault(item.getId(), List.of())
                    .stream().sorted(PRICE_SORT_COMPARATOR).toList();

            for (String origin : origins) {
                for (String dest : dests) {
                    for (String agent : agents) {
                        for (String spl : spls) {
                            PrcRatePublished pubRow = new PrcRatePublished();
                            pubRow.setTenantId(agreement.getTenantId());
                            pubRow.setPublishedGroupId(pubGroup.getId());
                            pubRow.setAgreementId(agreement.getId());
                            pubRow.setAgreementItemId(item.getId());
                            pubRow.setAgreementNo(agreement.getAgreementNo());
                            pubRow.setPricingMeth(agreement.getPricingMeth());
                            pubRow.setSalesPolicyCode(agreement.getSalesPolicyCode());
                            pubRow.setDi(agreement.getDi());
                            pubRow.setOrigin(origin);
                            pubRow.setDest(dest);
                            pubRow.setTransAirports(item.getTransAirports());
                            pubRow.setAgentSixCode(agent);
                            pubRow.setVipCode(agreement.getVipCode());
                            pubRow.setProductCode(agreement.getProductCode());
                            pubRow.setFlightNo(item.getFlightNo());
                            pubRow.setCargoCode(item.getCargoCode());
                            pubRow.setSplCode(spl);
                            pubRow.setUldType(item.getUldType());
                            pubRow.setIsAllIn(item.getIsAllIn());
                            pubRow.setExtraFlag(item.getExtraFlag());
                            pubRow.setAllowedExtraCodes(item.getAllowedExtraCodes());
                            pubRow.setOptimalFlag(item.getOptimalFlag());
                            pubRow.setPmFlag(item.getPmFlag());
                            pubRow.setMinCharge(item.getMinCharge());
                            pubRow.setCurrencyCode(agreement.getCurrencyCode());
                            pubRow.setAreaCode(agreement.getAreaCode());
                            pubRow.setEffectiveDate(agreement.getEffectiveDate());
                            pubRow.setExpireDate(agreement.getExpireDate());
                            pubRow.setPublishTime(now);
                            pubRow.setStatus("ACTIVE");
                            publishedMapper.insert(pubRow);
                            totalPublishedRows++;

                            int order = 1;
                            for (PrcAgreementItemPrice p : sortedPrices) {
                                PrcRatePublishedPrice pubPrice = new PrcRatePublishedPrice();
                                pubPrice.setTenantId(agreement.getTenantId());
                                pubPrice.setPublishedId(pubRow.getId());
                                pubPrice.setAgreementId(agreement.getId());
                                pubPrice.setBreakCode(p.getBreakCode());
                                pubPrice.setWeightBreak(p.getWeightBreak());
                                pubPrice.setDensityCode(p.getDensityCode());
                                pubPrice.setUldType(p.getUldType());
                                pubPrice.setPriceType(p.getPriceType());
                                pubPrice.setUnitPrice(p.getUnitPrice());
                                pubPrice.setSortOrder(order++);
                                publishedPriceMapper.insert(pubPrice);
                                totalPublishedPrices++;
                            }
                        }
                    }
                }
            }
        }

        // 给引用的分组加引用计数锁
        for (Long gid : referencedGroups) {
            groupService.adjustReferenceCount(gid, 1);
        }

        return new PricingAgreementDtos.PublishedSummaryVO(
                agreement.getId(), agreement.getAgreementNo(), pubGroup.getId(),
                totalPublishedRows, totalPublishedPrices, now);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleDeleteWorkflowCompleted(Long deleteId, String result) {
        PrcAgreementDelete delReq = deleteMapper.selectById(deleteId);
        if (delReq == null) {
            throw new BusinessException(404, "协议删除审批单不存在: " + deleteId);
        }
        if ("APPROVED".equalsIgnoreCase(delReq.getStatus())) {
            return;
        }
        if (!"APPROVED".equalsIgnoreCase(result)) {
            delReq.setStatus("REJECTED");
            deleteMapper.updateById(delReq);
            return;
        }
        delReq.setStatus("APPROVED");
        deleteMapper.updateById(delReq);

        PrcAgreement agreement = agreementMapper.selectById(delReq.getAgreementId());
        if (agreement != null && !"DELETED".equalsIgnoreCase(agreement.getStatus())) {
            Set<Long> referencedGroups = collectReferencedGroups(agreement);
            agreement.setStatus("DELETED");
            agreementMapper.updateById(agreement);
            deactivatePublishedModel(agreement.getId());
            for (Long gid : referencedGroups) {
                groupService.adjustReferenceCount(gid, -1);
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcRatePublished> listPublishedRows(Long agreementId) {
        LambdaQueryWrapper<PrcRatePublished> wrapper = new LambdaQueryWrapper<PrcRatePublished>()
                .eq(PrcRatePublished::getStatus, "ACTIVE")
                .orderByAsc(PrcRatePublished::getOrigin, PrcRatePublished::getDest, PrcRatePublished::getId);
        if (agreementId != null) {
            wrapper.eq(PrcRatePublished::getAgreementId, agreementId);
        }
        return publishedMapper.selectList(wrapper);
    }

    private void truncateOverlappingAgreements(PrcAgreement newAgreement) {
        PricingAgreementDtos.OverlapCheckResult overlap = checkOverlaps(newAgreement.getId());
        if (!overlap.hasConflict()) {
            return;
        }
        for (PricingAgreementDtos.OverlapConflictVO conflict : overlap.conflicts()) {
            PrcAgreement old = agreementMapper.selectById(conflict.conflictAgreementId());
            if (old == null) {
                continue;
            }
            LocalDate truncatedEnd = conflict.suggestedTruncatedExpireDate();
            if (truncatedEnd.isBefore(old.getEffectiveDate())) {
                old.setStatus("EXPIRED");
                deactivatePublishedModel(old.getId());
            } else {
                old.setExpireDate(truncatedEnd);
                List<PrcRatePublished> pubRows = publishedMapper.selectList(
                        new LambdaQueryWrapper<PrcRatePublished>()
                                .eq(PrcRatePublished::getAgreementId, old.getId())
                                .eq(PrcRatePublished::getStatus, "ACTIVE"));
                for (PrcRatePublished row : pubRows) {
                    row.setExpireDate(truncatedEnd);
                    publishedMapper.updateById(row);
                }
            }
            agreementMapper.updateById(old);
        }
    }

    private void deactivatePublishedModel(Long agreementId) {
        publishedPriceMapper.delete(new LambdaQueryWrapper<PrcRatePublishedPrice>()
                .eq(PrcRatePublishedPrice::getAgreementId, agreementId));
        publishedMapper.delete(new LambdaQueryWrapper<PrcRatePublished>()
                .eq(PrcRatePublished::getAgreementId, agreementId));
        publishedGroupMapper.delete(new LambdaQueryWrapper<PrcRatePublishedGroup>()
                .eq(PrcRatePublishedGroup::getAgreementId, agreementId));
    }

    private Set<Long> collectReferencedGroups(PrcAgreement agreement) {
        Set<Long> set = new LinkedHashSet<>();
        if (agreement.getAgentGroupId() != null) {
            set.add(agreement.getAgentGroupId());
        }
        List<PrcAgreementItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<PrcAgreementItem>().eq(PrcAgreementItem::getAgreementId, agreement.getId()));
        for (PrcAgreementItem item : items) {
            if (item.getOriginGroupId() != null) {
                set.add(item.getOriginGroupId());
            }
            if (item.getDestGroupId() != null) {
                set.add(item.getDestGroupId());
            }
            if (item.getCargoGroupId() != null) {
                set.add(item.getCargoGroupId());
            }
        }
        return set;
    }

    private List<String> resolveGroupOrScalar(Long groupId, String scalarValue, boolean allowNullElement) {
        if (groupId != null) {
            PricingMasterDataDtos.GroupDetailVO detail = groupService.getGroupDetail(groupId);
            if (detail != null && detail.members() != null && !detail.members().isEmpty()) {
                List<String> codes = detail.members().stream()
                        .filter(m -> !"EXCLUDE".equalsIgnoreCase(m.memberMode()))
                        .map(m -> upper(m.memberCode()))
                        .toList();
                if (!codes.isEmpty()) {
                    return codes;
                }
            }
        }
        if (StringUtils.hasText(scalarValue)) {
            return List.of(upper(scalarValue));
        }
        if (allowNullElement) {
            List<String> list = new ArrayList<>();
            list.add(null);
            return list;
        }
        return List.of("ALL");
    }

    private void validateValidityWindow(LocalDate effectiveDate, LocalDate expireDate) {
        if (expireDate.isBefore(effectiveDate)) {
            throw new BusinessException(400, "协议失效日期不能早于生效日期");
        }
        long days = ChronoUnit.DAYS.between(effectiveDate, expireDate);
        if (days > MAX_VALIDITY_DAYS) {
            throw new BusinessException(400, "协议有效期跨度不能超过 365 天（当前 " + days + " 天）");
        }
    }

    private void validateBasePrices(List<PricingAgreementDtos.AgreementBasePriceInput> basePrices) {
        if (basePrices == null || basePrices.isEmpty()) {
            return;
        }
        for (PricingAgreementDtos.AgreementBasePriceInput bp : basePrices) {
            if (!StringUtils.hasText(bp.getSalesPolicyCodeList())) {
                throw new BusinessException(400, "基准价联动配置必须填写 salesPolicyCodeList（适用销售政策列表）");
            }
        }
    }

    private void replaceChildren(Long tenantId, PrcAgreement agreement, PricingAgreementDtos.AgreementSaveRequest request) {
        deleteChildren(agreement.getId());

        if (request.getItems() != null) {
            int itemOrder = 1;
            for (PricingAgreementDtos.AgreementItemInput itemIn : request.getItems()) {
                PrcAgreementItem item = new PrcAgreementItem();
                item.setTenantId(tenantId);
                item.setAgreementId(agreement.getId());
                item.setOrigin(StringUtils.hasText(itemIn.getOrigin()) ? upper(itemIn.getOrigin()) : null);
                item.setDest(StringUtils.hasText(itemIn.getDest()) ? upper(itemIn.getDest()) : null);
                item.setOriginGroupId(itemIn.getOriginGroupId());
                item.setDestGroupId(itemIn.getDestGroupId());
                item.setTransAirports(StringUtils.hasText(itemIn.getTransAirports()) ? upper(itemIn.getTransAirports()) : null);
                item.setFlightNo(StringUtils.hasText(itemIn.getFlightNo()) ? upper(itemIn.getFlightNo()) : null);
                item.setCargoCode(StringUtils.hasText(itemIn.getCargoCode()) ? upper(itemIn.getCargoCode()) : null);
                item.setSplCode(StringUtils.hasText(itemIn.getSplCode()) ? upper(itemIn.getSplCode()) : null);
                item.setCargoGroupId(itemIn.getCargoGroupId());
                item.setUldType(StringUtils.hasText(itemIn.getUldType()) ? upper(itemIn.getUldType()) : null);
                item.setIsAllIn(itemIn.getIsAllIn() != null ? itemIn.getIsAllIn() : 0);
                item.setExtraFlag(itemIn.getExtraFlag() != null ? itemIn.getExtraFlag() : 1);
                item.setAllowedExtraCodes(StringUtils.hasText(itemIn.getAllowedExtraCodes()) ? upper(itemIn.getAllowedExtraCodes()) : null);
                item.setOptimalFlag(itemIn.getOptimalFlag() != null ? itemIn.getOptimalFlag() : 0);
                item.setPmFlag(itemIn.getPmFlag() != null ? itemIn.getPmFlag() : 0);
                item.setMinCharge(itemIn.getMinCharge() != null
                        ? itemIn.getMinCharge().setScale(4, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP));
                item.setSortOrder(itemIn.getSortOrder() != null ? itemIn.getSortOrder() : itemOrder);
                itemMapper.insert(item);
                itemOrder++;

                if (itemIn.getPrices() != null) {
                    int priceOrder = 1;
                    for (PricingAgreementDtos.AgreementPriceInput pIn : itemIn.getPrices()) {
                        PrcAgreementItemPrice price = new PrcAgreementItemPrice();
                        price.setTenantId(tenantId);
                        price.setAgreementId(agreement.getId());
                        price.setItemId(item.getId());
                        price.setBreakCode(upper(pIn.getBreakCode()));
                        price.setWeightBreak(pIn.getWeightBreak() != null ? pIn.getWeightBreak().setScale(3, RoundingMode.HALF_UP) : null);
                        price.setDensityCode(StringUtils.hasText(pIn.getDensityCode()) ? pIn.getDensityCode().trim() : null);
                        price.setUldType(StringUtils.hasText(pIn.getUldType()) ? upper(pIn.getUldType()) : null);
                        price.setPriceType(StringUtils.hasText(pIn.getPriceType()) ? upper(pIn.getPriceType()) : "UNIT");
                        price.setUnitPrice(pIn.getUnitPrice().setScale(4, RoundingMode.HALF_UP));
                        price.setSortOrder(pIn.getSortOrder() != null ? pIn.getSortOrder() : priceOrder);
                        priceMapper.insert(price);
                        priceOrder++;
                    }
                }
            }
        }

        if (request.getDateRanges() != null) {
            for (PricingAgreementDtos.AgreementDateRangeInput dr : request.getDateRanges()) {
                PrcAgreementDateRange range = new PrcAgreementDateRange();
                range.setTenantId(tenantId);
                range.setAgreementId(agreement.getId());
                range.setStartDate(dr.getStartDate());
                range.setEndDate(dr.getEndDate());
                range.setDayOfWeek(StringUtils.hasText(dr.getDayOfWeek()) ? dr.getDayOfWeek().trim() : "1234567");
                dateRangeMapper.insert(range);
            }
        }

        if (request.getBasePrices() != null) {
            for (PricingAgreementDtos.AgreementBasePriceInput bp : request.getBasePrices()) {
                PrcAgreementBasePrice entity = new PrcAgreementBasePrice();
                entity.setTenantId(tenantId);
                entity.setAgreementId(agreement.getId());
                entity.setBaseAgreementNo(upper(bp.getBaseAgreementNo()));
                entity.setSalesPolicyCodeList(upper(bp.getSalesPolicyCodeList()));
                entity.setDiscountRate((bp.getDiscountRate() != null ? bp.getDiscountRate() : BigDecimal.ONE).setScale(4, RoundingMode.HALF_UP));
                entity.setAdjustAmount((bp.getAdjustAmount() != null ? bp.getAdjustAmount() : BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP));
                basePriceMapper.insert(entity);
            }
        }
    }

    private void deleteChildren(Long agreementId) {
        priceMapper.delete(new LambdaQueryWrapper<PrcAgreementItemPrice>().eq(PrcAgreementItemPrice::getAgreementId, agreementId));
        itemMapper.delete(new LambdaQueryWrapper<PrcAgreementItem>().eq(PrcAgreementItem::getAgreementId, agreementId));
        dateRangeMapper.delete(new LambdaQueryWrapper<PrcAgreementDateRange>().eq(PrcAgreementDateRange::getAgreementId, agreementId));
        basePriceMapper.delete(new LambdaQueryWrapper<PrcAgreementBasePrice>().eq(PrcAgreementBasePrice::getAgreementId, agreementId));
    }

    private PricingAgreementDtos.AgreementDetailVO buildDetailVO(PrcAgreement a) {
        List<PrcAgreementItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<PrcAgreementItem>()
                        .eq(PrcAgreementItem::getAgreementId, a.getId())
                        .orderByAsc(PrcAgreementItem::getSortOrder, PrcAgreementItem::getId));
        Map<Long, List<PrcAgreementItemPrice>> priceMap = priceMapper.selectList(
                        new LambdaQueryWrapper<PrcAgreementItemPrice>()
                                .eq(PrcAgreementItemPrice::getAgreementId, a.getId()))
                .stream().collect(Collectors.groupingBy(PrcAgreementItemPrice::getItemId));

        List<PricingAgreementDtos.AgreementItemVO> itemVos = items.stream()
                .map(it -> {
                    List<PricingAgreementDtos.AgreementPriceVO> sortedPrices = priceMap.getOrDefault(it.getId(), List.of())
                            .stream()
                            .sorted(PRICE_SORT_COMPARATOR)
                            .map(p -> new PricingAgreementDtos.AgreementPriceVO(
                                    p.getId(), p.getBreakCode(),
                                    p.getWeightBreak() != null ? p.getWeightBreak().toPlainString() : null,
                                    p.getDensityCode(), p.getUldType(), p.getPriceType(),
                                    p.getUnitPrice().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                                    p.getSortOrder()))
                            .toList();
                    return new PricingAgreementDtos.AgreementItemVO(
                            it.getId(), it.getOrigin(), it.getDest(), it.getOriginGroupId(), it.getDestGroupId(),
                            it.getTransAirports(), it.getFlightNo(), it.getCargoCode(), it.getSplCode(),
                            it.getCargoGroupId(), it.getUldType(), it.getIsAllIn(), it.getExtraFlag(),
                            it.getAllowedExtraCodes(), it.getOptimalFlag(), it.getPmFlag(),
                            it.getMinCharge() != null ? it.getMinCharge().setScale(4, RoundingMode.HALF_UP).toPlainString() : "0.0000",
                            it.getSortOrder(), sortedPrices);
                }).toList();

        List<PricingAgreementDtos.AgreementDateRangeVO> ranges = dateRangeMapper.selectList(
                        new LambdaQueryWrapper<PrcAgreementDateRange>().eq(PrcAgreementDateRange::getAgreementId, a.getId()))
                .stream()
                .map(r -> new PricingAgreementDtos.AgreementDateRangeVO(r.getId(), r.getStartDate(), r.getEndDate(), r.getDayOfWeek()))
                .toList();

        List<PricingAgreementDtos.AgreementBasePriceVO> basePrices = basePriceMapper.selectList(
                        new LambdaQueryWrapper<PrcAgreementBasePrice>().eq(PrcAgreementBasePrice::getAgreementId, a.getId()))
                .stream()
                .map(b -> new PricingAgreementDtos.AgreementBasePriceVO(
                        b.getId(), b.getBaseAgreementNo(), b.getSalesPolicyCodeList(),
                        b.getDiscountRate().toPlainString(), b.getAdjustAmount().toPlainString()))
                .toList();

        return new PricingAgreementDtos.AgreementDetailVO(
                a.getId(), a.getAgreementNo(), a.getAgreementName(), a.getTemplateL2Id(),
                a.getPricingMeth(), a.getSalesPolicyCode(), a.getDi(), a.getAgentSixCode(),
                a.getAgentGroupId(), a.getVipCode(), a.getProductCode(), a.getCurrencyCode(),
                a.getAreaCode(), a.getEffectiveDate(), a.getExpireDate(), a.getStatus(),
                a.getVersionNo(), a.getParentAgreementId(), a.getPublishTime(),
                a.getProcessInstanceId(), a.getRemark(), itemVos, ranges, basePrices);
    }

    private Map<String, DiffCellSnapshot> flattenCells(PricingAgreementDtos.AgreementDetailVO detail) {
        Map<String, DiffCellSnapshot> map = new LinkedHashMap<>();
        for (PricingAgreementDtos.AgreementItemVO item : detail.items()) {
            String routeKey = (StringUtils.hasText(item.origin()) ? item.origin() : "GRP:" + item.originGroupId())
                    + "->" + (StringUtils.hasText(item.dest()) ? item.dest() : "GRP:" + item.destGroupId());
            for (PricingAgreementDtos.AgreementPriceVO p : item.prices()) {
                String cellKey = String.join("|", routeKey, safeStr(p.uldType()), safeStr(p.densityCode()),
                        safeStr(p.breakCode()), safeStr(p.priceType()));
                map.put(cellKey, new DiffCellSnapshot(routeKey, p.breakCode(), p.densityCode(),
                        p.uldType(), p.priceType(), new BigDecimal(p.unitPrice())));
            }
        }
        return map;
    }

    private PricingAgreementDtos.AgreementDeleteVO toDeleteVO(PrcAgreementDelete d) {
        return new PricingAgreementDtos.AgreementDeleteVO(
                d.getId(), d.getDeleteNo(), d.getAgreementId(), d.getAgreementNo(),
                d.getReason(), d.getStatus(), d.getProcessInstanceId());
    }

    private String formatExact(BigDecimal val, int scale) {
        return val.setScale(scale, RoundingMode.HALF_UP).toPlainString();
    }

    private String stripExpiredPrefix(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String trimmed = text.trim();
        while (trimmed.startsWith(EXPIRED_PREFIX)) {
            trimmed = trimmed.substring(EXPIRED_PREFIX.length());
        }
        return trimmed;
    }

    private String safeStr(String val) {
        return val != null ? val.trim() : "";
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }

    private record DiffCellSnapshot(String routeKey, String breakCode, String densityCode,
                                    String uldType, String priceType, BigDecimal price) {
    }
}
