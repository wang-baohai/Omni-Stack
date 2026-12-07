-- 盘点差异处置模型通过 Workflow 的正式发布入口生成执行版本。
INSERT IGNORE INTO wf_process_model (tenant_id, model_key, model_name, category, status, create_by)
VALUES (1, 'erp-stocktake-resolution', 'ERP盘点差异处置审批', 'ERP_STOCKTAKE_RESOLUTION', 1, 'system');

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
  id="Definitions_erp_stocktake_resolution" targetNamespace="erp-stocktake-resolution">
  <process id="erp-stocktake-resolution" name="ERP盘点差异处置审批" isExecutable="true">
    <startEvent id="submit" name="提交盘点处置" flowable:initiator="initiator" />
    <userTask id="approve-stocktake" name="审批盘点处置" flowable:assignee="${userId}">
      <extensionElements>
        <flowable:executionListener event="start" delegateExpression="${scopedRoleAssignmentListener}" />
        <omni:assignment>{"roleCode":"ERP_STOCKTAKE_APPROVER","anchorType":"START_USER_PRIMARY_UNIT","scopeMode":"SAME_UNIT","fallbackStrategy":"ERROR","approvalMode":"ANY"}</omni:assignment>
      </extensionElements>
      <multiInstanceLoopCharacteristics isSequential="false" flowable:collection="candidateUserIds" flowable:elementVariable="userId">
        <completionCondition xsi:type="tFormalExpression">${rejectedCount > 0 || approvedCount >= requiredApprovals}</completionCondition>
      </multiInstanceLoopCharacteristics>
    </userTask>
    <exclusiveGateway id="stocktake-result" name="审批结果" default="flow-reject" />
    <endEvent id="approved" name="批准盘点处置" />
    <endEvent id="rejected" name="驳回申请" />
    <sequenceFlow id="flow-submit" sourceRef="submit" targetRef="approve-stocktake" />
    <sequenceFlow id="flow-decide" sourceRef="approve-stocktake" targetRef="stocktake-result" />
    <sequenceFlow id="flow-approve" sourceRef="stocktake-result" targetRef="approved">
      <conditionExpression xsi:type="tFormalExpression">${approved == true}</conditionExpression>
    </sequenceFlow>
    <sequenceFlow id="flow-reject" sourceRef="stocktake-result" targetRef="rejected" />
  </process>
  <bpmndi:BPMNDiagram id="stocktake-diagram">
    <bpmndi:BPMNPlane id="stocktake-plane" bpmnElement="erp-stocktake-resolution">
      <bpmndi:BPMNShape id="submit-shape" bpmnElement="submit"><dc:Bounds x="120" y="122" width="36" height="36" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="approve-shape" bpmnElement="approve-stocktake"><dc:Bounds x="218" y="100" width="114" height="80" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="result-shape" bpmnElement="stocktake-result" isMarkerVisible="true"><dc:Bounds x="410" y="115" width="50" height="50" /></bpmndi:BPMNShape>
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
WHERE model.tenant_id = 1 AND model.model_key = 'erp-stocktake-resolution'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;

UPDATE wf_process_model model
JOIN wf_process_model_version version ON version.model_id = model.id AND version.tenant_id = model.tenant_id
  AND version.version = 1 AND version.status = 'DRAFT'
SET model.current_draft_version_id = version.id
WHERE model.tenant_id = 1 AND model.model_key = 'erp-stocktake-resolution'
  AND model.current_draft_version_id IS NULL AND model.current_published_version_id IS NULL;
