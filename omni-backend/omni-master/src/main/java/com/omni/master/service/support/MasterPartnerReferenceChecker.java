package com.omni.master.service.support;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.master.client.FinanceInternalClient;
import com.omni.master.client.SalesInternalClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 伙伴下游引用校验器：聚合销售在途单据与财务未清应收数量。
 * <p>下游不可用时返回 503（失败关闭），避免在无法确认引用的情况下误停用伙伴。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MasterPartnerReferenceChecker {

    private final SalesInternalClient salesInternalClient;
    private final FinanceInternalClient financeInternalClient;

    /**
     * 统计伙伴在销售与财务侧的在途引用总数。
     *
     * @param tenantId  租户 ID
     * @param partnerId 伙伴 ID
     * @return 引用总数
     */
    public long countActiveReferences(Long tenantId, Long partnerId) {
        long orders = countSalesOrders(tenantId, partnerId);
        long receivables = countOpenReceivables(tenantId, partnerId);
        log.info("伙伴下游引用校验完成: tenantId={}, partnerId={}, orders={}, receivables={}",
                tenantId, partnerId, orders, receivables);
        return orders + receivables;
    }

    private long countSalesOrders(Long tenantId, Long partnerId) {
        R<Long> response;
        try {
            response = salesInternalClient.activeOrderCountByPartner(tenantId, tenantId, partnerId);
        } catch (FeignException exception) {
            throw new BusinessException(503, "销售在途单据校验服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "销售在途单据校验服务返回异常");
        }
        return response.getData();
    }

    private long countOpenReceivables(Long tenantId, Long partnerId) {
        R<Long> response;
        try {
            response = financeInternalClient.openArCountByPartner(tenantId, tenantId, partnerId);
        } catch (FeignException exception) {
            throw new BusinessException(503, "财务未清应收校验服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "财务未清应收校验服务返回异常");
        }
        return response.getData();
    }
}
