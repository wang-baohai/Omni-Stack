package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcRateTemplateL1;
import com.omni.pricing.entity.PrcRateTemplateL2;
import com.omni.pricing.mapper.PrcRateTemplateL1Mapper;
import com.omni.pricing.mapper.PrcRateTemplateL2Mapper;
import com.omni.pricing.service.RateTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 二级运价元数据模板服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class RateTemplateServiceImpl implements RateTemplateService {

    private final PrcRateTemplateL1Mapper l1Mapper;
    private final PrcRateTemplateL2Mapper l2Mapper;

    /** {@inheritDoc} */
    @Override
    public List<PricingAgreementDtos.TemplateTreeVO> listTemplateTree(String di, String status) {
        LambdaQueryWrapper<PrcRateTemplateL1> l1Wrapper = new LambdaQueryWrapper<PrcRateTemplateL1>()
                .orderByAsc(PrcRateTemplateL1::getTemplateCode);
        if (StringUtils.hasText(di)) {
            l1Wrapper.eq(PrcRateTemplateL1::getDi, upper(di));
        }
        if (StringUtils.hasText(status)) {
            l1Wrapper.eq(PrcRateTemplateL1::getStatus, upper(status));
        }
        List<PrcRateTemplateL1> l1List = l1Mapper.selectList(l1Wrapper);
        if (l1List.isEmpty()) {
            return List.of();
        }
        List<Long> l1Ids = l1List.stream().map(PrcRateTemplateL1::getId).toList();
        LambdaQueryWrapper<PrcRateTemplateL2> l2Wrapper = new LambdaQueryWrapper<PrcRateTemplateL2>()
                .in(PrcRateTemplateL2::getL1Id, l1Ids)
                .orderByAsc(PrcRateTemplateL2::getTemplateCode);
        if (StringUtils.hasText(status)) {
            l2Wrapper.eq(PrcRateTemplateL2::getStatus, upper(status));
        }
        Map<Long, List<PrcRateTemplateL2>> byL1 = l2Mapper.selectList(l2Wrapper)
                .stream().collect(Collectors.groupingBy(PrcRateTemplateL2::getL1Id));

        return l1List.stream()
                .map(l1 -> new PricingAgreementDtos.TemplateTreeVO(
                        l1.getId(), l1.getTemplateCode(), l1.getTemplateName(),
                        l1.getBusinessLine(), l1.getDi(), l1.getStatus(), l1.getRemark(),
                        byL1.getOrDefault(l1.getId(), List.of()).stream().map(this::toL2VO).toList()))
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRateTemplateL1 saveL1(Long id, PricingAgreementDtos.TemplateL1SaveRequest request) {
        String code = upper(request.getTemplateCode());
        Long dup = l1Mapper.selectCount(new LambdaQueryWrapper<PrcRateTemplateL1>()
                .eq(PrcRateTemplateL1::getTemplateCode, code)
                .ne(id != null, PrcRateTemplateL1::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "一级模板编码已存在: " + code);
        }
        PrcRateTemplateL1 entity;
        if (id != null) {
            entity = l1Mapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "一级模板不存在");
            }
        } else {
            entity = new PrcRateTemplateL1();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setTemplateCode(code);
        entity.setTemplateName(request.getTemplateName().trim());
        entity.setBusinessLine(StringUtils.hasText(request.getBusinessLine()) ? upper(request.getBusinessLine()) : "CARGO");
        entity.setDi(StringUtils.hasText(request.getDi()) ? upper(request.getDi()) : "I");
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);
        if (id != null) {
            l1Mapper.updateById(entity);
        } else {
            l1Mapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteL1(Long id) {
        if (l1Mapper.selectById(id) == null) {
            throw new BusinessException(404, "一级模板不存在");
        }
        Long childCount = l2Mapper.selectCount(new LambdaQueryWrapper<PrcRateTemplateL2>()
                .eq(PrcRateTemplateL2::getL1Id, id));
        if (childCount != null && childCount > 0) {
            throw new BusinessException(409, "该一级模板下仍存在二级模板，请先删除二级模板");
        }
        l1Mapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcRateTemplateL2 saveL2(Long id, PricingAgreementDtos.TemplateL2SaveRequest request) {
        if (l1Mapper.selectById(request.getL1Id()) == null) {
            throw new BusinessException(404, "关联的一级模板不存在");
        }
        String code = upper(request.getTemplateCode());
        Long dup = l2Mapper.selectCount(new LambdaQueryWrapper<PrcRateTemplateL2>()
                .eq(PrcRateTemplateL2::getTemplateCode, code)
                .ne(id != null, PrcRateTemplateL2::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "二级模板编码已存在: " + code);
        }
        PrcRateTemplateL2 entity;
        if (id != null) {
            entity = l2Mapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "二级模板不存在");
            }
        } else {
            entity = new PrcRateTemplateL2();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setL1Id(request.getL1Id());
        entity.setTemplateCode(code);
        entity.setTemplateName(request.getTemplateName().trim());
        entity.setPricingMeth(upper(request.getPricingMeth()));
        entity.setPackageType(StringUtils.hasText(request.getPackageType()) ? upper(request.getPackageType()) : "BULK");
        entity.setPmFlag(request.getPmFlag() != null ? request.getPmFlag() : 0);
        entity.setOptimalFlag(request.getOptimalFlag() != null ? request.getOptimalFlag() : 0);
        entity.setBookingFlag(request.getBookingFlag() != null ? request.getBookingFlag() : 1);
        entity.setWeightLevelCode(StringUtils.hasText(request.getWeightLevelCode()) ? upper(request.getWeightLevelCode()) : null);
        entity.setDensityLevelCode(StringUtils.hasText(request.getDensityLevelCode()) ? upper(request.getDensityLevelCode()) : null);
        entity.setDefaultSalesPolicyCode(StringUtils.hasText(request.getDefaultSalesPolicyCode()) ? upper(request.getDefaultSalesPolicyCode()) : null);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);
        if (id != null) {
            l2Mapper.updateById(entity);
        } else {
            l2Mapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteL2(Long id) {
        if (l2Mapper.selectById(id) == null) {
            throw new BusinessException(404, "二级模板不存在");
        }
        l2Mapper.deleteById(id);
    }

    private PricingAgreementDtos.TemplateL2VO toL2VO(PrcRateTemplateL2 l2) {
        return new PricingAgreementDtos.TemplateL2VO(
                l2.getId(), l2.getL1Id(), l2.getTemplateCode(), l2.getTemplateName(),
                l2.getPricingMeth(), l2.getPackageType(), l2.getPmFlag(), l2.getOptimalFlag(),
                l2.getBookingFlag(), l2.getWeightLevelCode(), l2.getDensityLevelCode(),
                l2.getDefaultSalesPolicyCode(), l2.getStatus(), l2.getRemark());
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }
}
