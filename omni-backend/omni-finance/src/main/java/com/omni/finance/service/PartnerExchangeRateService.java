package com.omni.finance.service;

import com.omni.finance.dto.PartnerFinanceDtos;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 客商自定义汇率服务：CRUD、批量导入与生效汇率解析（客商自定义优先，未命中回退通用外币汇率）。
 *
 * @author Omni-Stack Team
 */
public interface PartnerExchangeRateService {

    /**
     * 查询客商自定义汇率。
     *
     * @param partnerId       伙伴 ID，可空
     * @param legalEntityCode 法人编码，可空
     * @return 汇率列表
     */
    List<PartnerFinanceDtos.FxRateVO> list(Long partnerId, String legalEntityCode);

    /** 新建客商自定义汇率。 */
    PartnerFinanceDtos.FxRateVO create(PartnerFinanceDtos.FxRateRequest request);

    /** 更新客商自定义汇率。 */
    PartnerFinanceDtos.FxRateVO update(Long id, PartnerFinanceDtos.FxRateRequest request);

    /** 批量导入客商自定义汇率（校验币种、正数汇率与期间不重叠）。 */
    PartnerFinanceDtos.FxRateImportResultVO importRates(PartnerFinanceDtos.FxRateImportRequest request);

    /**
     * 解析生效汇率：优先客商自定义汇率，未命中回退通用外币汇率。
     *
     * @param tenantId        租户 ID
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @param fromCurrency    源币种
     * @param toCurrency      目标币种
     * @param bizDate         业务日期
     * @return 生效汇率
     */
    BigDecimal resolveEffectiveRate(Long tenantId, String legalEntityCode, Long partnerId,
                                    String fromCurrency, String toCurrency, LocalDate bizDate);
}
