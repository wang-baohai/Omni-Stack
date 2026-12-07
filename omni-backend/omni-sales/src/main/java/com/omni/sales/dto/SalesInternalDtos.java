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
}
