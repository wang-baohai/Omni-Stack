package com.omni.finance.service;

import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.ProjectFinanceDtos.AdvancePayRequest;
import com.omni.finance.dto.ProjectFinanceDtos.PaymentDocument;
import com.omni.finance.dto.ProjectFinanceDtos.PaymentSubmitRequest;
import com.omni.finance.dto.ProjectFinanceDtos.PaymentView;

import java.util.List;

/** 项目借支及报销出款的审批、执行和可追溯查询。 */
public interface ProjectPaymentService {

    /** 冻结已核准原单的实际应付金额，提交或接续固定流程。 */
    PaymentView submit(PaymentDocument document, Long documentId, PaymentSubmitRequest request);

    /** 独立出纳按批准金额登记出账。历史借支原回单查询交由既有借支接口返回。 */
    PaymentView confirm(PaymentDocument document, Long documentId, AdvancePayRequest request);

    /** 按项目查询有权访问的付款及其最新审批。 */
    List<PaymentView> list(Long projectId);

    /** 处理真实 Workflow 回执，不触发现金写入。 */
    void complete(WorkflowStartClient.ProcessCompletedEvent event);
}
