package com.omni.sales.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 销售未履约需求 DTO。
 *
 * @author Omni-Stack Team
 */
public final class SalesDemandDtos {

    private SalesDemandDtos() {
    }

    /** 未履约需求行。 */
    @Data
    public static class DemandLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String legalEntityCode;
        private String orderNo;
        private Long skuId;
        private String skuCode;
        private String skuName;
        private String unit;
        private String remainingQty;
        private String dueDate;
    }

    /** 需求集合。 */
    @Data
    public static class DemandView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String fromDate;
        private String toDate;
        private List<DemandLine> lines;
    }
}
