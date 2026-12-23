package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.PartnerFinanceDtos;
import com.omni.finance.entity.FinExchangeRate;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPartnerFxRate;
import com.omni.finance.mapper.FinExchangeRateMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPartnerFxRateMapper;
import com.omni.finance.security.FinanceLegalEntityScopeContext;
import com.omni.finance.security.FinanceSystemScope;
import com.omni.finance.service.PartnerExchangeRateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 客商自定义汇率服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PartnerExchangeRateServiceImpl implements PartnerExchangeRateService {

    private final FinPartnerFxRateMapper fxRateMapper;
    private final FinExchangeRateMapper exchangeRateMapper;
    private final FinLedgerMapper ledgerMapper;

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:partner-fx:list")
    public List<PartnerFinanceDtos.FxRateVO> list(Long partnerId, String legalEntityCode) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return fxRateMapper.selectList(new LambdaQueryWrapper<FinPartnerFxRate>()
                        .eq(FinPartnerFxRate::getTenantId, tenantId)
                        .eq(partnerId != null, FinPartnerFxRate::getPartnerId, partnerId)
                        .eq(StringUtils.hasText(legalEntityCode), FinPartnerFxRate::getLegalEntityCode, legalEntityCode)
                        .orderByAsc(FinPartnerFxRate::getPartnerId)
                        .orderByAsc(FinPartnerFxRate::getEffectiveFrom))
                .stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:partner-fx:manage")
    @Transactional(rollbackFor = Exception.class)
    public PartnerFinanceDtos.FxRateVO create(PartnerFinanceDtos.FxRateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        assertEntityWritable(request.getLegalEntityCode());
        validateRange(request);
        requireNoOverlap(tenantId, request, null);
        FinPartnerFxRate entity = new FinPartnerFxRate();
        entity.setTenantId(tenantId);
        applyRequest(entity, request);
        entity.setVersion(0);
        entity.setDeleted(0);
        try {
            fxRateMapper.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "相同起始日的客商自定义汇率已存在");
        }
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:partner-fx:manage")
    @Transactional(rollbackFor = Exception.class)
    public PartnerFinanceDtos.FxRateVO update(Long id, PartnerFinanceDtos.FxRateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FinPartnerFxRate current = requireRate(tenantId, id);
        assertEntityWritable(request.getLegalEntityCode());
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "汇率记录已被修改，请刷新后重试");
        }
        validateRange(request);
        requireNoOverlap(tenantId, request, id);
        int updated = fxRateMapper.update(null, new LambdaUpdateWrapper<FinPartnerFxRate>()
                .eq(FinPartnerFxRate::getTenantId, tenantId).eq(FinPartnerFxRate::getId, id)
                .eq(FinPartnerFxRate::getVersion, request.getVersion())
                .set(FinPartnerFxRate::getLegalEntityCode, request.getLegalEntityCode().trim())
                .set(FinPartnerFxRate::getPartnerId, request.getPartnerId())
                .set(FinPartnerFxRate::getFromCurrency, request.getFromCurrency().trim().toUpperCase(Locale.ROOT))
                .set(FinPartnerFxRate::getToCurrency, request.getToCurrency().trim().toUpperCase(Locale.ROOT))
                .set(FinPartnerFxRate::getRate, request.getRate().setScale(6, RoundingMode.HALF_UP))
                .set(FinPartnerFxRate::getEffectiveFrom, request.getEffectiveFrom())
                .set(FinPartnerFxRate::getEffectiveTo, request.getEffectiveTo())
                .set(FinPartnerFxRate::getStatus, request.getStatus() == null ? current.getStatus() : request.getStatus())
                .set(FinPartnerFxRate::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "汇率记录已被修改，请刷新后重试");
        }
        return toVO(requireRate(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:partner-fx:import")
    @Transactional(rollbackFor = Exception.class)
    public PartnerFinanceDtos.FxRateImportResultVO importRates(PartnerFinanceDtos.FxRateImportRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        int imported = 0;
        for (PartnerFinanceDtos.FxRateRequest item : request.getItems()) {
            if (item == null) {
                throw new BusinessException(400, "批量导入包含空条目");
            }
            assertEntityWritable(item.getLegalEntityCode());
            validateRange(item);
            requireNoOverlap(tenantId, item, null);
            FinPartnerFxRate entity = new FinPartnerFxRate();
            entity.setTenantId(tenantId);
            applyRequest(entity, item);
            entity.setVersion(0);
            entity.setDeleted(0);
            fxRateMapper.insert(entity);
            imported++;
        }
        return PartnerFinanceDtos.FxRateImportResultVO.builder().imported(imported).build();
    }

    /** {@inheritDoc} */
    @Override
    public BigDecimal resolveEffectiveRate(Long tenantId, String legalEntityCode, Long partnerId,
                                           String fromCurrency, String toCurrency, LocalDate bizDate) {
        // 折算取数属于过账内部步骤，按业务法人读取有效汇率，不继承操作者的参数维护可见范围。
        return FinanceSystemScope.runAsSystem(tenantId, "partner-fx-rate-resolver",
                () -> resolveEffectiveRateInSystemScope(tenantId, legalEntityCode, partnerId,
                        fromCurrency, toCurrency, bizDate));
    }

    private BigDecimal resolveEffectiveRateInSystemScope(Long tenantId, String legalEntityCode, Long partnerId,
                                                         String fromCurrency, String toCurrency, LocalDate bizDate) {
        String from = fromCurrency.toUpperCase(Locale.ROOT);
        String to = toCurrency.toUpperCase(Locale.ROOT);
        FinPartnerFxRate partnerRate = fxRateMapper.selectOne(new LambdaQueryWrapper<FinPartnerFxRate>()
                .eq(FinPartnerFxRate::getTenantId, tenantId)
                .eq(FinPartnerFxRate::getLegalEntityCode, legalEntityCode)
                .eq(FinPartnerFxRate::getPartnerId, partnerId)
                .eq(FinPartnerFxRate::getFromCurrency, from)
                .eq(FinPartnerFxRate::getToCurrency, to)
                .eq(FinPartnerFxRate::getStatus, 1)
                .le(FinPartnerFxRate::getEffectiveFrom, bizDate)
                .ge(FinPartnerFxRate::getEffectiveTo, bizDate)
                .orderByDesc(FinPartnerFxRate::getEffectiveFrom)
                .last("LIMIT 1"));
        if (partnerRate != null) {
            return partnerRate.getRate();
        }
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLegalEntityCode, legalEntityCode)
                .orderByAsc(FinLedger::getId)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "法人账簿不存在: " + legalEntityCode);
        }
        FinExchangeRate generalRate = exchangeRateMapper.selectOne(new LambdaQueryWrapper<FinExchangeRate>()
                .eq(FinExchangeRate::getTenantId, tenantId)
                .eq(FinExchangeRate::getLedgerId, ledger.getId())
                .eq(FinExchangeRate::getFromCurrency, from)
                .eq(FinExchangeRate::getToCurrency, to)
                .le(FinExchangeRate::getRateDate, bizDate)
                .orderByDesc(FinExchangeRate::getRateDate)
                .last("LIMIT 1"));
        if (generalRate == null) {
            throw new BusinessException(409, "未找到有效汇率: " + from + "/" + to + " @ " + bizDate);
        }
        return generalRate.getRateValue();
    }

    private void assertEntityWritable(String legalEntityCode) {
        String normalized = legalEntityCode == null ? null : legalEntityCode.trim();
        if (!FinanceLegalEntityScopeContext.permits(normalized)) {
            throw new BusinessException(403, "无权维护该法人的客商自定义汇率: " + normalized);
        }
    }

    private void applyRequest(FinPartnerFxRate entity, PartnerFinanceDtos.FxRateRequest request) {
        entity.setLegalEntityCode(request.getLegalEntityCode().trim());
        entity.setPartnerId(request.getPartnerId());
        entity.setFromCurrency(request.getFromCurrency().trim().toUpperCase(Locale.ROOT));
        entity.setToCurrency(request.getToCurrency().trim().toUpperCase(Locale.ROOT));
        entity.setRate(request.getRate().setScale(6, RoundingMode.HALF_UP));
        entity.setEffectiveFrom(request.getEffectiveFrom());
        entity.setEffectiveTo(request.getEffectiveTo());
        entity.setStatus(request.getStatus() == null ? 1 : request.getStatus());
    }

    private void validateRange(PartnerFinanceDtos.FxRateRequest request) {
        if (request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new BusinessException(400, "汇率生效截止日不能早于起始日");
        }
        if (request.getRate() == null || request.getRate().signum() <= 0) {
            throw new BusinessException(400, "汇率必须为正数");
        }
        if (request.getFromCurrency().equalsIgnoreCase(request.getToCurrency())) {
            throw new BusinessException(400, "源币种与目标币种不能相同");
        }
    }

    private void requireNoOverlap(Long tenantId, PartnerFinanceDtos.FxRateRequest request, Long excludeId) {
        List<FinPartnerFxRate> overlaps = fxRateMapper.selectList(new LambdaQueryWrapper<FinPartnerFxRate>()
                .eq(FinPartnerFxRate::getTenantId, tenantId)
                .eq(FinPartnerFxRate::getLegalEntityCode, request.getLegalEntityCode().trim())
                .eq(FinPartnerFxRate::getPartnerId, request.getPartnerId())
                .eq(FinPartnerFxRate::getFromCurrency, request.getFromCurrency().trim().toUpperCase(Locale.ROOT))
                .eq(FinPartnerFxRate::getToCurrency, request.getToCurrency().trim().toUpperCase(Locale.ROOT))
                .eq(FinPartnerFxRate::getStatus, 1)
                .le(FinPartnerFxRate::getEffectiveFrom, request.getEffectiveTo())
                .ge(FinPartnerFxRate::getEffectiveTo, request.getEffectiveFrom())
                .ne(excludeId != null, FinPartnerFxRate::getId, excludeId)
                .last("FOR UPDATE"));
        if (overlaps != null && !overlaps.isEmpty()) {
            throw new BusinessException(409, "汇率生效期间与已有记录重叠");
        }
    }

    private FinPartnerFxRate requireRate(Long tenantId, Long id) {
        FinPartnerFxRate rate = fxRateMapper.selectOne(new LambdaQueryWrapper<FinPartnerFxRate>()
                .eq(FinPartnerFxRate::getTenantId, tenantId).eq(FinPartnerFxRate::getId, id).last("LIMIT 1"));
        if (rate == null) {
            throw new BusinessException(404, "客商自定义汇率不存在");
        }
        return rate;
    }

    private PartnerFinanceDtos.FxRateVO toVO(FinPartnerFxRate entity) {
        return PartnerFinanceDtos.FxRateVO.builder()
                .id(entity.getId()).legalEntityCode(entity.getLegalEntityCode()).partnerId(entity.getPartnerId())
                .fromCurrency(entity.getFromCurrency()).toCurrency(entity.getToCurrency())
                .rate(entity.getRate() == null ? null : entity.getRate().toPlainString())
                .effectiveFrom(entity.getEffectiveFrom()).effectiveTo(entity.getEffectiveTo())
                .status(entity.getStatus()).version(entity.getVersion()).build();
    }
}
