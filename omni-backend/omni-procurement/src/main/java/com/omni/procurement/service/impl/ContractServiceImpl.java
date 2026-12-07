package com.omni.procurement.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.procurement.dto.ContractDtos;
import com.omni.procurement.entity.ProcContract;
import com.omni.procurement.entity.ProcPurchaseOrder;
import com.omni.procurement.mapper.ProcContractMapper;
import com.omni.procurement.mapper.ProcPurchaseOrderMapper;
import com.omni.procurement.service.ContractService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 采购合同服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class ContractServiceImpl implements ContractService {

    private final ProcContractMapper contractMapper;
    private final ProcPurchaseOrderMapper orderMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ContractDtos.ContractView create(ContractDtos.CreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (request.getValidTo().isBefore(request.getValidFrom())) {
            throw new BusinessException(409, "合同结束日期不能早于开始日期");
        }
        ProcContract existing = contractMapper.selectOne(new LambdaQueryWrapper<ProcContract>()
                .eq(ProcContract::getTenantId, tenantId)
                .eq(ProcContract::getContractNo, request.getContractNo())
                .last("LIMIT 1"));
        if (existing != null) {
            throw new BusinessException(409, "合同编号已存在");
        }
        ProcContract contract = new ProcContract();
        contract.setTenantId(tenantId);
        contract.setContractNo(request.getContractNo());
        contract.setContractName(request.getContractName());
        contract.setSupplierId(request.getSupplierId());
        contract.setLegalEntityCode(request.getLegalEntityCode());
        contract.setCurrencyCode(request.getCurrencyCode());
        contract.setTotalLimit(request.getTotalLimit().setScale(2, RoundingMode.HALF_UP));
        contract.setValidFrom(request.getValidFrom());
        contract.setValidTo(request.getValidTo());
        contract.setTerms(request.getTerms());
        contract.setStatus("ACTIVE");
        contract.setOwnerUserId(1L);
        contract.setOwnerUnitId(1L);
        contract.setVersion(0);
        contract.setDeleted(0);
        contract.setCreateBy("procurement");
        contract.setUpdateBy("procurement");
        contractMapper.insert(contract);
        return view(tenantId, contract);
    }

    /** {@inheritDoc} */
    @Override
    public List<ContractDtos.ContractView> list() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return contractMapper.selectList(new LambdaQueryWrapper<ProcContract>()
                        .eq(ProcContract::getTenantId, tenantId)
                        .orderByAsc(ProcContract::getContractNo))
                .stream().map(contract -> view(tenantId, contract)).toList();
    }

    /** {@inheritDoc} */
    @Override
    public ContractDtos.ContractView get(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcContract contract = contractMapper.selectOne(new LambdaQueryWrapper<ProcContract>()
                .eq(ProcContract::getTenantId, tenantId)
                .eq(ProcContract::getId, id)
                .last("LIMIT 1"));
        if (contract == null) {
            throw new BusinessException(404, "合同不存在");
        }
        return view(tenantId, contract);
    }

    private ContractDtos.ContractView view(Long tenantId, ProcContract contract) {
        BigDecimal consumed = orderMapper.selectList(new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .eq(ProcPurchaseOrder::getContractId, contract.getId())
                        .in(ProcPurchaseOrder::getStatus,
                                List.of("CONFIRMED", "PARTIAL_RECEIVED", "RECEIVED", "CLOSED")))
                .stream().map(ProcPurchaseOrder::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        ContractDtos.ContractView view = new ContractDtos.ContractView();
        view.setId(contract.getId());
        view.setContractNo(contract.getContractNo());
        view.setContractName(contract.getContractName());
        view.setSupplierId(contract.getSupplierId());
        view.setLegalEntityCode(contract.getLegalEntityCode());
        view.setCurrencyCode(contract.getCurrencyCode());
        view.setTotalLimit(contract.getTotalLimit().toPlainString());
        view.setConsumedAmount(consumed.toPlainString());
        view.setRemainingAmount(contract.getTotalLimit().subtract(consumed).toPlainString());
        view.setValidFrom(contract.getValidFrom().toString());
        view.setValidTo(contract.getValidTo().toString());
        view.setTerms(contract.getTerms());
        view.setStatus(contract.getStatus());
        return view;
    }
}
