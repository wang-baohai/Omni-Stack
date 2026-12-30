# database/AGENTS.md

本文件承载数据库结构迁移与正式种子治理规则（配合 `docs/architecture.md` 9.2 节与 `docs/repository-governance.md` 生效）。

## 1. Forward-Only 不可变迁移
- 所有 DDL 变更归 `database/changelog/<target>/` 下前向增量 YAML changeSet，禁止修改、重排或删除任何已执行 changeSet。
- `sys_mq_message` 唯一 DDL 入口为 `database/changelog/common/0001-mq-schema.yaml`（经 `db.changelog-common-mq.yaml` 引用），不得在其他模块重复建表。
- 多租户业务表唯一索引必须包含 `tenant_id`；金额列使用 `DECIMAL`，时间列使用 `DATETIME`。

## 2. 正式种子与摘要契约
- `.sql` 文件只允许存放于 `scripts/sql/seed/` 且仅含幂等种子数据。
- 修改任何正式种子 SQL 后，必须同步刷新 `database/seed/manifest.yaml` 的 LF SHA-256 与行数断言，并运行 `fact-drift-check.mjs` 校验通过。
- 严禁将破坏性/实验性集成测试指向标准 `omni-stack` 业务库；数据库集成测试必须使用独立可销毁 MySQL 容器。
