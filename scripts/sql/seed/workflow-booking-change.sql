-- 订舱变更审批与舱位预设开关审批 BPMN 模型种子（幂等）。
INSERT IGNORE INTO wf_process_model (tenant_id, model_key, model_name, category, status, create_by) VALUES
    (1, 'cargo-booking-change-approval', '航空订舱变更审批', 'BOOKING_CHANGE', 1, 'system'),
    (1, 'cargo-space-preset-approval',   '舱位预设开关审批', 'SPACE_PRESET_SWITCH', 1, 'system');

INSERT IGNORE INTO wf_process_model_version (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT m.tenant_id, m.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_booking_change" targetNamespace="cargo-booking-change">
  <process id="cargo-booking-change-approval" name="航空订舱变更审批" isExecutable="true">
    <startEvent id="start" name="提交订舱变更" flowable:initiator="initiator" />
    <userTask id="approve-change" name="吨控审批订舱变更" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"CARGO_CONTROLLER","anchorType":"TENANT","anchorParams":{},"scopeMode":"UNIT_AND_BELOW","fallbackStrategy":"TENANT_ROLE","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="decision" name="审批结论" default="flow-reject" />
    <endEvent id="approved" name="同意变更" />
    <endEvent id="rejected" name="驳回变更" />
    <sequenceFlow id="flow-start" sourceRef="start" targetRef="approve-change" />
    <sequenceFlow id="flow-check" sourceRef="approve-change" targetRef="decision" />
    <sequenceFlow id="flow-approve" sourceRef="decision" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="decision" targetRef="rejected" />
  </process>
</definitions>', '{}'
FROM wf_process_model m
WHERE m.tenant_id = 1 AND m.model_key = 'cargo-booking-change-approval'
  AND m.current_draft_version_id IS NULL AND m.current_published_version_id IS NULL;

INSERT IGNORE INTO wf_process_model_version (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT m.tenant_id, m.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_space_preset" targetNamespace="cargo-space-preset">
  <process id="cargo-space-preset-approval" name="舱位预设开关审批" isExecutable="true">
    <startEvent id="start" name="提交舱位预设" flowable:initiator="initiator" />
    <userTask id="approve-preset" name="审批舱位预设开关" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"CARGO_CONTROLLER","anchorType":"TENANT","anchorParams":{},"scopeMode":"UNIT_AND_BELOW","fallbackStrategy":"TENANT_ROLE","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="decision" name="审批结论" default="flow-reject" />
    <endEvent id="approved" name="同意生效" />
    <endEvent id="rejected" name="驳回预设" />
    <sequenceFlow id="flow-start" sourceRef="start" targetRef="approve-preset" />
    <sequenceFlow id="flow-check" sourceRef="approve-preset" targetRef="decision" />
    <sequenceFlow id="flow-approve" sourceRef="decision" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="decision" targetRef="rejected" />
  </process>
</definitions>', '{}'
FROM wf_process_model m
WHERE m.tenant_id = 1 AND m.model_key = 'cargo-space-preset-approval'
  AND m.current_draft_version_id IS NULL AND m.current_published_version_id IS NULL;

UPDATE wf_process_model m
JOIN wf_process_model_version v ON v.model_id = m.id AND v.tenant_id = m.tenant_id AND v.version = 1 AND v.status = 'DRAFT'
SET m.current_draft_version_id = v.id
WHERE m.tenant_id = 1 AND m.model_key IN ('cargo-booking-change-approval', 'cargo-space-preset-approval')
  AND m.current_draft_version_id IS NULL AND m.current_published_version_id IS NULL;
