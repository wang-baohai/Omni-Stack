package com.omni.sales.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.mqlog.posting.StockPostingProjection;

/** 销售履约的本地库存及过账结果。 */
@TableName("sal_stock_posting")
public class SalStockPosting extends StockPostingProjection {
}
