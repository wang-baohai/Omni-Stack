package com.omni.asset.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.asset.client.FinanceAssetClient;
import com.omni.asset.dto.AssetStocktakeDtos;
import com.omni.asset.entity.AstAsset;
import com.omni.asset.entity.AstStocktake;
import com.omni.asset.mapper.AstAssetMapper;
import com.omni.asset.mapper.AstStocktakeMapper;
import com.omni.asset.service.AssetStocktakeService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 资产盘点实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class AssetStocktakeServiceImpl implements AssetStocktakeService {

    private final AstStocktakeMapper stocktakeMapper;
    private final AstAssetMapper assetMapper;
    private final FinanceAssetClient financeAssetClient;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AssetStocktakeDtos.StocktakeView create(
            AssetStocktakeDtos.CreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        AstAsset asset = assetMapper.selectOne(new LambdaQueryWrapper<AstAsset>()
                .eq(AstAsset::getTenantId, tenantId)
                .eq(AstAsset::getId, request.getAssetId())
                .last("LIMIT 1"));
        if (asset == null) {
            throw new BusinessException(404, "资产不存在");
        }
        if ("DISPOSED".equals(asset.getStatus()) || "SCRAPPED".equals(asset.getStatus())) {
            throw new BusinessException(409, "资产已处置或报废");
        }
        AstStocktake stocktake = new AstStocktake();
        stocktake.setTenantId(tenantId);
        stocktake.setStocktakeNo("STK-" + System.currentTimeMillis());
        stocktake.setAssetId(asset.getId());
        stocktake.setExpectedStatus(asset.getStatus());
        stocktake.setActualFound(request.getActualFound() ? 1 : 0);
        stocktake.setApprovalStatus("PENDING");
        stocktake.setNote(request.getNote());
        stocktake.setStatus("PENDING");
        stocktake.setVersion(0);
        stocktake.setDeleted(0);
        stocktake.setCreateBy("asset");
        stocktake.setUpdateBy("asset");
        stocktakeMapper.insert(stocktake);
        return view(stocktake);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AssetStocktakeDtos.StocktakeView approve(Long id) {
        AstStocktake stocktake = requireStocktake(id);
        if (!"PENDING".equals(stocktake.getApprovalStatus())) {
            return view(stocktake);
        }
        stocktake.setApprovalStatus("APPROVED");
        stocktake.setApprovedBy(ServiceIdentityContext.require().userId());
        stocktake.setApprovedTime(LocalDateTime.now());
        updateStocktake(stocktake);
        return view(stocktake);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AssetStocktakeDtos.StocktakeView confirm(
            Long id, AssetStocktakeDtos.ConfirmRequest request) {
        AstStocktake existing = stocktakeMapper.selectOne(
                new LambdaQueryWrapper<AstStocktake>()
                        .eq(AstStocktake::getTenantId,
                                ServiceIdentityContext.requireTenantId())
                        .eq(AstStocktake::getConfirmedActionId, request.getActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            if (!id.equals(existing.getId())) {
                throw new BusinessException(409, "盘点确认动作已关联其他盘点记录");
            }
            return view(existing);
        }
        AstStocktake stocktake = requireStocktake(id);
        if ("CONFIRMED".equals(stocktake.getStatus())) {
            return view(stocktake);
        }
        if (!"APPROVED".equals(stocktake.getApprovalStatus())) {
            throw new BusinessException(409, "盘点未审批，不能确认");
        }
        Long tenantId = ServiceIdentityContext.requireTenantId();
        AstAsset asset = assetMapper.selectOne(new LambdaQueryWrapper<AstAsset>()
                .eq(AstAsset::getTenantId, tenantId)
                .eq(AstAsset::getId, stocktake.getAssetId())
                .last("FOR UPDATE"));
        if (asset == null) {
            throw new BusinessException(404, "资产不存在");
        }
        if (stocktake.getActualFound() == 0) {
            if ("SCRAPPED".equals(asset.getStatus()) || "DISPOSED".equals(asset.getStatus())) {
                throw new BusinessException(409, "资产已处置或报废，不能重复核销");
            }
            if (asset.getActiveOperationType() != null) {
                throw new BusinessException(409, "资产存在进行中的调拨或处置，请先完成原流程");
            }
            FinanceAssetClient.WriteOffRequest writeOff = new FinanceAssetClient.WriteOffRequest();
            writeOff.setSourceActionId(request.getActionId());
            writeOff.setAssetRefId(asset.getId());
            writeOff.setReason(stocktake.getNote());
            try {
                R<FinanceAssetClient.WriteOffView> response =
                        financeAssetClient.writeOff(tenantId, tenantId, writeOff);
                if (response == null || response.getCode() != 200) {
                    throw new BusinessException(409,
                            response == null || response.getMessage() == null
                                    ? "资产盘点财务核销失败" : response.getMessage());
                }
                if (response.getData() == null || response.getData().getVoucherId() == null) {
                    throw new BusinessException(409, "财务核销回执缺少凭证引用，请按原动作复核");
                }
                stocktake.setWriteOffVoucherId(response.getData().getVoucherId());
            } catch (FeignException exception) {
                throw new BusinessException(503, "财务资产核销服务不可用");
            }
            asset.setStatus("SCRAPPED");
            if (assetMapper.updateById(asset) != 1) {
                throw new BusinessException(409, "资产状态已变更，请核对原核销动作");
            }
        }
        stocktake.setConfirmedActionId(request.getActionId());
        stocktake.setConfirmedTime(LocalDateTime.now());
        stocktake.setStatus("CONFIRMED");
        updateStocktake(stocktake);
        return view(stocktake);
    }

    /** {@inheritDoc} */
    @Override
    public List<AssetStocktakeDtos.StocktakeView> list() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return stocktakeMapper.selectList(new LambdaQueryWrapper<AstStocktake>()
                        .eq(AstStocktake::getTenantId, tenantId)
                        .orderByDesc(AstStocktake::getId))
                .stream().map(this::view).toList();
    }

    private AstStocktake requireStocktake(Long id) {
        AstStocktake stocktake = stocktakeMapper.selectOne(
                new LambdaQueryWrapper<AstStocktake>()
                        .eq(AstStocktake::getTenantId,
                                ServiceIdentityContext.requireTenantId())
                        .eq(AstStocktake::getId, id)
                        .last("FOR UPDATE"));
        if (stocktake == null) {
            throw new BusinessException(404, "盘点记录不存在");
        }
        return stocktake;
    }

    private void updateStocktake(AstStocktake stocktake) {
        if (stocktakeMapper.updateById(stocktake) != 1) {
            throw new BusinessException(409, "盘点记录已变更，请核对原动作");
        }
    }

    private AssetStocktakeDtos.StocktakeView view(AstStocktake stocktake) {
        AssetStocktakeDtos.StocktakeView view = new AssetStocktakeDtos.StocktakeView();
        view.setId(stocktake.getId());
        view.setStocktakeNo(stocktake.getStocktakeNo());
        view.setAssetId(stocktake.getAssetId());
        view.setExpectedStatus(stocktake.getExpectedStatus());
        view.setActualFound(stocktake.getActualFound() != null && stocktake.getActualFound() == 1);
        view.setApprovalStatus(stocktake.getApprovalStatus());
        view.setStatus(stocktake.getStatus());
        view.setConfirmedActionId(stocktake.getConfirmedActionId());
        view.setWriteOffVoucherId(stocktake.getWriteOffVoucherId());
        view.setNote(stocktake.getNote());
        return view;
    }
}
