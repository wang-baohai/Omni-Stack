# WP-R09 种子覆盖、运行权限与前向迁移

状态为计划执行。需求 FIX-13、FIX-14、FIX-09。前置 R01-S03，S01 接收 R06-S02 权限矩阵，S03 综合 R02–R08 新增迁移。交付完整源摘要与权限断言、可核对的运行账号最小授权、正式空库与升级证据。范围为 Auth 种子清单、模块目录和正式 migrator 的受管业务账户。Nacos、XXL-JOB 厂商账号和其他现有数据保持原范围。

最小阅读 [WP-004](../WP-004.md) · [Docker 迁移与种子](../../../docker-deployment.md) · [模块目录](../../../../scaffold/catalog/modules.yaml) · [manifest](../../../../database/seed/manifest.yaml) · [Auth changelog](../../../../database/changelog/auth/db.changelog-auth.yaml) · [执行约束](execution.md)。

## WP-R09-S01 补全四份种子摘要与角色授予断言

**需求映射**　FIX-13、FIX-09。正式清单覆盖已有 ERP 权限 SQL 和经确认的角色授予，C-18 的权限改动可复验。

**现状与目标检查**　核对 Auth changeSet `0021–0024` 引用的 `manufacturing-execution-permissions.sql`、`project-permissions.sql`、`project-finance-permissions.sql`、`hr-permissions.sql`，以及 manifest 的 `sources/assertions`。现场已有 28 项源摘要、39 个既有断言匹配。当前四个文件未入源清单，授予关系未纳入相应断言。

**开发范围**　`database/seed/manifest.yaml` 的 source 与断言、适用的权限和新租户 provisioning。既有生产角色保持原范围，新增权限按 R06 确认矩阵和现有安全规则授权。已发布 seed 和 changeSet 不修改。

**开发**

- **任务描述**　把已有权限源文件和实际角色关系接到正式种子校验。
- **具体任务项**　LF 摘要、精确权限/角色投影、既有库 DML 兼容、目录和其他租户边界。
- **代码编写步骤**
  1. 以已应用 changeSet 为依据核对四个源文件的资源路径、module/ID 与 `SeedManifestLoader` 的规范 LF 摘要规则。在 Docker 内计算摘要写入 manifest。受影响发布版本与原有 source/断言 ID 保持可读。
  2. 照现有 `SeedVerificationService` 构建无敏感值的稳定自然键投影，核对默认租户授权角色、permission_code、相关父目录及同租户关联。选定的正反例至少覆盖 `HR_ADMIN`、使用场景的普通角色、制造/项目/费控的批准角色。投影不能只统计权限名称。
  3. R06 有新权限时，复用其已验证的新增 Auth changeSet、seed 资源和实际授权，联合核对摘要与断言。未批准角色不授予明细。核对 `provisioningSeedIds` 和 Auth 实际新租户初始化。使用 `ModuleCatalogContractTest` 验证目录和 manifest 映射。新增默认授权须有原范围依据。
  4. 以隔离 Docker MySQL 的正式初始化结果计算 expectedRows/expectedSha256。把最终投影/摘要和变更清单交给 S03 验证，已有业务差异以明确的迁移规则处理，禁止使用覆盖把异常标为通过。

**验收步骤**　在迁移器容器执行 `verify-seed`。四份 SQL 的摘要在 manifest 中各有条目，相关角色正例和未授予负例均按目标通过，`acceptedOverrides=0`。用现有模块目录和种子测试检查 provisioning。预期证据 EV-R09-S01。

**完成与交接**　交付源摘要、断言键、角色矩阵和新租户适用边界。下游用已确认 manifest 与同版本 migrator。

## WP-R09-S02 收敛业务运行账号的本 Schema 权限

**需求映射**　FIX-14。业务账号只持有本服务运行所需授权，正式 DDL 和种子由迁移器管理员负责。

**现状与目标检查**　定位 `LiquibaseMigrationService#ensureApplicationAccount`、`MigrationTargetCatalog` 和 `compose.apps.yaml` 数据源。当前使用 `GRANT ALL PRIVILEGES ON <schema>.*`。现场 14 个账号无跨域 Schema 授权，但均具本 Schema DDL。核对 Workflow `database-schema-update: false`、当前实际候选人/身份调用和其他启动时 SQL，优先依据代码纠正文档差异。

**开发范围**　受管目标账号、授予/撤权策略与迁移运行证据。保留 admin 迁移身份、厂商账号及其他项目资源。禁止授予运行账号跨 Schema 或全局权限。

**开发**

- **任务描述**　保留真实运行能力，将 DDL 与结构维护留给正式迁移器。
- **具体任务项**　按目标最小权限表、已有过宽授权的定向收敛、兼容部署与拒绝验证。
- **代码编写步骤**
  1. 按实际初始化、Mapper 和后台任务列逐服务的所需 DML，记录是否有其他必要操作及依据。检查启动和任务写路径中的 DDL，已存在的正式表由 migration 管理。复用独立 runtimeAccount 计算和凭据。
  2. 将全量授权改为明确权限集合。检查当前授权精确差异，先补运行所需最小权限，再定向撤销已识别的多余授权。核对角色继承和全局授权迹象，异常由当前运维权限范围处理。维护已有共享账号撤权边界。次序可重跑，部分失败记录受影响账号和 Schema。
  3. 正式迁移仍由 admin 先执行。在正常权限下测试服务启动及实际 DML。失败按所需权限修正服务路径或恢复经证明的必需授权。同步权限事实文档、测试与部署说明。
  4. 验证记录只输出授权投影，DSN 和密钥不打印。准备账号清单及真实 startup/DML smoke 交给 S03。

**验收步骤**　在 Docker MySQL 的隔离测试资源上核对 14 个账号的 `SHOW GRANTS`/权限投影。每个只获本 Schema 最小授权。复用选定服务的本库读写 smoke，跨 Schema 的读写及本 Schema 运行账号 DDL 在隔离目标上拒绝。正式迁移管理员能应用变更。服务健康、后台任务及 Workflow 审批随相关场景证明。重复迁移授权投影稳定。预期证据 EV-R09-S02。

**完成与交接**　交付精确前后授权、迁移命令及受影响服务清单。中断必须核对实际授权而非重置全部账号。

## WP-R09-S03 执行正式初始化、升级和种子重放

**需求映射**　FIX-13、FIX-14，集成核对所有本次新增 changeSet。空库和既有历史均能按正式入口到达本修复版本。

**现状与目标检查**　`omni-db-migrator`、`database/changelog/db.changelog-root.yaml`、更新后的 manifest 和 R01-S03 隔离 Docker 路线。当前审计已定位新旧台账，部分历史条目是 `MARK_RAN`，需要与所属前置区分。

**开发范围**　正式 migrator 镜像、标准 Docker 验证卷、对应角色、权限和 changeSet。只用经过验证的历史测试数据，保留实际业务历史。

**开发**

- **任务描述**　用同一个正式 migrator 交付本次 migration 和权限回归证据。
- **具体任务项**　静态前向核对、空库、带历史的升级、重复执行、容器与证据指纹。
- **编写与操作步骤**
  1. 检查所有本次改动均为新增 changeSet 或根包含与元数据。登记受影响 targets、不可覆盖的旧 checksum、新索引/数据的兼容顺序、正式 seed 摘要。标出需要在两版本共同读写的阶段。
  2. 在 R01 选定的同项目隔离时段串行选用测试数据。空库走标准 migrations。升级使用有原版 changelog 台账和代表性历史数据的脱敏/合成测试卷。实时核对容器、MySQL 数据卷与账号，原业务卷保留。
  3. 在 Docker 先执行 `build omni-db-migrator`，用 [共用命令](execution.md#常用命令和输出) 预览 `status` 后执行 `migrate`。检查实际 changeSet、状态和种子结果，最后运行 `docker compose -p omni-stack --profile full run --rm -e DB_MIGRATOR_COMMAND=verify-seed omni-db-migrator`。只预期与本次变更相符的待执行项。
  4. 再运行同一正式入口核对幂等、无新增业务写入及 `acceptedOverrides=0`。按 [部署顺序](execution.md#单版本部署失败恢复) 联调相关服务。保留原已过账/历史样例和角色关系。出现失败先读台账、实际副作用与恢复点，采用前向更正。
  5. 登记验证时段和测试卷，交 R10 在同一窗口继续。若必须提前结束窗口，保留原测试卷和记录，按 R01 切回后核对镜像、数据卷和实际健康状态。

**验收步骤**　空库相关目标均按正式根完成，升级只应用新前向 changeSet，已有凭证/字段可查询，重复无额外业务修改，种子和角色断言通过，运行账号通过各自隔离检查。记录新旧镜像、Schema 台账和失败可恢复点。预期证据 EV-R09-S03。

**完成与交接**　将正式迁移器标签、变更清单、台账、原始证据位置和测试账交给 R10。
