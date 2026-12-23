-- BP-MDM-2026 WP-BP-05-S01：信控临时额度审批模型（自然键幂等）
INSERT IGNORE INTO wf_process_model (tenant_id, model_key, model_name, category, status, create_by)
VALUES (1, 'credit_temp_limit_approval', '信控临时额度审批', 'credit_limit', 1, 'system');

INSERT IGNORE INTO wf_process_model_version
    (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT model.tenant_id, model.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_credit_limit" targetNamespace="credit-limit">
  <process id="credit_temp_limit_approval" name="信控临时额度审批" isExecutable="true">
    <startEvent id="submit" name="提交信控额度调整申请" flowable:initiator="initiator" />
    <userTask id="approve-credit" name="信控额度审批" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"PROCUREMENT_MANAGER","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId" />
    </userTask>
    <exclusiveGateway id="credit-result" name="审批结果" default="flow-reject" />
    <endEvent id="approved" name="额度调整通过" />
    <endEvent id="rejected" name="额度调整驳回" />
    <sequenceFlow id="flow-submit" sourceRef="submit" targetRef="approve-credit" />
    <sequenceFlow id="flow-decide" sourceRef="approve-credit" targetRef="credit-result" />
    <sequenceFlow id="flow-approve" sourceRef="credit-result" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="credit-result" targetRef="rejected" />
  </process>
</definitions>', '{}'
FROM wf_process_model model
WHERE model.tenant_id = 1 AND model.model_key = 'credit_temp_limit_approval'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;

UPDATE wf_process_model model
JOIN wf_process_model_version version ON version.model_id = model.id AND version.tenant_id = model.tenant_id
  AND version.version = 1 AND version.status = 'DRAFT'
SET model.current_draft_version_id = version.id
WHERE model.tenant_id = 1 AND model.model_key = 'credit_temp_limit_approval'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;
