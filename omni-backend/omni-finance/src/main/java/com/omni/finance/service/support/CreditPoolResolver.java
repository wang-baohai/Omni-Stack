package com.omni.finance.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.MasterPartnerInternalClient;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.mapper.FinCreditPoolMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 信控资金池路由器：按客商绑定与 creditPoolMode 定位唯一资金池。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreditPoolResolver {

    private final MasterPartnerInternalClient masterPartnerInternalClient;
    private final FinCreditPoolMapper poolMapper;

    /**
     * 查询客商在我方法人下的绑定（包含 creditPoolMode / creditGroupId）。
     *
     * @param tenantId        租户 ID
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @param roleCode        角色
     * @return 绑定；无绑定时返回 null
     */
    public MasterPartnerInternalClient.Binding binding(Long tenantId, String legalEntityCode,
                                                       Long partnerId, String roleCode) {
        R<MasterPartnerInternalClient.Binding> response;
        try {
            response = masterPartnerInternalClient.partnerLegalEntityBinding(
                    tenantId, tenantId, partnerId, legalEntityCode,
                    StringUtils.hasText(roleCode) ? roleCode : "CUSTOMER");
        } catch (Exception exception) {
            throw new BusinessException(503, "客商主数据绑定服务暂时不可用");
        }
        if (response == null || response.getCode() != 200) {
            throw new BusinessException(503, "客商主数据绑定服务返回异常");
        }
        return response.getData();
    }

    /**
     * 由绑定计算资金池唯一键（不抛异常，只做模式映射）。
     *
     * @param binding         客商绑定
     * @param legalEntityCode 法人编码
     * @param partnerId       伙伴 ID
     * @param currencyCode    币种
     * @return 资金池键
     */
    public PoolKey poolKey(MasterPartnerInternalClient.Binding binding, String legalEntityCode,
                           Long partnerId, String currencyCode) {
        String mode = StringUtils.hasText(binding.getCreditPoolMode())
                ? binding.getCreditPoolMode() : "ENTITY_SINGLE";
        String currency = currencyCode.trim().toUpperCase(Locale.ROOT);
        return switch (mode) {
            case "ENTITY_SHARED" -> new PoolKey("ENTITY_SHARED", "*", partnerId, 0L, currency);
            case "GROUP_SHARED" -> {
                if (binding.getCreditGroupId() == null) {
                    throw new BusinessException(409, "集团共享资金池缺少客商群组 ID");
                }
                yield new PoolKey("GROUP_SHARED", "*", 0L, binding.getCreditGroupId(), currency);
            }
            default -> new PoolKey("ENTITY_SINGLE", legalEntityCode, partnerId, 0L, currency);
        };
    }

    /**
     * 查找命中的资金池，不存在返回 null（用于存量客商优雅跳过）。
     *
     * @param tenantId        租户 ID
     * @param legalEntityCode 法人编码
     * @param partnerId       伙伴 ID
     * @param currencyCode    币种
     * @param roleCode        角色
     * @return 资金池或 null
     */
    public FinCreditPool findPool(Long tenantId, String legalEntityCode, Long partnerId,
                                  String currencyCode, String roleCode) {
        MasterPartnerInternalClient.Binding binding = binding(tenantId, legalEntityCode, partnerId, roleCode);
        if (binding == null || !binding.isBound()) {
            return null;
        }
        PoolKey key = poolKey(binding, legalEntityCode, partnerId, currencyCode);
        return poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId)
                .eq(FinCreditPool::getPoolScope, key.poolScope())
                .eq(FinCreditPool::getLegalEntityCode, key.legalEntityCode())
                .eq(FinCreditPool::getPartnerId, key.partnerId())
                .eq(FinCreditPool::getPartnerGroupId, key.partnerGroupId())
                .eq(FinCreditPool::getCurrencyCode, key.currencyCode())
                .eq(FinCreditPool::getStatus, 1)
                .last("LIMIT 1"));
    }

    /**
     * 查找必须存在的资金池。
     *
     * @param tenantId        租户 ID
     * @param legalEntityCode 法人编码
     * @param partnerId       伙伴 ID
     * @param currencyCode    币种
     * @param roleCode        角色
     * @return 资金池
     */
    public FinCreditPool requirePool(Long tenantId, String legalEntityCode, Long partnerId,
                                     String currencyCode, String roleCode) {
        MasterPartnerInternalClient.Binding binding = binding(tenantId, legalEntityCode, partnerId, roleCode);
        if (binding == null || !binding.isBound()) {
            throw new BusinessException(409, "CREDIT_BINDING_NOT_FOUND:" + partnerId + ":" + legalEntityCode);
        }
        PoolKey key = poolKey(binding, legalEntityCode, partnerId, currencyCode);
        FinCreditPool pool = poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId)
                .eq(FinCreditPool::getPoolScope, key.poolScope())
                .eq(FinCreditPool::getLegalEntityCode, key.legalEntityCode())
                .eq(FinCreditPool::getPartnerId, key.partnerId())
                .eq(FinCreditPool::getPartnerGroupId, key.partnerGroupId())
                .eq(FinCreditPool::getCurrencyCode, key.currencyCode())
                .eq(FinCreditPool::getStatus, 1)
                .last("LIMIT 1"));
        if (pool == null) {
            throw new BusinessException(409, "CREDIT_POOL_NOT_FOUND:" + partnerId + ":" + legalEntityCode);
        }
        return pool;
    }

    /**
     * 资金池唯一键。
     *
     * @param poolScope        池作用域
     * @param legalEntityCode  法人编码
     * @param partnerId        伙伴 ID
     * @param partnerGroupId   群组 ID
     * @param currencyCode     币种
     */
    public record PoolKey(String poolScope, String legalEntityCode, Long partnerId,
                          Long partnerGroupId, String currencyCode) {
    }
}
