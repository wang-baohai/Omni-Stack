package com.omni.sales.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * Sales 内部订单与履约视图。
 *
 * @author Omni-Stack Team
 */
@Data
public class SalesInternalDtos implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    private SalesDtos.OrderView order;
    private List<FulfillmentDtos.FulfillmentView> fulfillments;

    /** 已确认未全额开票订单净额汇总。 */
    @Data
    public static class OpenUnbilledSummary implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 未开票净额（十进制字符串）。 */
        private String totalAmount;
        /** 订单数量。 */
        private int orderCount;
    }
}
