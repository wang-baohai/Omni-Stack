# 项目预设快速选择

预设用于从 Omni-Stack 源工程生成一个新的、边界清晰的工程目录。命令不会原地删除当前仓库内容。模块、依赖、端口和资源占用的事实来源是 scaffold/catalog/modules.yaml；完整结果见[预设依赖矩阵](preset-dependency-matrix.md)。

## 选择建议

| 需求 | 选择 | 包含的业务边界 |
|---|---|---|
| 登录、RBAC、组织、字典、日志和基础任务 | core | 不带工作流和业务域 |
| 需要 BPMN、审批、待办和流程实例 | workflow | core + Workflow |
| 建设销售、客户和商机系统 | crm | core + CRM，不带供应链 |
| 建设供应商、采购、资产闭环 | supply-chain | Workflow + Master + SRM + Procurement + Asset |
| 建设 CRM + 供应链 + 资产全套业务 | full | CRM + 供应链 + 资产 + Master 与完整基础设施 |
| 建设全栈企业 ERP 业财一体化闭环 | erp-full | full + 主数据 + 库存 + 财务 + 销售 + 制造 + 项目 + 人力（21 模块 / 23 服务） |

若仍不确定，从满足近期需求的最小预设开始。后续增加模块比从完整工程人工删除模块更安全。

下图展示了源仓库 scaffold/presets/ 中六种正式预设的显式模块声明，方便在选型时快速比对边界：

![scaffold/presets 中的六种正式预设模块声明](images/zh-CN/evidence-omni-cli-presets.png)

## 使用步骤

以下命令从源仓库根目录执行，依赖安装、CLI 构建和执行均在本机 Docker 工具容器中完成；学习产物写入仓库下独立的 generated/my-workflow。

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml build cli
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm ci
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run build
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset list
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset explain workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow --dry-run
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset validate workflow --output generated/my-workflow
~~~

生成前会显示依赖闭包、后端模块、Compose 服务、端口、数据库、权限根和内存估算。输出目录必须不存在或为空。生成完成后，scaffold.lock 记录源版本、预设版本、模块版本和模板版本。

## 生成后必须验证

先在生成工程中按自带的 .env.example 创建 .env 并填入自造的随机秘密（必填项与隔离 project/端口/卷/镜像命名空间见《自定义预设教程》第 4 节；缺 .env 时 docker compose config 会以 required variable missing 失败），再执行后端构建、npm ci、前端 lint/build 和 docker compose config --quiet。仓库维护者还应执行：

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-structure
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-smoke
~~~

test:preset-golden 会执行全部六种预设的完整构建矩阵，适合夜间或发布前运行。数据库 fresh、真实启动和浏览器冒烟属于运行时验收，不能用结构检查替代。

## 重要边界

- core、workflow 和 crm 不启动 RocketMQ、XXL-JOB 管理端；相关能力必须通过配置关闭或按需加入自定义预设。
- supply-chain 通过依赖闭包自动包含 Workflow、SRM 和 Procurement，不能跳过中间依赖。
- 自定义组合必须引用 catalog 中已有模块，详见[自定义预设教程](custom-preset-tutorial.md)。
- 不支持对当前仓库原地裁剪，也不要手工删除生成工程中的受管理文件。
