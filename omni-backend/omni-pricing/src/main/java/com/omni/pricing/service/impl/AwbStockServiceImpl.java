package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.domain.AwbMod7Validator;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAwbStockRange;
import com.omni.pricing.mapper.PrcAwbStockRangeMapper;
import com.omni.pricing.service.AwbStockService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;

/**
 * 112 运单票证池服务实现（号段防重叠与代理归属/DI 校验）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class AwbStockServiceImpl implements AwbStockService {

    private final PrcAwbStockRangeMapper stockRangeMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<PrcAwbStockRange> pageRanges(int pageNum, int pageSize, String agentSixCode, String di, String status) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 200);
        LambdaQueryWrapper<PrcAwbStockRange> wrapper = buildListWrapper(agentSixCode, di, status);
        Page<PrcAwbStockRange> page = stockRangeMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), safePageSize, safePageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<PrcAwbStockRange> listRanges(String agentSixCode, String di) {
        return stockRangeMapper.selectList(buildListWrapper(agentSixCode, di, null));
    }

    private LambdaQueryWrapper<PrcAwbStockRange> buildListWrapper(String agentSixCode, String di, String status) {
        LambdaQueryWrapper<PrcAwbStockRange> wrapper = new LambdaQueryWrapper<PrcAwbStockRange>()
                .orderByAsc(PrcAwbStockRange::getAwbPrefix, PrcAwbStockRange::getTicketFrom);
        if (StringUtils.hasText(agentSixCode)) {
            wrapper.eq(PrcAwbStockRange::getAgentSixCode, agentSixCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(di)) {
            wrapper.eq(PrcAwbStockRange::getDi, di.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(PrcAwbStockRange::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        return wrapper;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcAwbStockRange saveRange(Long id, PricingDtos.AwbStockRangeSaveRequest request) {
        if (request.getTicketTo() < request.getTicketFrom()) {
            throw new BusinessException(400, "结束票号不能小于起始票号");
        }
        String prefix = request.getAwbPrefix().trim();
        Long overlapCount = stockRangeMapper.selectCount(new LambdaQueryWrapper<PrcAwbStockRange>()
                .eq(PrcAwbStockRange::getAwbPrefix, prefix)
                .le(PrcAwbStockRange::getTicketFrom, request.getTicketTo())
                .ge(PrcAwbStockRange::getTicketTo, request.getTicketFrom())
                .ne(id != null, PrcAwbStockRange::getId, id));
        if (overlapCount != null && overlapCount > 0) {
            throw new BusinessException(409, "运单票证号段与已有号段存在重叠: " + prefix + "-" + request.getTicketFrom() + "~" + request.getTicketTo());
        }

        PrcAwbStockRange entity;
        if (id != null) {
            entity = stockRangeMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "票证号段不存在");
            }
        } else {
            entity = new PrcAwbStockRange();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAwbPrefix(prefix);
        entity.setTicketFrom(request.getTicketFrom());
        entity.setTicketTo(request.getTicketTo());
        entity.setAgentSixCode(request.getAgentSixCode().trim().toUpperCase(Locale.ROOT));
        entity.setIataCode(StringUtils.hasText(request.getIataCode()) ? request.getIataCode().trim() : null);
        entity.setDi(request.getDi().trim().toUpperCase(Locale.ROOT));
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim().toUpperCase(Locale.ROOT) : "ACTIVE");
        if (id != null) {
            stockRangeMapper.updateById(entity);
        } else {
            stockRangeMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRange(Long id) {
        if (stockRangeMapper.selectById(id) == null) {
            throw new BusinessException(404, "票证号段不存在");
        }
        stockRangeMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public PricingDtos.AwbValidateResult validateAwb(PricingDtos.AwbValidateRequest request) {
        int serial7 = AwbMod7Validator.requireValidSerial7(request.getAwbNo());
        String prefix = request.getAwbPrefix().trim();
        PrcAwbStockRange range = stockRangeMapper.selectOne(new LambdaQueryWrapper<PrcAwbStockRange>()
                .eq(PrcAwbStockRange::getAwbPrefix, prefix)
                .le(PrcAwbStockRange::getTicketFrom, serial7)
                .ge(PrcAwbStockRange::getTicketTo, serial7)
                .last("LIMIT 1"));
        if (range == null) {
            throw new BusinessException(400, "运单号不在已发放有效票证号段内: " + prefix + "-" + request.getAwbNo());
        }
        if (!"ACTIVE".equalsIgnoreCase(range.getStatus())) {
            throw new BusinessException(400, "运单所属票证号段已冻结，禁止使用");
        }
        String reqAgent = request.getAgentSixCode().trim().toUpperCase(Locale.ROOT);
        boolean agentMatch = reqAgent.equalsIgnoreCase(range.getAgentSixCode())
                || (StringUtils.hasText(request.getIataCode()) && request.getIataCode().trim().equalsIgnoreCase(range.getIataCode()));
        if (!agentMatch) {
            throw new BusinessException(403, "运单票证归属代理不匹配，禁止越权使用");
        }
        if (!request.getDi().trim().equalsIgnoreCase(range.getDi())) {
            throw new BusinessException(400, "运单票证国内/国际属性(DI)与订舱航线不一致");
        }
        return new PricingDtos.AwbValidateResult(true, prefix, request.getAwbNo().trim(),
                range.getAgentSixCode(), "112 运单票证校验通过");
    }
}
