-- BP-MDM-2026 返修：前向修复 3 个审批流程 BPMN（补齐驳回网关/rejected 结束事件、<completionCondition>、专职审批角色与无冲突流程变量 partnerApprovalMode）

-- 1. partner_onboarding_two_stage：两阶段客商准入审批（资质审 -> 驳回网关 -> 是否需要财务审 -> 财务审 -> 驳回网关）
INSERT INTO wf_process_model_version
    (tenant_id, model_id, version, status, bpmn_xml, designer_json, xml_sha256, create_time, update_time)
SELECT model.tenant_id,
       model.id,
       (SELECT COALESCE(MAX(v.version), 0) + 1 FROM wf_process_model_version v WHERE v.model_id = model.id),
       'DRAFT',
       xml_src.bpmn_xml,
       '{}',
       LOWER(SHA2(xml_src.bpmn_xml, 256)),
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP
FROM wf_process_model model
JOIN (
    SELECT '<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_partner_onboarding" targetNamespace="partner-onboarding">
  <process id="partner_onboarding_two_stage" name="客商准入两阶段审批" isExecutable="true">
    <startEvent id="submit" name="提交准入申请" flowable:initiator="initiator" />
    <userTask id="qualification-review" name="业务资质审核" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"PARTNER_QUALIFICATION_APPROVER","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="qualification-result" name="资质审核结果" default="flow-qual-reject" />
    <exclusiveGateway id="finance-gateway" name="是否需要财务审" default="flow-skip-finance" />
    <userTask id="finance-review" name="财务核算审核（补录财务编码/付款条件）" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"PARTNER_FINANCE_APPROVER","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="finance-result" name="财务审核结果" default="flow-finance-reject" />
    <endEvent id="approved" name="准入通过" />
    <endEvent id="rejected" name="准入驳回" />
    <sequenceFlow id="flow-submit" sourceRef="submit" targetRef="qualification-review" />
    <sequenceFlow id="flow-qual-decide" sourceRef="qualification-review" targetRef="qualification-result" />
    <sequenceFlow id="flow-qual-approve" sourceRef="qualification-result" targetRef="finance-gateway">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-qual-reject" sourceRef="qualification-result" targetRef="rejected" />
    <sequenceFlow id="flow-finance" sourceRef="finance-gateway" targetRef="finance-review">
      <conditionExpression xsi:type="tFormalExpression">${partnerApprovalMode == "TWO_STAGE"}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-skip-finance" sourceRef="finance-gateway" targetRef="approved" />
    <sequenceFlow id="flow-finance-decide" sourceRef="finance-review" targetRef="finance-result" />
    <sequenceFlow id="flow-finance-approve" sourceRef="finance-result" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-finance-reject" sourceRef="finance-result" targetRef="rejected" />
  </process>
</definitions>' AS bpmn_xml
) xml_src
WHERE model.tenant_id = 1 AND model.model_key = 'partner_onboarding_two_stage'
  AND NOT EXISTS (
      SELECT 1 FROM wf_process_model_version v
      WHERE v.model_id = model.id AND v.bpmn_xml LIKE '%PARTNER_QUALIFICATION_APPROVER%'
        AND v.bpmn_xml LIKE '%completionCondition%' AND v.bpmn_xml LIKE '%qualification-result%'
  );

-- 2. partner_change_approval：客商敏感变更审批
INSERT INTO wf_process_model_version
    (tenant_id, model_id, version, status, bpmn_xml, designer_json, xml_sha256, create_time, update_time)
SELECT model.tenant_id,
       model.id,
       (SELECT COALESCE(MAX(v.version), 0) + 1 FROM wf_process_model_version v WHERE v.model_id = model.id),
       'DRAFT',
       xml_src.bpmn_xml,
       '{}',
       LOWER(SHA2(xml_src.bpmn_xml, 256)),
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP
FROM wf_process_model model
JOIN (
    SELECT '<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  id="Definitions_partner_change" targetNamespace="partner-change">
  <process id="partner_change_approval" name="客商敏感变更审批" isExecutable="true">
    <startEvent id="submit" name="提交敏感变更申请" flowable:initiator="initiator" />
    <userTask id="approve-change" name="敏感变更审批（更名/税号/开票银行）" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"PARTNER_QUALIFICATION_APPROVER","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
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
</definitions>' AS bpmn_xml
) xml_src
WHERE model.tenant_id = 1 AND model.model_key = 'partner_change_approval'
  AND NOT EXISTS (
      SELECT 1 FROM wf_process_model_version v
      WHERE v.model_id = model.id AND v.bpmn_xml LIKE '%PARTNER_QUALIFICATION_APPROVER%'
        AND v.bpmn_xml LIKE '%completionCondition%'
  );

-- 3. credit_temp_limit_approval：信控临时额度审批
INSERT INTO wf_process_model_version
    (tenant_id, model_id, version, status, bpmn_xml, designer_json, xml_sha256, create_time, update_time)
SELECT model.tenant_id,
       model.id,
       (SELECT COALESCE(MAX(v.version), 0) + 1 FROM wf_process_model_version v WHERE v.model_id = model.id),
       'DRAFT',
       xml_src.bpmn_xml,
       '{}',
       LOWER(SHA2(xml_src.bpmn_xml, 256)),
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP
FROM wf_process_model model
JOIN (
    SELECT '<?xml version="1.0" encoding="UTF-8"?>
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
        <omni:assignment>{"roleCode":"CREDIT_LIMIT_APPROVER","anchorType":"START_USER_PRIMARY_UNIT","anchorParams":{},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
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
</definitions>' AS bpmn_xml
) xml_src
WHERE model.tenant_id = 1 AND model.model_key = 'credit_temp_limit_approval'
  AND NOT EXISTS (
      SELECT 1 FROM wf_process_model_version v
      WHERE v.model_id = model.id AND v.bpmn_xml LIKE '%CREDIT_LIMIT_APPROVER%'
        AND v.bpmn_xml LIKE '%completionCondition%'
  );

-- 4. 指向最新草稿版本并归档遗留旧草稿
UPDATE wf_process_model model
JOIN wf_process_model_version latest
  ON latest.model_id = model.id AND latest.tenant_id = model.tenant_id
 AND latest.version = (SELECT MAX(v2.version) FROM wf_process_model_version v2 WHERE v2.model_id = model.id)
SET model.current_draft_version_id = latest.id
WHERE model.tenant_id = 1
  AND model.model_key IN ('partner_onboarding_two_stage', 'partner_change_approval', 'credit_temp_limit_approval')
  AND latest.status = 'DRAFT';

UPDATE wf_process_model_version old_draft
JOIN wf_process_model model
  ON model.id = old_draft.model_id AND model.tenant_id = old_draft.tenant_id
SET old_draft.status = 'ARCHIVED'
WHERE model.tenant_id = 1
  AND model.model_key IN ('partner_onboarding_two_stage', 'partner_change_approval', 'credit_temp_limit_approval')
  AND old_draft.status = 'DRAFT'
  AND old_draft.id <> model.current_draft_version_id;
