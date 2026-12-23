-- BP-MDM-2026 WP-BP-03-S02：客商两阶段准入审批与敏感变更审批模型（自然键幂等）
INSERT IGNORE INTO wf_process_model (tenant_id, model_key, model_name, category, status, create_by)
VALUES (1, 'partner_onboarding_two_stage', '客商准入两阶段审批', 'partner_onboarding', 1, 'system');

INSERT IGNORE INTO wf_process_model_version
    (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT model.tenant_id, model.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_partner_onboarding" targetNamespace="partner-onboarding">
  <process id="partner_onboarding_two_stage" name="客商准入两阶段审批" isExecutable="true">
    <startEvent id="submit" name="提交准入申请" flowable:initiator="initiator" />
    <userTask id="qualification-review" name="业务资质审核">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"SUPER_ADMIN","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
    </userTask>
    <exclusiveGateway id="finance-gateway" name="是否需要财务审" default="flow-skip-finance" />
    <userTask id="finance-review" name="财务核算审核（补录财务编码/付款条件）">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"SUPER_ADMIN","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
    </userTask>
    <endEvent id="approved" name="准入通过" />
    <sequenceFlow id="flow-submit" sourceRef="submit" targetRef="qualification-review" />
    <sequenceFlow id="flow-qualified" sourceRef="qualification-review" targetRef="finance-gateway" />
    <sequenceFlow id="flow-finance" sourceRef="finance-gateway" targetRef="finance-review">
      <conditionExpression xsi:type="tFormalExpression">${approvalMode == "TWO_STAGE"}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-skip-finance" sourceRef="finance-gateway" targetRef="approved" />
    <sequenceFlow id="flow-finance-done" sourceRef="finance-review" targetRef="approved" />
  </process>
</definitions>', '{}'
FROM wf_process_model model
WHERE model.tenant_id = 1 AND model.model_key = 'partner_onboarding_two_stage'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;

UPDATE wf_process_model model
JOIN wf_process_model_version version ON version.model_id = model.id AND version.tenant_id = model.tenant_id
  AND version.version = 1 AND version.status = 'DRAFT'
SET model.current_draft_version_id = version.id
WHERE model.tenant_id = 1 AND model.model_key = 'partner_onboarding_two_stage'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;

INSERT IGNORE INTO wf_process_model (tenant_id, model_key, model_name, category, status, create_by)
VALUES (1, 'partner_change_approval', '客商敏感变更审批', 'partner_change', 1, 'system');

INSERT IGNORE INTO wf_process_model_version
    (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT model.tenant_id, model.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_partner_change" targetNamespace="partner-change">
  <process id="partner_change_approval" name="客商敏感变更审批" isExecutable="true">
    <startEvent id="submit" name="提交敏感变更申请" flowable:initiator="initiator" />
    <userTask id="approve-change" name="敏感变更审批（更名/税号/开票银行）">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"SUPER_ADMIN","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
    </userTask>
    <exclusiveGateway id="change-result" name="审批结果" default="flow-reject" />
    <endEvent id="approved" name="变更通过" />
    <endEvent id="rejected" name="变更驳回" />
    <sequenceFlow id="flow-submit" sourceRef="submit" targetRef="approve-change" />
    <sequenceFlow id="flow-decide" sourceRef="approve-change" targetRef="change-result" />
    <sequenceFlow id="flow-approve" sourceRef="change-result" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="change-result" targetRef="rejected" />
  </process>
</definitions>', '{}'
FROM wf_process_model model
WHERE model.tenant_id = 1 AND model.model_key = 'partner_change_approval'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;

UPDATE wf_process_model model
JOIN wf_process_model_version version ON version.model_id = model.id AND version.tenant_id = model.tenant_id
  AND version.version = 1 AND version.status = 'DRAFT'
SET model.current_draft_version_id = version.id
WHERE model.tenant_id = 1 AND model.model_key = 'partner_change_approval'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;
