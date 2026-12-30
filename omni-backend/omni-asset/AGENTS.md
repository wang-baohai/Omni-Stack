# omni-asset/AGENTS.md

- 权威事实：`docs/asset.md` 与 `docs/design/asset-design.md`。
- TenantLine 仅拦 `ast_*` 业务表，绝不拦截 `sys_mq_message`。
- 资产管理视图按 `owner_user_id/owner_unit_id`；“我的资产”/领用/归还固定 `current_user_id`；调拨/处置子行经 `ast_asset` 继承范围。
- 收货入卡仅处理 `qualityStatus=PASS && assetManaged=true` 且正整数 `assetQuantity`，Inbox eventId + 来源行/序号双重幂等。
- 调拨与处置共享 `ast_asset` 的原子 `active_operation_type/active_operation_id` 占用锁，取消或驳回必须在同一事务恢复 `previous_asset_status` 并释放占用。
- 金额 JSON 字段统一十进制字符串；审批留 `omni-workflow`，禁止引入 Flowable。
