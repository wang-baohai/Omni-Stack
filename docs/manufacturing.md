# Manufacturing模块维护说明

<!-- 由 @omni-stack/cli 0.6.1 生成；模板 1.5.1。 -->

## 模块边界

- 服务标识：`omni-manufacturing`
- Java 包：`com.omni.manufacturing`
- API 前缀：`/api/manufacturing`
- 数据库：`omni_manufacturing`
- 租户表前缀：`manufacturing_`
- DataScope：`false`
- OperLog / Job / MQ：`false / false / false`

## 生成边界

当前生成物只提供安全的服务骨架和接入声明，不包含虚假 Entity、业务状态机、Saga、审批补偿或跨服务幂等逻辑。`ModuleInfoController` 仅用于首次接入验证，真实领域接口完成后可删除。

## 接入顺序

1. 审核 `integration/` 中的父 POM、catalog、Gateway、Compose、权限和前端片段。
2. 在项目根目录先执行 `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- service integrate manufacturing --source generated/manufacturing`；确认计划后追加 `--apply`。包路径必须与实际生成位置一致。
3. 为数据库增加 forward-only Liquibase changeSet；SQL 目录只保留正式种子数据。
4. 实现领域模型、权限和 DataScope 后，再开放业务写接口。
5. 用 `compose.tools.yaml` 的 `backend`、`frontend` 服务在本地 Docker 执行后端构建和前端 build/lint；再校验 Compose 配置与 401/403/503。不要在宿主机启动应用。

## 文档与验收边界

接入事务同时登记四种语言正文、中文 SHA-256 和翻译复核队列。生成成功只证明文件和结构检查，不能代替真实业务验收或语义复核；译文初始保持 `present-unverified`。验收遵循目标工程 `docs/docs-manifest.yaml` 的 `release_policy`：本项目所有者已授权的真实 `AI_REVIEW` 即可满足翻译复核，无需人工复核。实际记录须包含复核者、日期、中文与译文摘要，以及逐文档 `review_evidence` 和证据摘要；AI 复核不得记作 `HUMAN_REVIEW`。

运行说明见 [脚手架开发指南](guides/scaffold-development.md)，通用约束见 [后端模式](backend-patterns.md)。首次验收应在独立 Docker 项目中使用合成数据，记录请求、预期状态与失败恢复；截图不得包含令牌或私有凭据。

## 手写区域

生成器不会接管领域 Entity、DTO、Mapper、Service 实现和业务 Controller。修改已登记生成文件后，`omni service validate` 会报告哈希漂移；不要使用生成器覆盖手写改动。
