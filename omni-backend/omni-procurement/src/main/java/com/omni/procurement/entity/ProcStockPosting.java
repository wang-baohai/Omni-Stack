package com.omni.procurement.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.mqlog.posting.StockPostingProjection;

/** 采购收货与退货的本地库存及过账结果。 */
@TableName("proc_stock_posting")
public class ProcStockPosting extends StockPostingProjection {
}
