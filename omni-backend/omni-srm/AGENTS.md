# omni-srm/AGENTS.md

- 权威事实：`docs/srm.md`（现行行为）与 `docs/design/srm-design.md`（历史决策快照）。
- 默认 `USER` 角色仅允许门户入驻；`srm:portal:profile/evaluation` 必须同时具备 `SUPPLIER` 角色与有效 `srm_supplier_portal_user` 关联。
- 门户入驻必须校验 `inviteToken` 与 `requestId`；供应商门户用户 ID 严禁写入内部 `owner_user_id`/`owner_unit_id`。
- 子资源 DataScope 经 Supplier/Evaluation 关系继承，禁止向无 owner 列的子表追加 owner 过滤条件。
