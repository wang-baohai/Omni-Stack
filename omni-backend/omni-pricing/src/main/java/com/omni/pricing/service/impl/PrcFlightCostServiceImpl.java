package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcAwbStockRange;
import com.omni.pricing.entity.PrcFlightCost;
import com.omni.pricing.entity.PrcProduct;
import com.omni.pricing.entity.PrcRateTariff;
import com.omni.pricing.entity.PrcSalesPolicy;
import com.omni.pricing.mapper.PrcAgreementQuotaMapper;
import com.omni.pricing.mapper.PrcAwbStockRangeMapper;
import com.omni.pricing.mapper.PrcFlightCostMapper;
import com.omni.pricing.mapper.PrcProductMapper;
import com.omni.pricing.mapper.PrcRateTariffMapper;
import com.omni.pricing.mapper.PrcSalesPolicyMapper;
import com.omni.pricing.service.PrcFlightCostService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 航班变动成本与运价概览服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PrcFlightCostServiceImpl implements PrcFlightCostService {

    private final PrcFlightCostMapper flightCostMapper;
    private final PrcProductMapper productMapper;
    private final PrcSalesPolicyMapper policyMapper;
    private final PrcRateTariffMapper tariffMapper;
    private final PrcAgreementQuotaMapper quotaMapper;
    private final PrcAwbStockRangeMapper awbStockMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<PricingDtos.FlightCostItemVO> pageCosts(int pageNum, int pageSize,
                                                              LocalDate startDate, LocalDate endDate,
                                                              String carrierCode, String flightNo) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcFlightCost> wrapper = buildListWrapper(startDate, endDate, carrierCode, flightNo);
        Page<PrcFlightCost> page = flightCostMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<PricingDtos.FlightCostItemVO> records = page.getRecords().stream()
                .map(this::toItemVO)
                .toList();
        return new PageResult<>(records, page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcFlightCost> listCosts(LocalDate startDate, LocalDate endDate, String carrierCode, String flightNo) {
        return flightCostMapper.selectList(buildListWrapper(startDate, endDate, carrierCode, flightNo));
    }

    private LambdaQueryWrapper<PrcFlightCost> buildListWrapper(LocalDate startDate, LocalDate endDate,
                                                               String carrierCode, String flightNo) {
        LambdaQueryWrapper<PrcFlightCost> wrapper = new LambdaQueryWrapper<PrcFlightCost>()
                .orderByDesc(PrcFlightCost::getFlightDate)
                .orderByAsc(PrcFlightCost::getCarrierCode, PrcFlightCost::getFlightNo);
        if (startDate != null) {
            wrapper.ge(PrcFlightCost::getFlightDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(PrcFlightCost::getFlightDate, endDate);
        }
        if (StringUtils.hasText(carrierCode)) {
            wrapper.eq(PrcFlightCost::getCarrierCode, carrierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(flightNo)) {
            wrapper.like(PrcFlightCost::getFlightNo, flightNo.trim());
        }
        return wrapper;
    }

    private PricingDtos.FlightCostItemVO toItemVO(PrcFlightCost cost) {
        BigDecimal chargeSubtotal = scale4(cost.getChargeSubtotal());
        String displayCharge = chargeSubtotal.setScale(1, RoundingMode.HALF_UP).toPlainString();
        return new PricingDtos.FlightCostItemVO(
                cost.getId(),
                cost.getCarrierCode(),
                cost.getFlightNo(),
                cost.getFlightDate(),
                cost.getDepAirportCode(),
                cost.getActype(),
                scale4(cost.getQuotaFlightChargeT1()).toPlainString(),
                chargeSubtotal.toPlainString(),
                displayCharge,
                scale4(cost.getVarCostSubtotal()).toPlainString(),
                scale4(cost.getProfitSubtotal()).toPlainString());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcFlightCost saveCost(Long id, PricingDtos.FlightCostSaveRequest request) {
        String carrier = request.getCarrierCode().trim().toUpperCase(Locale.ROOT);
        String flightNo = request.getFlightNo().trim();
        String dep = request.getDepAirportCode().trim().toUpperCase(Locale.ROOT);
        Long dup = flightCostMapper.selectCount(new LambdaQueryWrapper<PrcFlightCost>()
                .eq(PrcFlightCost::getCarrierCode, carrier)
                .eq(PrcFlightCost::getFlightNo, flightNo)
                .eq(PrcFlightCost::getFlightDate, request.getFlightDate())
                .eq(PrcFlightCost::getDepAirportCode, dep)
                .ne(id != null, PrcFlightCost::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "该航班当日成本记录已存在");
        }

        PrcFlightCost entity;
        if (id != null) {
            entity = flightCostMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "航班成本记录不存在");
            }
        } else {
            entity = new PrcFlightCost();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setCarrierCode(carrier);
        entity.setFlightNo(flightNo);
        entity.setFlightDate(request.getFlightDate());
        entity.setDepAirportCode(dep);
        entity.setActype(StringUtils.hasText(request.getActype()) ? request.getActype().trim().toUpperCase(Locale.ROOT) : null);
        entity.setQuotaFlightChargeT1(scale4(request.getQuotaFlightChargeT1()));
        entity.setChargeSubtotal(scale4(request.getChargeSubtotal()));
        entity.setVarCostSubtotal(scale4(request.getVarCostSubtotal()));
        entity.setProfitSubtotal(scale4(request.getProfitSubtotal()));
        if (id != null) {
            flightCostMapper.updateById(entity);
        } else {
            flightCostMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCost(Long id) {
        if (flightCostMapper.selectById(id) == null) {
            throw new BusinessException(404, "航班成本记录不存在");
        }
        flightCostMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PricingDtos.FlightCostVO queryCost(String carrierCode, String flightNo, LocalDate flightDate, String depAirportCode) {
        PrcFlightCost cost = flightCostMapper.selectOne(new LambdaQueryWrapper<PrcFlightCost>()
                .eq(PrcFlightCost::getCarrierCode, carrierCode.trim().toUpperCase(Locale.ROOT))
                .eq(PrcFlightCost::getFlightNo, flightNo.trim())
                .eq(PrcFlightCost::getFlightDate, flightDate)
                .eq(PrcFlightCost::getDepAirportCode, depAirportCode.trim().toUpperCase(Locale.ROOT))
                .last("LIMIT 1"));
        if (cost == null) {
            return null;
        }
        // 批舱边贡展示金额四舍五入保留 1 位小数
        String displayCharge = (cost.getChargeSubtotal() != null ? cost.getChargeSubtotal() : BigDecimal.ZERO)
                .setScale(1, RoundingMode.HALF_UP).toPlainString();
        return new PricingDtos.FlightCostVO(
                cost.getId(), cost.getCarrierCode(), cost.getFlightNo(), cost.getFlightDate(),
                cost.getDepAirportCode(), cost.getActype(), displayCharge,
                scale4(cost.getVarCostSubtotal()).toPlainString(),
                scale4(cost.getProfitSubtotal()).toPlainString());
    }

    /** {@inheritDoc} */
    @Override
    public PricingDtos.PricingOverviewVO getOverview() {
        long products = safe(productMapper.selectCount(new LambdaQueryWrapper<PrcProduct>().eq(PrcProduct::getStatus, "ONLINE")));
        long policies = safe(policyMapper.selectCount(new LambdaQueryWrapper<PrcSalesPolicy>().eq(PrcSalesPolicy::getStatus, "NORMAL")));
        long tariffs = safe(tariffMapper.selectCount(new LambdaQueryWrapper<PrcRateTariff>().eq(PrcRateTariff::getStatus, "NORMAL")));
        long quotas = safe(quotaMapper.selectCount(new LambdaQueryWrapper<PrcAgreementQuota>().eq(PrcAgreementQuota::getStatus, "ACTIVE")));
        long stocks = safe(awbStockMapper.selectCount(new LambdaQueryWrapper<PrcAwbStockRange>().eq(PrcAwbStockRange::getStatus, "ACTIVE")));
        long costs = safe(flightCostMapper.selectCount(new LambdaQueryWrapper<PrcFlightCost>()));

        Map<String, Long> byApply = new LinkedHashMap<>();
        byApply.put("112", safe(policyMapper.selectCount(new LambdaQueryWrapper<PrcSalesPolicy>()
                .eq(PrcSalesPolicy::getStatus, "NORMAL").eq(PrcSalesPolicy::getApplyType, "112"))));
        byApply.put("SPA", safe(policyMapper.selectCount(new LambdaQueryWrapper<PrcSalesPolicy>()
                .eq(PrcSalesPolicy::getStatus, "NORMAL").eq(PrcSalesPolicy::getApplyType, "SPA"))));
        return new PricingDtos.PricingOverviewVO(products, policies, tariffs, quotas, stocks, costs, byApply);
    }

    private BigDecimal scale4(BigDecimal val) {
        return (val != null ? val : BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP);
    }

    private long safe(Long count) {
        return count != null ? count : 0L;
    }
}
