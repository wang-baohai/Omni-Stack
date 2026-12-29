package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcSerialConfig;
import com.omni.pricing.mapper.PrcSerialConfigMapper;
import com.omni.pricing.service.PricingSerialService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 运价业务流水号生成器服务实现（基于乐观锁版本号 CAS 重试，日切自动重置序号）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PricingSerialServiceImpl implements PricingSerialService {

    private static final int MAX_CAS_RETRIES = 8;

    private final PrcSerialConfigMapper serialConfigMapper;

    /** {@inheritDoc} */
    @Override
    public List<PrcSerialConfig> listConfigs() {
        return serialConfigMapper.selectList(new LambdaQueryWrapper<PrcSerialConfig>()
                .orderByAsc(PrcSerialConfig::getBizType));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrcSerialConfig saveConfig(Long id, PricingMasterDataDtos.SerialConfigSaveRequest request) {
        String bizType = upper(request.getBizType());
        Long dup = serialConfigMapper.selectCount(new LambdaQueryWrapper<PrcSerialConfig>()
                .eq(PrcSerialConfig::getBizType, bizType)
                .ne(id != null, PrcSerialConfig::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "流水号业务类型已存在: " + bizType);
        }

        PrcSerialConfig entity;
        if (id != null) {
            entity = serialConfigMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "流水号配置不存在");
            }
        } else {
            entity = new PrcSerialConfig();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
            entity.setCurrentDateKey("");
            entity.setCurrentSeq(0L);
        }
        entity.setBizType(bizType);
        entity.setPrefix(upper(request.getPrefix()));
        entity.setDatePattern(StringUtils.hasText(request.getDatePattern()) ? request.getDatePattern().trim() : "yyyyMMdd");
        entity.setSeqLength(request.getSeqLength() != null ? request.getSeqLength() : 4);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? upper(request.getStatus()) : "ACTIVE");

        if (id != null) {
            serialConfigMapper.updateById(entity);
        } else {
            serialConfigMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    public String nextSerial(String bizType) {
        String normalizedType = upper(bizType);
        for (int attempt = 1; attempt <= MAX_CAS_RETRIES; attempt++) {
            PrcSerialConfig config = serialConfigMapper.selectOne(new LambdaQueryWrapper<PrcSerialConfig>()
                    .eq(PrcSerialConfig::getBizType, normalizedType)
                    .eq(PrcSerialConfig::getStatus, "ACTIVE")
                    .last("LIMIT 1"));
            if (config == null) {
                throw new BusinessException(404, "未找到启用的流水号配置: " + normalizedType);
            }
            String pattern = StringUtils.hasText(config.getDatePattern()) ? config.getDatePattern() : "yyyyMMdd";
            String todayKey = LocalDate.now().format(DateTimeFormatter.ofPattern(pattern));
            long nextSeq = todayKey.equals(config.getCurrentDateKey())
                    ? (config.getCurrentSeq() != null ? config.getCurrentSeq() : 0L) + 1L
                    : 1L;
            config.setCurrentDateKey(todayKey);
            config.setCurrentSeq(nextSeq);

            if (serialConfigMapper.updateById(config) > 0) {
                int width = config.getSeqLength() != null && config.getSeqLength() > 0 ? config.getSeqLength() : 4;
                String seqStr = String.format("%0" + width + "d", nextSeq);
                return config.getPrefix() + todayKey + seqStr;
            }
            log.warn("流水号生成乐观锁重试: bizType={}, attempt={}", normalizedType, attempt);
        }
        throw new BusinessException(409, "流水号并发分配冲突，请重试: " + normalizedType);
    }

    private String upper(String val) {
        return val.trim().toUpperCase(Locale.ROOT);
    }
}
