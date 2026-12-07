# 修复执行与验证约束

适用于每个 WP。以 [AGENTS.md](../../../../AGENTS.md)、[原计划](../README.md)、[Docker 技术参考](../../../docker-deployment.md)、[观测文档](../../../observability.md)、[后端规范](../../../backend-patterns.md)、[前端规范](../../../frontend-patterns.md) 和 [API 契约](../../../api-contract.md) 的相关条款为入口。规则冲突时按用户已明确的本机 Docker、无宿主机临时目录、单版本和只做授权范围执行。

## Docker、本地输出和身份

- 所有编译、测试、打包、构建与运行验收都在本机 Docker。宿主机只用 Git、静态读取和 Docker 调度。验证 Compose 确实连接本机，业务项目固定 `omni-stack`，既有工具项目固定 `omni-stack-tools`。默认本机端口和 MySQL 3306 沿用仓库配置。Docker 不可用时在交接标明受影响验收阻塞。
- 禁止在宿主机系统临时位置、仓库或其他目录创建临时目录或把临时产物经绑定挂载写回。后台/前端 runner 的 `/source:ro`、`/build/workspace` 和命名卷是默认入口。构建中间文件、npm/Maven 缓存、测试报告、截图、临时源码、日志和备份只保存在容器或 Docker 命名卷。正式源文件、计划和脱敏证据索引按仓库规则维护。发现 `target/`、`dist/`、`node_modules/` 等宿主机写入时，先修 runner 再验收。
- 使用容器环境已有凭据或同范围测试凭据，密钥不进命令输出、证据、Git 或 URL。Docker MySQL 为唯一真实持久化验证引擎。下文里的 `<service>`、`<modules>`、`<id>`、`<network>` 是待按各 Step 解析的实际值。不得将占位符原样运行。
- 使用现有内部令牌和可信用户身份。浏览器测试用受控账号的正常登录，实际 CAPTCHA 由人输入。自动化沿用仓库支持的测试身份和测试 classpath。状态摘要仅保留 HTTP 状态、`R.code`、非敏感来源 ID、Trace 链接、容器/镜像 ID。账号、会话文件、原始日志和可能包含 PII 的截图保存在容器或命名卷。

## 常用命令和输出

以下命令均为计划执行。Go/no-go 以各 Step 的具体验收为准。

```powershell
docker context show
docker version --format '{{.Server.Version}}'
docker compose -p omni-stack --profile full config --services
docker compose -p omni-stack --profile full ps -a
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl <modules> -am test
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw clean install
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm ci
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
docker compose -p omni-stack --profile full build <services>
docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build <services>
docker compose -p omni-stack --profile full run --rm -e DB_MIGRATOR_COMMAND=status omni-db-migrator
docker compose -p omni-stack --profile full run --rm omni-db-migrator
docker compose -p omni-stack --profile full --profile observability up -d prometheus grafana otel-collector tempo loki alloy alertmanager
```

JDK 25 与 `JAVA_HOME` 由 backend runner 提供。保证 `./mvnw` 从 `/build/workspace/omni-backend` 运行。前端在相应隔离 workspace 安装依赖并验证；集成 runner 从 Docker 内访问经过核实的 Compose 网络和内部端口。运行 `docker inspect --format '{{.Image}}' <container-id>`，与 `docker image inspect --format '{{.Id}}' <repository:tag>` 的结果比较。只提取必要字段，避免将全量 Compose 配置、环境或日志落盘。

## Docker MySQL 验证路径

1. 纯业务规则可用既有单测和 Mock，但不能据此标记 SQL、锁和 migration 已验收。涉及 SQL 或事务的 Step 使用 R01-S03 的同实例隔离 Schema 和符合边界的测试账号，连接 `mysql:3306`。校验选中的 Schema、账号和实例后才写入。业务 Schema 只读比对。
2. 当前 [迁移目录](../../../../omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java) 和正式种子包含固定库名。部署后的跨域写入、正式初始化/升级和完整闭环使用 R01-S03 的串行验证切换，在标准项目的 Docker 管理独立数据卷使用正式 Schema 名和合成数据。保留原业务卷和同一服务、镜像标签。需要同一组跨域流量的 Step 与 R09/R10 共用验证窗口，减少换卷重复。
3. 写入场景使用已登记的测试账套、租户、来源动作前缀 `ERP-FIX-<Step>`。受影响的队列、缓存和服务配置同样需要隔离。《迁移》状态预览、备份、恢复、种子重放使用正式入口，避免把未验证的测试初始化 SQL 作为正式迁移证据。对已发布 changeSet 的修改只能通过新增前向 changeSet。
4. 不在现有已关账账套重开期间或伪造发生日期。保持现有业务数据和已过账历史。锁期、越权、重复消息和恢复等场景用可丢弃的隔离夹具。如当前资源不能保证隔离，暂停该场景并记清依赖，继续可独立完成的工作。

### 单服务 MySQL 夹具

在仓库根目录运行 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-mysql.ps1 -Target inventory`。指定本模块的真实数据库测试时追加 `-TestClass <测试类>`。该命令在标准 `omni-stack` 网络的现有 backend 工具容器运行 Maven。迁移测试使用服务正式 changelog 初始化 `erp_fix_<target>`，JDBC 校验实际 DATABASE() 和 CURRENT_USER()。同一 Schema 使用一次性迁移、运行账号，运行账号只具本 Schema 的 DML。运行结束清理本次账号，保留隔离 Schema 和夹具。每个测试用自己的来源键及测试租户，避免同一 Schema 和 backend build 卷并行写入。JUnit 文本报告在 Docker 卷 `omni-stack-tools_backend-build` 中。

历史变更集要求正式库名时，在固定 Schema 验收窗口追加 `-FixedSchema`，例如 `pwsh -NoProfile -File scripts/fixtures/run-erp-repair-mysql.ps1 -Target procurement -FixedSchema -TestClass StockPostingMySqlTest`。脚本先检查 MySQL `/var/lib/mysql` 实际挂载 `omni-stack_erp-repair-omni-mysql-data`，再创建夹具 Schema 和账号。权限验证使用本 Schema DML 和至少一个其他业务 Schema 的读写拒绝。

### 同项目固定 Schema 验收窗口

由实施者先记录标准项目正在运行的服务、标签、MySQL/Redis/RocketMQ 的当前卷名和已关账记录，确保停写后可切回。停止本项目随后会访问这些资源的服务和消费者，保持其他项目不变。用同一 PowerShell 会话暂设 `OMNI_MYSQL_VOLUME_NAME=omni-stack_erp-repair-omni-mysql-data`、`OMNI_REDIS_VOLUME_NAME=omni-stack_erp-repair-omni-redis-data`、`OMNI_ROCKETMQ_VOLUME_NAME=omni-stack_erp-repair-omni-rocketmq-data`。从 `docker compose -p omni-stack --profile full config --format json` 仅提取三个卷名，核对与业务卷不同。

按标准项目原位启动 MySQL、Redis 和 RocketMQ。必要时用 `docker compose -p omni-stack --profile full up -d --no-deps --force-recreate <infra-service>` 逐项替换并等健康。以 `docker inspect` 核对实际卷后，执行本计划的正式 migrator 和受影响服务启动。数据库写入夹具使用 `ERP-FIX-<Step>` 前缀和验证窗口的数据。

结束时停止测试流量、消费者和依赖服务，恢复原会话的三个卷参数，确认 Compose 解析恢复原映射。通过同一项目按标准启动顺序原位恢复资源和原来运行的服务，确认实际挂载、容器和业务账期与记录符合。若服务新版需要前向迁移，按相应 WP 的单版本部署规则处理。原业务卷和验收卷均保留。

## 单版本部署、失败恢复

1. 构建前记录目标容器 ID、实际镜像 ID、标准标签、工作树指纹、当前迁移状态和可访问的上次验收源码。构建成功后在同一项目和服务原位替换。构建到切换之间旧镜像只为仍运行的容器保留引用，严禁额外运行同一服务版本或保留历史镜像标签。
2. 有迁移时先预览新增变更和上下游兼容性，使用容器内备份或已验证的命名卷恢复点。按消费者和 schema 兼容、生产者启用的次序部署。替换达到健康、镜像相等和 smoke 后，只清理本次替换留下且已无引用的旧镜像、旧容器和一次性验证容器。始终保留业务数据卷、仍被引用的共享层和其他项目资源，禁止用全局 prune 代替逐个核对。
3. 构建失败时当前容器继续服务。迁移或新容器启动失败时先记录实际 Schema、镜像、容器和可能写入的业务事实。优先选择前向更正和继续。确需从已验收源码重建时，在 Docker 命名卷恢复已记录源码，证明其兼容已迁移 Schema 和在途消息后按同一标签原位替换。需要回卷或可能丢失现存业务数据时按真实影响取得相应授权，使用原迁移和数据恢复规则。

## 共享资源与执行顺序

- R03、R04、R07、R08 同改 Finance 期间/过账路径。按 R03-S01 → 各调用者 → R08-S02 合入，先获得期间锁规则、异常流和去重约束。R03-S02 与 R08-S02 对同一关账服务的修改依序合入。以单一写者更新 Finance 的 changeLog 根及同一表。
- R02、R04、R05 共享 Inventory 的移动 DTO 和迁移入口。各自负责估值、事件、批次复用模型。协调字段命名与装配次序，单一写者登记 changeSet。不得在 R02 或 R05 绕过通过 R04 的正常发布入口。
- Auth 权限目录、manifest、seed SQL 与模块目录由 R09 汇总，R06 先交付并验收自己的最小权限改动。相关文件串行合入。共享账号调整、迁移状态、Compose 标签和基础设施数据卷的写入全部串行。R10 的验证时段冻结同一工作树、镜像与夹具，更新任一项则只复核受影响证据。
- 每次应用部署按受影响的服务使用独立命令。复用同一服务内的合并构建，避免重复刷全栈。改动牵连公共构建或权限时按 AGENTS 强制门执行。

## 验收范围与证据

- Step 验证直接影响的最小行为。WP 验证可交付场景、受影响的契约和同一 WP 的观测。里程碑以一组确定的数据跨域核对。复用仍有效的证据。只有明确回归风险、覆盖不足、结果失效或仓库规则要求时才增加验证。通过所需检查并记录证据后停止该层验证。
- 观测沿用 Actuator/Micrometer、Prometheus/Grafana、结构化日志/Loki、OTel/Tempo、Alertmanager 和内部管理端口。标签限已有低基数维度如服务、操作、结果类型。业务 ID、用户等留在允许的脱敏日志和 Trace。复用业务正负例流量，核对目标抓取、面板筛选、非空数据和可定位关键异常。仅验证需响应的告警，沿用现有告警入口。
- 验收证据编号为 `EV-Rxx-Syy`。计划位置为 Docker 命名卷 `omni-stack_erp-repair-evidence` 的 `/evidence/<plan-version>/<WP>/<Step>/`，实际路径写入交接。持久的脱敏索引留在 [交接文档](handoff.md)，需要放入仓库的正式证据摘要用 `docs/evidence/erp/repair/<WP>/<Step>.md`。附工作树、执行时间、实际命令、测试数据、HTTP/业务状态、期望与实际、容器和镜像 ID、迁移状态和必要的观测入口。
