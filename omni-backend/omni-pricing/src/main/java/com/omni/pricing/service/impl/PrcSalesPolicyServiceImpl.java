package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcSalesPolicy;
import com.omni.pricing.mapper.PrcSalesPolicyMapper;
import com.omni.pricing.service.PrcSalesPolicyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 销售政策主数据服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PrcSalesPolicyServiceImpl implements PrcSalesPolicyService {

    private final PrcSalesPolicyMapper salesPolicyMapper;

    /** {@inheritDoc} */
    @Override
    public List<PrcSalesPolicy> listPolicies(String applyType, String status) {
        LambdaQueryWrapper<PrcSalesPolicy> wrapper = new LambdaQueryWrapper<PrcSalesPolicy>()
                .orderByAsc(PrcSalesPolicy::getApplyType, PrcSalesPolicy::getSalesPolicyCode);
        if (StringUtils.hasText(applyType)) {
            wrapper.eq(PrcSalesPolicy::getApplyType, applyType.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcSalesPolicy::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        return salesPolicyMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcSalesPolicy savePolicy(Long id, PricingDtos.SalesPolicySaveRequest request) {
        String code = request.getSalesPolicyCode().trim().toUpperCase(Locale.ROOT);
        Long dup = salesPolicyMapper.selectCount(new LambdaQueryWrapper<PrcSalesPolicy>()
                .eq(PrcSalesPolicy::getSalesPolicyCode, code)
                .ne(id != null, PrcSalesPolicy::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "销售政策代码已存在: " + code);
        }

        PrcSalesPolicy entity;
        if (id != null) {
            entity = salesPolicyMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "销售政策不存在");
            }
        } else {
            entity = new PrcSalesPolicy();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setSalesPolicyCode(code);
        entity.setSalesPolicyName(request.getSalesPolicyName().trim());
        entity.setSalesPolicyNameEn(request.getSalesPolicyNameEn());
        entity.setPolicyType(StringUtils.hasText(request.getPolicyType()) ? request.getPolicyType().trim() : "Standard");
        entity.setApplyType(StringUtils.hasText(request.getApplyType()) ? request.getApplyType().trim().toUpperCase(Locale.ROOT) : "112");
        entity.setRequireLimitFlag(request.getRequireLimitFlag() != null ? request.getRequireLimitFlag() : 0);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim().toUpperCase(Locale.ROOT) : "NORMAL");
        if (id != null) {
            salesPolicyMapper.updateById(entity);
        } else {
            salesPolicyMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePolicy(Long id) {
        if (salesPolicyMapper.selectById(id) == null) {
            throw new BusinessException(404, "销售政策不存在");
        }
        salesPolicyMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, List<PricingDtos.SalesPolicyVO>> listBasePoliciesGrouped() {
        List<PrcSalesPolicy> policies = salesPolicyMapper.selectList(new LambdaQueryWrapper<PrcSalesPolicy>()
                .eq(PrcSalesPolicy::getStatus, "NORMAL")
                .orderByAsc(PrcSalesPolicy::getSalesPolicyCode));
        Map<String, List<PricingDtos.SalesPolicyVO>> grouped = new LinkedHashMap<>();
        grouped.put("112", new ArrayList<>());
        grouped.put("SPA", new ArrayList<>());
        for (PrcSalesPolicy p : policies) {
            String key = "SPA".equalsIgnoreCase(p.getApplyType()) ? "SPA" : "112";
            grouped.get(key).add(new PricingDtos.SalesPolicyVO(
                    p.getId(), p.getSalesPolicyCode(), p.getSalesPolicyName(), p.getSalesPolicyNameEn(),
                    p.getPolicyType(), p.getApplyType(), p.getRequireLimitFlag(), p.getStatus()));
        }
        return grouped;
    }
}
