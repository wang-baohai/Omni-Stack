# WIKI-IA-2026 执行规范、内容模板与强制质量门禁

本规范沿用 `CARGO-PRICING-2026` 验证有效的工程纪律，并叠加 Omni-Stack 四语 Wiki 专属门禁约束。

---

## 一、两类文档的写作红线与统一模板

### 1.1 「全功能图文使用教程（`WIKI-03`）」红线与模板

- **强约束（由 `docs/scripts/usage-articles.test.mjs` 自动拦截）**：
  1. 必须声明 `article_kind: usage`；
  2. 全文禁止出现除 ```` ```mermaid ```` 之外的任何代码块；
  3. 禁止出现 `<!-- omni:source -->` 标记或 `/blob/` 源码链接；
  4. 标题与正文中禁止直接堆砌内部表名（如 `hr_account_mapping`）、字段名（如 `blnUld`）、HTTP 状态码（如 `HTTP 409/423`）、权限编码（如 `finance:gl`）或底层框架名（如 `Feign`/`Outbox`/`Flowable`），一律翻译为业务语言。
- **标准四段式结构**：
  1. **零基础入门：这是什么、为什么需要它、解决什么痛点**（大白话 + 场景类比 + 高频术语速查表）；
  2. **系统功能地图与适用角色**（1 张 Mermaid 业务流程图 + 角色/入口速查）；
  3. **真实界面分步操作**（每步写清“从哪里进 → 看到什么 → 怎么操作 → 异常怎么恢复”，配真实 `1440×900` 四语截图）；
  4. **背后原理传送门**（用 2~3 条链接自然引导想深挖的读者跳转至对应的 12 大深度专题）。

### 1.2 「12 大深度专题」统一 7 层递进模板

每个专题在整体篇目编排上严格遵循以下递进链（既可独立成篇，也可在核心全景篇中显式按 L4~L7 分章）：

1. **L1 零基础入门**：面向零背景读者，先讲核心概念、行业常识与术语人话表；
2. **L2 业务流说明**：用真实业务单据/请求串讲端到端流程、参与角色与状态流转；
3. **L3 设计思路**：对比传统痛点与备选方案，讲透为什么采用当前设计与关键取舍；
4. **L4 业务架构**：业务能力地图、领域边界（Bounded Context）、治理矩阵与角色分工；
5. **L5 应用架构**：微服务/模块职责拆分、同步 Feign vs 异步 Outbox vs 定时任务 vs 前端交互拓扑；
6. **L6 数据架构**：核心聚合根与表归属、Mermaid `erDiagram`、索引/唯一约束/租户列/数据血缘与状态机；
7. **L7 技术架构**：框架原理、并发锁/幂等、双层缓存/熔断、安全防线、性能与排障自检清单。

---

## 二、四语同步与审校证据流水线规范

1. **权威基准**：所有正文改动先在 `zh-CN` 完成并通过结构/黑话/Mermaid 检查，再通过 3 路并发翻译同步 `en-US` / `ja-JP` / `ko-KR`。
2. **语言纯净度**：
   - `en-US` 与 `ko-KR` 严禁残留任何汉字；
   - `ja-JP` 严禁直接复制简体中文段落，必须符合 `docs/.vitepress/locales/ja-JP.json` 术语体系；
   - 技术字面量（表名、类名、接口路径、权限码、IATA 代码、实测单号与数字）四语逐字一致；
   - 图片路径严格指向本语种目录（`../images/{zh-CN,en-US,ja-JP,ko-KR}/xxx.png`），内部相对链接严格指向同语种兄弟文件（`.en.md`/`.jp.md`/`.kr.md`）。
3. **审校证据与清单元数据**：
   - 任何修改了 `.md` 正文或 `docs/.vitepress/locales/*.json`（`wiki-site-interface-copy`）的 Step，必须通过自动化脚本重算 `source_sha256`、`translation_sha256`，写入符合 `docs/adr/0005-authorized-antigravity-translation-review.md` 规范的 5 维度审校证据 JSON（`docs/reference/reviews/<doc-id>-2026-12-26.json`），刷新 `docs/docs-manifest.yaml`，并执行 `node tools/omni-cli/scripts/docs-review-queue.mjs --generate` 确保待复核数为 `0`。

---

## 三、每 Step / 每 WP 必跑自动化门禁命令（全部在 Docker 内执行）

### 3.1 Step 级快速校验
```powershell
# 1. 文档单元与契约测试（prepare-site / usage-articles / source-excerpts / architecture-facts / publish-upstream）
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "cd docs && npm test"

# 2. 文档清单、四语审校与链接校验
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "node scripts/docs-review-queue.mjs --generate && npm run docs:i18n:check && npm run docs:screenshots:check"
```

### 3.2 WP 级全量集成门禁
```powershell
# 1. 文档 + CLI 全套质量门禁 + VitePress 静态站点构建
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "cd docs && npm test && npm run build"
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm test && npm run docs:preset:check && npm run docs:quality && npm run test:quality-gates"
```

### 3.3 本地 Docker 单版本就地替换与在线验证（每 WP 退出必做）
```powershell
# 1. 仅构建并就地替换 omni-frontend（包含最新 VitePress 四语站点）
docker compose -p omni-stack --profile full build omni-frontend
docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
docker image prune -f

# 2. 核验单版本 Image ID 严格一致 + 0 悬空镜像 + localhost:3000 探活
$img = docker images -q omni-frontend:latest --no-trunc
$cimg = docker inspect omni-stack-omni-frontend-1 --format '{{.Image}}'
Write-Output "match=$($img -eq $cimg) dangling=$((docker images -f 'dangling=true' -q | Measure-Object).Count)"
```

### 3.4 终态 Playwright 四语全站巡检（`WP-W10` 必做）
```powershell
docker run --rm --network omni-stack_default `
  -e E2E_BASE_URL=http://omni-frontend:3000 `
  -e NODE_PATH=/opt/browser-modules:/workspace/omni-frontend/node_modules `
  -v "d:\工作区\Omni-Stack:/workspace" `
  -v "omni-stack-tools_frontend-modules:/workspace/omni-frontend/node_modules:ro" `
  -v "omni-stack-docs_browser-modules:/opt/browser-modules:ro" `
  mcr.microsoft.com/playwright:v1.61.1-noble node /workspace/docs/scripts/browser-check.mjs
```

---

## 四、单步与单 WP 交接铁律

1. 每完成 1 个 Step，立即在 [handoff.md](handoff.md) 追加执行时间、变更文件清单、实测命令结果与证据编号（`EV-Wxx-Syy`）；
2. 每完成 1 个 WP，必须填齐 **WP 退出门交接块**（门禁结果、最新 `omni-frontend:latest` 完整 SHA-256、在线探活回执与下一步精确指针），绝不允许带红灯进入下一个 WP；
3. 严禁在宿主机启动 `vite` / `vitepress dev`，全部构建、校验与运行均严格限制在本地 Docker 容器内。
