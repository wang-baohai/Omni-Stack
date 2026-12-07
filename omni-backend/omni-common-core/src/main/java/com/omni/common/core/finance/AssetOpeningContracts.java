package com.omni.common.core.finance;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/** 资产实物台账向固定资产会计提供的开账来源。 */
public final class AssetOpeningContracts {

    private AssetOpeningContracts() {
    }

    /** 已登记实物卡及其旧账来源。原值以十进制字符串传输。 */
    public record Card(Long tenantId, Long assetId, String assetNo, String assetName, String categoryCode,
                       String legalEntityCode, String currencyCode, LocalDate openingDate, String sourceSystem,
                       String sourceCardId, String sourceCardNo, String legacyRef, String originalCost)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
