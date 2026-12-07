-- 专用休假模型通过 Workflow 的正式发布入口生成执行版本。
INSERT IGNORE INTO wf_process_model (tenant_id, model_key, model_name, category, status, create_by)
VALUES (1, 'erp-hr-leave-approval', 'ERP休假审批', 'ERP_HR_LEAVE', 1, 'system');

INSERT IGNORE INTO wf_process_model_version
    (tenant_id, model_id, version, status, bpmn_xml, designer_json)
SELECT model.tenant_id, model.id, 1, 'DRAFT',
'<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xmlns:flowable="http://flowable.org/bpmn"
  xmlns:omni="http://omni.com/workflow"
  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
  id="Definitions_erp_hr_leave" targetNamespace="erp-hr-leave">
  <process id="erp-hr-leave-approval" name="ERP休假审批" isExecutable="true">
    <startEvent id="submit" name="提交休假申请" flowable:initiator="initiator" />
    <userTask id="approve-leave" name="审批休假" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"ERP_LEAVE_HR","anchorType":"ABSOLUTE_UNIT","anchorParams":{"source":"HR_EMPLOYMENT","managerRole":"ERP_LEAVE_MANAGER"},"scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="leave-result" name="审批结果" default="flow-reject" />
    <endEvent id="approved" name="同意休假" />
    <endEvent id="rejected" name="驳回申请" />
    <sequenceFlow id="flow-submit" sourceRef="submit" targetRef="approve-leave" />
    <sequenceFlow id="flow-decide" sourceRef="approve-leave" targetRef="leave-result" />
    <sequenceFlow id="flow-approve" sourceRef="leave-result" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="leave-result" targetRef="rejected" />
  </process>
  <bpmndi:BPMNDiagram id="leave-diagram">
    <bpmndi:BPMNPlane id="leave-plane" bpmnElement="erp-hr-leave-approval">
      <bpmndi:BPMNShape id="submit-shape" bpmnElement="submit"><dc:Bounds x="120" y="122" width="36" height="36" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="approve-shape" bpmnElement="approve-leave"><dc:Bounds x="218" y="100" width="114" height="80" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="result-shape" bpmnElement="leave-result" isMarkerVisible="true"><dc:Bounds x="410" y="115" width="50" height="50" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="approved-shape" bpmnElement="approved"><dc:Bounds x="540" y="122" width="36" height="36" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="rejected-shape" bpmnElement="rejected"><dc:Bounds x="540" y="216" width="36" height="36" /></bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="submit-edge" bpmnElement="flow-submit"><di:waypoint x="156" y="140"/><di:waypoint x="218" y="140"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="decide-edge" bpmnElement="flow-decide"><di:waypoint x="332" y="140"/><di:waypoint x="410" y="140"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="approve-edge" bpmnElement="flow-approve"><di:waypoint x="460" y="140"/><di:waypoint x="540" y="140"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="reject-edge" bpmnElement="flow-reject"><di:waypoint x="435" y="165"/><di:waypoint x="435" y="234"/><di:waypoint x="540" y="234"/></bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</definitions>', '{}'
FROM wf_process_model model
WHERE model.tenant_id = 1 AND model.model_key = 'erp-hr-leave-approval'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;

UPDATE wf_process_model model
JOIN wf_process_model_version version ON version.model_id = model.id AND version.tenant_id = model.tenant_id
  AND version.version = 1 AND version.status = 'DRAFT'
SET model.current_draft_version_id = version.id
WHERE model.tenant_id = 1 AND model.model_key = 'erp-hr-leave-approval'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;
