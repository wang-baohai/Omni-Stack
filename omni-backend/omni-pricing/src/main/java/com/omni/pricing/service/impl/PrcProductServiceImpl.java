package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcProduct;
import com.omni.pricing.mapper.PrcProductMapper;
import com.omni.pricing.service.PrcProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 货运在线产品服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PrcProductServiceImpl implements PrcProductService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final PrcProductMapper productMapper;

    /** {@inheritDoc} */
    @Override
    public List<PrcProduct> listProducts(String keyword, String status) {
        LambdaQueryWrapper<PrcProduct> wrapper = new LambdaQueryWrapper<PrcProduct>()
                .orderByAsc(PrcProduct::getProductCode);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(PrcProduct::getProductCode, keyword.trim().toUpperCase(Locale.ROOT))
                    .or().like(PrcProduct::getProductName, keyword.trim()));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcProduct::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        return productMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcProduct saveProduct(Long id, PricingDtos.ProductSaveRequest request) {
        String code = request.getProductCode().trim().toUpperCase(Locale.ROOT);
        Long dup = productMapper.selectCount(new LambdaQueryWrapper<PrcProduct>()
                .eq(PrcProduct::getProductCode, code)
                .ne(id != null, PrcProduct::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "产品代码已存在: " + code);
        }

        PrcProduct entity;
        if (id != null) {
            entity = productMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "产品不存在");
            }
        } else {
            entity = new PrcProduct();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setProductCode(code);
        entity.setProductName(request.getProductName().trim());
        entity.setProductNameEn(request.getProductNameEn());
        entity.setAllowedVoyageFlightsJson(request.getAllowedVoyageFlightsJson());
        entity.setAllowedSplCodes(normalizeCsv(request.getAllowedSplCodes()));
        entity.setAllowedCommodities(normalizeCsv(request.getAllowedCommodities()));
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim().toUpperCase(Locale.ROOT) : "ONLINE");
        if (id != null) {
            productMapper.updateById(entity);
        } else {
            productMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteProduct(Long id) {
        if (productMapper.selectById(id) == null) {
            throw new BusinessException(404, "产品不存在");
        }
        productMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PricingDtos.ProductValidateResult validateProduct(PricingDtos.ProductValidateRequest request) {
        String code = request.getProductCode().trim().toUpperCase(Locale.ROOT);
        PrcProduct product = productMapper.selectOne(new LambdaQueryWrapper<PrcProduct>()
                .eq(PrcProduct::getProductCode, code)
                .last("LIMIT 1"));
        if (product == null || !"ONLINE".equalsIgnoreCase(product.getStatus())) {
            return new PricingDtos.ProductValidateResult(false, code, "产品不存在或已下架: " + code);
        }

        // 空特货默认按 GEN 校验
        Set<String> reqSpls = StringUtils.hasText(request.getSphcd())
                ? parseCsvSet(request.getSphcd()) : Set.of("GEN");
        if (StringUtils.hasText(product.getAllowedSplCodes())) {
            Set<String> allowedSpls = parseCsvSet(product.getAllowedSplCodes());
            for (String spl : reqSpls) {
                if (!allowedSpls.contains(spl)) {
                    return new PricingDtos.ProductValidateResult(false, code,
                            "产品 " + code + " 不允许承运特货代码: " + spl);
                }
            }
        }

        if (StringUtils.hasText(product.getAllowedCommodities()) && StringUtils.hasText(request.getCommodityCode())) {
            Set<String> allowedCommodities = parseCsvSet(product.getAllowedCommodities());
            String reqComm = request.getCommodityCode().trim().toUpperCase(Locale.ROOT);
            if (!allowedCommodities.contains(reqComm)) {
                return new PricingDtos.ProductValidateResult(false, code,
                        "产品 " + code + " 不允许品名代码: " + reqComm);
            }
        }

        if (StringUtils.hasText(product.getAllowedVoyageFlightsJson())
                && request.getVoyageFlights() != null && !request.getVoyageFlights().isEmpty()) {
            Set<String> allowedFlights = extractAllowedFlights(product.getAllowedVoyageFlightsJson());
            if (!allowedFlights.isEmpty()) {
                for (String vf : request.getVoyageFlights()) {
                    if (StringUtils.hasText(vf) && !allowedFlights.contains(vf.trim().toUpperCase(Locale.ROOT))) {
                        return new PricingDtos.ProductValidateResult(false, code,
                                "产品 " + code + " 不支持航段航班: " + vf);
                    }
                }
            }
        }
        return new PricingDtos.ProductValidateResult(true, code, "产品准入校验通过");
    }

    private Set<String> extractAllowedFlights(String json) {
        try {
            Map<String, List<String>> map = OBJECT_MAPPER.readValue(json, new TypeReference<>() {});
            return map.values().stream()
                    .flatMap(List::stream)
                    .filter(StringUtils::hasText)
                    .map(s -> s.trim().toUpperCase(Locale.ROOT))
                    .collect(Collectors.toSet());
        } catch (Exception e) {
            return parseCsvSet(json);
        }
    }

    private String normalizeCsv(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(s -> s.toUpperCase(Locale.ROOT))
                .distinct()
                .collect(Collectors.joining(","));
    }

    private Set<String> parseCsvSet(String raw) {
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }
}
