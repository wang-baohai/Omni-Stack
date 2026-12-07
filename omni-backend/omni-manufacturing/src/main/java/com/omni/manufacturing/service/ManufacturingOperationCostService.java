package com.omni.manufacturing.service;

import com.omni.manufacturing.entity.ManufacturingCostCollection;
import com.omni.manufacturing.entity.ManufacturingWoOperation;
import com.omni.manufacturing.entity.ManufacturingWorkOrder;

import java.time.LocalDate;

/** 工序成本冻结和按原动作恢复。 */
public interface ManufacturingOperationCostService {

    /** 随工序确认登记成本，提交后按适用费率过账。 */
    void record(ManufacturingWorkOrder order, ManufacturingWoOperation operation, LocalDate businessDate);

    /** 在当前工单范围内恢复缺费率或待过账的原成本动作。 */
    ManufacturingCostCollection retry(ManufacturingWorkOrder order, Long collectionId);
}
