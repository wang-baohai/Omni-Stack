# omni-workflow/AGENTS.md

- 权威事实：`docs/workflow.md`。
- `omni-workflow` 是全平台唯一承载 Flowable 8.0.0 与 `omni-common-workflow` 的独立微服务（端口 `8103`），其他服务禁止引入 Flowable（由 ArchUnit 机械强制）。
- 会签 `completionCondition` 跳过任务的 `deleteReason` 为 `"MI_END"`，审批结果判定必须使用 `HistoricTaskInstance.getDeleteReason()`。
- `omni:assignment` 是候选解析唯一扩展入口；`wf_process_model.model_key` 租户内唯一且必须匹配 BPMN `<process id>`；`publishModel()` 必须先经 `BpmnXmlValidator.validate()` 并在 `SELECT FOR UPDATE` 悲观锁下部署。
