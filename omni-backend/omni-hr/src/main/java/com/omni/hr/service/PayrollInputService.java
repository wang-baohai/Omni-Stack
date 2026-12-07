package com.omni.hr.service;

import com.omni.hr.dto.HrDtos;
import com.omni.hr.dto.PayrollInputDtos;

import java.util.List;

/** HR 工资输入审阅与封存。 */
public interface PayrollInputService {
    /** 按法人及期间生成受权预览。 */
    PayrollInputDtos.Summary preview(String legalEntityCode, String period);

    /** 依实际审批引用封存审批时看到的摘要。 */
    PayrollInputDtos.Batch freeze(PayrollInputDtos.Freeze request);

    /** 读取当前法人及期间已经封存的批次。 */
    List<PayrollInputDtos.Batch> batches(String legalEntityCode, String period);

    /** 核对回执引用的已封存输入及其员工范围。旧入口允许省略该引用。 */
    void requireLinkedInput(HrDtos.PayrollImportRequest request);
}
