-- 运价协议发布审批与已发布协议删除审批 BPMN 模型种子（幂等）。
INSERT IGNORE INTO wf_process_model (tenant_id, model_key, model_name, category, status, create_by) VALUES
    (1, 'cargo-pricing-agreement-approval', '运价协议发布审批', 'PRICING_AGREEMENT', 1, 'system'),
    (1, 'cargo-pricing-agreement-delete',   '已发布运价协议删除审批', 'PRICING_AGREEMENT_DELETE', 1, 'system');

INSERT IGNORE INTO wf_process_model_version (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT m.tenant_id, m.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_pricing_agreement" targetNamespace="cargo-pricing-agreement">
  <process id="cargo-pricing-agreement-approval" name="运价协议发布审批" isExecutable="true">
    <startEvent id="start" name="提交运价协议" flowable:initiator="initiator" />
    <userTask id="approve-agreement" name="运价主管审批发布" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"CARGO_CONTROLLER","anchorType":"ABSOLUTE_UNIT","anchorParams":{"unitIds":[1]},"scopeMode":"SAME_UNIT","fallbackStrategy":"ASSIGN_ADMIN","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="decision" name="审批结论" default="flow-reject" />
    <endEvent id="approved" name="同意发布" />
    <endEvent id="rejected" name="驳回草稿" />
    <sequenceFlow id="flow-start" sourceRef="start" targetRef="approve-agreement" />
    <sequenceFlow id="flow-check" sourceRef="approve-agreement" targetRef="decision" />
    <sequenceFlow id="flow-approve" sourceRef="decision" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="decision" targetRef="rejected" />
  </process>
</definitions>', '{}'
FROM wf_process_model m
WHERE m.tenant_id = 1 AND m.model_key = 'cargo-pricing-agreement-approval'
  AND m.current_draft_version_id IS NULL AND m.current_published_version_id IS NULL;

INSERT IGNORE INTO wf_process_model_version (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT m.tenant_id, m.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_pricing_agreement_delete" targetNamespace="cargo-pricing-agreement-delete">
  <process id="cargo-pricing-agreement-delete" name="已发布运价协议删除审批" isExecutable="true">
    <startEvent id="start" name="提交删除申请" flowable:initiator="initiator" />
    <userTask id="approve-delete" name="运价主管审批删除" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"CARGO_CONTROLLER","anchorType":"ABSOLUTE_UNIT","anchorParams":{"unitIds":[1]},"scopeMode":"SAME_UNIT","fallbackStrategy":"ASSIGN_ADMIN","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="decision" name="审批结论" default="flow-reject" />
    <endEvent id="approved" name="同意删除" />
    <endEvent id="rejected" name="驳回删除" />
    <sequenceFlow id="flow-start" sourceRef="start" targetRef="approve-delete" />
    <sequenceFlow id="flow-check" sourceRef="approve-delete" targetRef="decision" />
    <sequenceFlow id="flow-approve" sourceRef="decision" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="decision" targetRef="rejected" />
  </process>
</definitions>', '{}'
FROM wf_process_model m
WHERE m.tenant_id = 1 AND m.model_key = 'cargo-pricing-agreement-delete'
  AND m.current_draft_version_id IS NULL AND m.current_published_version_id IS NULL;

UPDATE wf_process_model m
JOIN wf_process_model_version v ON v.model_id = m.id AND v.tenant_id = m.tenant_id AND v.version = 1 AND v.status = 'DRAFT'
SET m.current_draft_version_id = v.id
WHERE m.tenant_id = 1 AND m.model_key IN ('cargo-pricing-agreement-approval', 'cargo-pricing-agreement-delete')
  AND m.current_draft_version_id IS NULL AND m.current_published_version_id IS NULL;
