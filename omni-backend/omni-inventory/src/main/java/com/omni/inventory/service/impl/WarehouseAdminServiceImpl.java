package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.inventory.dto.WarehouseDtos;
import com.omni.inventory.entity.InvLocation;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.mapper.InvLocationMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.WarehouseAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 仓库与库位参照数据治理服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class WarehouseAdminServiceImpl implements WarehouseAdminService {

    private final InvWarehouseMapper warehouseMapper;
    private final InvLocationMapper locationMapper;

    /** {@inheritDoc} */
    @Override
    public List<WarehouseDtos.WarehouseView> listWarehouses(String keyword) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LambdaQueryWrapper<InvWarehouse> wrapper = new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .and(StringUtils.hasText(keyword), q -> q
                        .like(InvWarehouse::getWarehouseCode, keyword.trim())
                        .or().like(InvWarehouse::getWarehouseName, keyword.trim()))
                .orderByAsc(InvWarehouse::getWarehouseCode);
        return warehouseMapper.selectList(wrapper).stream().map(this::toWarehouseView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WarehouseDtos.WarehouseView createWarehouse(WarehouseDtos.CreateWarehouseRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String code = request.getWarehouseCode().trim().toUpperCase(Locale.ROOT);
        Long count = warehouseMapper.selectCount(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getWarehouseCode, code));
        if (count != null && count > 0) {
            throw new BusinessException(409, "仓库编码已存在: " + code);
        }
        InvWarehouse entity = new InvWarehouse();
        entity.setTenantId(tenantId);
        entity.setWarehouseCode(code);
        entity.setWarehouseName(request.getWarehouseName().trim());
        entity.setLegalEntityCode(request.getLegalEntityCode().trim().toUpperCase(Locale.ROOT));
        entity.setStatus(1);
        entity.setVersion(0);
        entity.setDeleted(0);
        entity.setCreateBy(ServiceIdentityContext.require().username());
        entity.setUpdateBy(ServiceIdentityContext.require().username());
        try {
            warehouseMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "仓库编码已存在: " + code);
        }
        return toWarehouseView(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WarehouseDtos.WarehouseView updateWarehouse(Long id, WarehouseDtos.UpdateWarehouseRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        InvWarehouse current = requireWarehouse(tenantId, id);
        if (!current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "仓库已被修改，请刷新后重试");
        }
        int rows = warehouseMapper.update(null, new LambdaUpdateWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getId, id)
                .eq(InvWarehouse::getVersion, request.getVersion())
                .set(InvWarehouse::getWarehouseName, request.getWarehouseName().trim())
                .set(InvWarehouse::getStatus, request.getStatus())
                .set(InvWarehouse::getUpdateBy, ServiceIdentityContext.require().username())
                .set(InvWarehouse::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BusinessException(409, "仓库已被修改，请刷新后重试");
        }
        return toWarehouseView(requireWarehouse(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    public List<WarehouseDtos.LocationView> listLocations(Long warehouseId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireWarehouse(tenantId, warehouseId);
        return locationMapper.selectList(new LambdaQueryWrapper<InvLocation>()
                        .eq(InvLocation::getTenantId, tenantId)
                        .eq(InvLocation::getWarehouseId, warehouseId)
                        .orderByAsc(InvLocation::getLocationCode))
                .stream().map(this::toLocationView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WarehouseDtos.LocationView createLocation(Long warehouseId, WarehouseDtos.CreateLocationRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireWarehouse(tenantId, warehouseId);
        String code = request.getLocationCode().trim().toUpperCase(Locale.ROOT);
        Long count = locationMapper.selectCount(new LambdaQueryWrapper<InvLocation>()
                .eq(InvLocation::getTenantId, tenantId)
                .eq(InvLocation::getWarehouseId, warehouseId)
                .eq(InvLocation::getLocationCode, code));
        if (count != null && count > 0) {
            throw new BusinessException(409, "库位编码已存在: " + code);
        }
        InvLocation entity = new InvLocation();
        entity.setTenantId(tenantId);
        entity.setWarehouseId(warehouseId);
        entity.setLocationCode(code);
        entity.setLocationName(request.getLocationName().trim());
        entity.setStatus(1);
        entity.setVersion(0);
        entity.setDeleted(0);
        entity.setCreateBy(ServiceIdentityContext.require().username());
        entity.setUpdateBy(ServiceIdentityContext.require().username());
        try {
            locationMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "库位编码已存在: " + code);
        }
        return toLocationView(entity);
    }

    private InvWarehouse requireWarehouse(Long tenantId, Long id) {
        InvWarehouse entity = warehouseMapper.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getId, id));
        if (entity == null) {
            throw new BusinessException(404, "仓库不存在");
        }
        return entity;
    }

    private WarehouseDtos.WarehouseView toWarehouseView(InvWarehouse entity) {
        return WarehouseDtos.WarehouseView.builder()
                .id(entity.getId())
                .warehouseCode(entity.getWarehouseCode())
                .warehouseName(entity.getWarehouseName())
                .legalEntityCode(entity.getLegalEntityCode())
                .status(entity.getStatus())
                .version(entity.getVersion())
                .build();
    }

    private WarehouseDtos.LocationView toLocationView(InvLocation entity) {
        return WarehouseDtos.LocationView.builder()
                .id(entity.getId())
                .warehouseId(entity.getWarehouseId())
                .locationCode(entity.getLocationCode())
                .locationName(entity.getLocationName())
                .status(entity.getStatus())
                .version(entity.getVersion())
                .build();
    }
}
