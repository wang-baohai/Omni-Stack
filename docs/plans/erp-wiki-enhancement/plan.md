# ERP 新增功能全量 Wiki 完善与既有文档可读性升级实施方案（ERP-WIKI-2026）

> **目标保护开发分支**：`feat-erp-wiki-enhancement`（已基于 `main` `2426027` 创建并切换）  
> **文档基线**：`main` `2426027`（已包含 ERP 七大模块初版、云控制台工作台 IA 重构、主数据治理 `MDM-GOV-2026`）  
> **实施账本路径**：`docs/plans/erp-wiki-enhancement/{plan.md, progress.md, handoff.md}`（获批开工后在 `WP-WIKI-01-S01` 同步落盘至仓库）

---

## 一、现状全量摸底结论（基于通读全部 81 篇中文 Wiki 与工程管道）

在起草方案前，已完成对仓库现有 81 篇中文 Wiki、34 个 ERP 业务夹具、`docs-manifest.yaml`、VitePress 构建脚本与质量门的逐项核对，确认以下四类核心事实：

### 1.1 ERP 与最新特性覆盖缺口
1. **图文使用教程（`WIKI-03`）严重滞后**：当前仅覆盖平台、CRM、SRM、采购、资产 5 篇，**完全缺失 7 个新增 ERP 模块**（主数据 `master`、库存 `inventory`、销售 `sales`、制造 `manufacturing`、财务 `finance`、项目 `project`、人力 `hr`）与 4 个新参照数据治理页（仓库与库位、会计科目、外币汇率、税务配置）。
2. **顶层工程事实文档（`engineering`）缺失或停留在骨架**：`docs/project.md` 与 `docs/hr.md` 尚不存在；`docs/{master,inventory,finance,sales,manufacturing}.md` 仍为 35 行 CLI 生成占位稿；`docs/preset-dependency-matrix.md`、`docs/preset-quick-selection.md`、`README*.md` 尚未同步 `erp-full` 预设。
3. **既有 Wiki 存在多处与现行系统矛盾的陈旧事实**：
   - **工作台 IA 已重构**：`docs/wiki/usage-platform.md:114-145` 仍写“同页不切换”“管理员 9 个应用”“审批与任务并排”，与现行 4 视角二级导航（`overview` / `apps` / `approvals` / `jobs`）、主栏 4 张业务信号卡、5 业务域 16 模块、`mountedTabs` 懒挂载及 `/admin/dashboard` 运维收口直接冲突。
   - **预设从 5 种增至 6 种**：`index.md:34`、`presets-overview.md:59-85`、`preset-full.md`、`harness-secondary-development.md:167` 仍写“五种预设”，缺失 `erp-full` 及 `procurement -> master` 依赖变化后的新闭包。
   - **主数据与字典更名**：`usage-platform.md:238` 仍写“基础数据/字典管理”，未同步 `base` 更名「字典与编码」、`master` 迁入「平台与治理」；`usage-asset.md` 缺 `asset_category` 受控字典与资产盘点；`usage-procurement.md` 缺直采、退货、普通物料入库暂估及跳转财务三单匹配指引。
   - **仓库远端说明反转**：`docs/wiki/index.md:47` 将 `origin` 误写为 Gitee，与当前实际远程配置（`origin` = GitHub、`gitee` = Gitee）及 `prepare-site.mjs` 默认值相反。

### 1.2 既有 Wiki 可读性与吸引力诊断（6 大痛点）
现有 81 篇中文 Wiki 工程严谨度极高（敢写边界、源码片段可自动校验），但存在明显阅读门槛：
1. **免责声明前置症**：多篇使用教程开篇前 10 行堆叠“取证边界/不代表验收/不是推荐配置”，消耗读者第一屏兴趣。
2. **视觉图谱极度稀缺**：81 篇中文 Wiki 仅 20 张 Mermaid 图，**61 篇零图表**；`WIKI-02`（Harness）、`WIKI-03`（使用教程）、`WIKI-04`（预设）、`WIKI-11`（日志）、`WIKI-12`（MQ）、`WIKI-13`（定时任务）**整章为 0 张 Mermaid 图**。
3. **缺少贯穿全站的“活业务剧本”**：模块间各自举孤立例子，读者难以在脑中串联“一个客户订单如何驱动 MRP、工单、采购、库存、凭证、银行对账与月结”。
4. **缺少“直觉陷阱 vs 工程解法”心智模型**：技术篇偏平铺直叙陈述现状，缺乏“为什么不按直觉直接 `UPDATE` 余额 / 直接合并大表”的冲突张力。
5. **排版呼吸感不足**：较少使用 VitePress 原生 `::: tip` / `::: warning` / `::: details` 视觉层级块。
6. **实操页与原理页缺少双向传送门**：用户点完按钮不知道背后发生了什么，读原理时也不知道去哪张界面截图印证。

### 1.3 仓库既有 Wiki 工程红线（方案必须 100% 遵守）
- **单一清单驱动**：`docs/docs-manifest.yaml` 管理所有发布文档的 LF 规范化 SHA-256 与四语审校记录；`docs/.vitepress/source` 由 `prepare-site.mjs` 自动生成，严禁手改。
- **章节强校验**：`prepare-site.mjs`、`prepare-site.test.mjs` 与 `browser-check.mjs` 硬校验 `WIKI_SECTIONS`、`WIKI_DISPLAY_ORDER` 与 `docs/wiki/index*.md` 首表行数严格一致；新增 `WIKI-14..WIKI-16` 须同步更新上述 4 处及四语 `docs/.vitepress/locales/*.json`。
- **`usage` 篇无代码铁律**：`docs/scripts/usage-articles.test.mjs` 强制所有 `article_kind: usage` 的四语文档不得出现非 `mermaid` 代码块、`<!-- omni:source` 或 `/blob/` 源码链接；源码摘录专属于技术原理篇并受 `source-excerpts.test.mjs` 逐字符校验。
- **截图与证据契约**：所有正式截图存于 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`（`1440×900`, `animations: 'disabled'`），通过 Docker Playwright `E2E_RUNTIME_MODE=external` 连接真实运行的 `omni-frontend:3000` 采集，全部登记 `omni-frontend/e2e-docs/screenshot-manifest.yaml`（含 PNG 字节 SHA-256）、`screenshot-coverage.yaml` 与 `docs/reference/evidence/*.json` 溯源凭据。
- **四语 AI 审校授权红线**：`tools/omni-cli/scripts/translation-review.mjs` 要求 `translation.reviewer` 精确匹配 `release_policy.ai_review_authorizations` 中的已授权条目并绑定 ADR SHA-256（当前仅有 `Codex` / ADR-0003 与 `WorkBuddy AI` / ADR-0004），**严禁冒用既有署名或冒称 `HUMAN_REVIEW`**。

---

## 二、硬性交付纪律（D1–D8，全流程不可妥协）

| 编号 | 纪律名称 | 硬性要求 |
|---|---|---|
| **D1** | **完备验收** | 每个 Step、每个 WP 与全局 L3 均同时具备可判定的「验收标准」与可直接复制执行的「验收步骤」，禁止无证明的“已完成”。 |
| **D2** | **100% 本地 Docker 唯一构建、测试与运行** | 全部构建、单测、文档质量门、Playwright 截图采集、VitePress 站点构建与运行容器一律在本地 Docker（`omni-stack` / `omni-stack-docs` / `omni-stack-tools`）执行；**严禁在宿主机直接执行 `npm`/`npx`/`node`/`mvn`/`mvnw` 或启动任何应用进程**。 |
| **D3** | **严格单版本运行与原地替换（无回滚路径）** | `omni-stack-wiki:local`（`4173`）与 `omni-frontend:latest`（`3000`）及因实测修 Bug 重建的业务镜像均只保留唯一 `:latest`/`local` 镜像与唯一运行容器；替换后立即删除旧镜像 ID 并执行 `docker image prune -f`。单向推进，不设计蓝绿并存或回退路径。 |
| **D4** | **WP 分包 + 代码/文档级 Step** | 拆分为 **8 个 WP / 30 个 Step**；每个 WP 具备独立可交付价值，每个 Step 精确到具体文件路径、脚本/符号/章节名与改动原因。 |
| **D5** | **强制交接读写** | 每个 Step/WP 开始前必读「前置读取清单」，完成后必将结论、改动清单、验证输出、遗留项与下一步前置条件追加写入 `docs/plans/erp-wiki-enhancement/{handoff.md, progress.md}`。 |
| **D6** | **三级验收体系（L1 / L2 / L3 互不重叠）** | **L1（Step 级）**：验本步局部产物与定向脚本；**L2（WP 级）**：验本 WP 跨步集成质量门；**L3（全局级）**：全站四语 Playwright 爬虫、内嵌 `/wiki/` 实机走查、Docker 单版本卫生终检。同一检查不在三级重复。 |
| **D7** | **实景数据 + 分步截图 + 深入浅出 + 四语真实审校红线** | ① 所有新增/改写使用教程必须基于真实测试数据在真实 Docker 系统中跑通每一步，保留四语分步截图与 JSON 溯源；② 遵循统一的 6 条可读性标准（开篇痛点钩子、贯通业务剧本、每章 1~2 张 Mermaid、直觉陷阱对照、Callout 呼吸排版、操作↔原理双向互链、免责折叠至文末）；③ 四语译文经 `ADR-0005` 授权逐篇 5 维审校，严格 `docs:i18n:check` 零豁免通过。 |
| **D8** | **严格范围锁定** | 严禁计划外需求发散。**唯一允许的代码改动例外**：在 `WP-WIKI-02 / 03` 用真实数据走查 ERP 业务闭环时，若复现阻断业务走通的真实系统 Bug，仅做最小修复 + 补回归测试 + 单版本原地替换对应服务，并在 `handoff.md` 记录缺陷闭环，不做无关扩展。 |

---

## 三、全站统一业务剧本与可读性写作规范（全 WP 共享契约）

### 3.1 贯通全站的一条真实业务剧本（“智造商贸”端到端闭环）
在试点法人 `LE-PILOT-01` / 账簿 `LEDGER-PILOT-01` 下，使用可复跑脚本 `scripts/fixtures/erp-wiki-story-seed.mjs` 驱动一条首尾数字可核对的真实业务数据链，贯穿所有 7 篇 ERP 使用教程与 3 个技术原理专栏：

```mermaid
flowchart LR
    A["1. 主数据与参照数据<br/>法人 LE-PILOT-01 / 仓库 WH-WIKI-01<br/>标准 SKU & 受控字典"] --> B["2. 采购与入库<br/>直采/PO 10件 @100<br/>到货验收 6件入可用库位"]
    B --> C["3. 财务 AP 闭环<br/>故意开 8件发票(零容差拦截)<br/>改 6件三单匹配→审批付款 600"]
    A --> D["4. 销售与 MDM 闭环<br/>新客户下单 4件 @150<br/>遇 409 拦截→一键补映射→出库"]
    D --> E["5. 制造 MRP 与工单<br/>跑 MRP(含未映射软告警)<br/>下达工单→领料→报工→完工归集"]
    D --> F["6. 财务 AR & 资金税务<br/>应收 600 回款核销<br/>银行对账 + 税务回执 + 盘点处置"]
    C --> G["7. 期末关账与报表<br/>异常队列重放→试算平衡<br/>损益结转→三大报表→月结锁期"]
    F --> G
    E --> G
    H["8. 项目与人力支线<br/>项目预算/工时/费控盈利<br/>员工考勤/请假审批/薪资付款交接"] --> G
```

### 3.2 可读性 6 条写作硬标准（每篇新增/优化文档交付自检清单）
1. **黄金前三句**：开篇用 1 个真实角色痛点 + 1 句“读完这篇你能搞定什么”抓住注意力；所有环境前提/测试范围免责收口到文末 `<details><summary>验证环境、数据与边界说明</summary>`。
2. **一图胜千言**：每章首篇与每条跨服务链路配 1~2 张高信息密度 Mermaid 图（业务状态机 `stateDiagram-v2`、跨服务时序 `sequenceDiagram`、数据流 `flowchart LR`）。
3. **直觉陷阱 vs 工程解法**：技术原理篇每篇至少包含 1 组“如果按直觉做会踩什么坑 → Omni-Stack 为什么这样设计”的对比剖析。
4. **视觉呼吸感**：善用 VitePress `::: tip`（关键直觉）、`::: warning`（常见踩坑）、`::: details`（展开看完整细节/排障），单段不超过 5 行。
5. **双向传送门**：每篇使用教程文末（及关键步骤旁）放“背后原理传送门”直链技术原理篇；每篇技术原理篇放“实景验证入口”直链对应使用教程截图。
6. **严格区分受众边界**：`article_kind: usage` 零非 Mermaid 代码块、零 `/blob/` 源码链接（纯角色/入口/步骤/截图/预期/故障恢复）；技术原理篇则引用真实可自动校验的 `<!-- omni:source path="..." -->` 关键代码片段，先讲清楚思路再亮出最核心的 15~30 行源码。

---

## 四、关键决策点（需用户确认后开工）

1. **决策点 1（四语 AI 审校并列授权 `ADR-0005`）**：仓库严格门禁 `docs:i18n:check` 要求 `translation.reviewer` 精确匹配 `docs/docs-manifest.yaml` 中的授权列表，且禁止冒用既有 `Codex` / `WorkBuddy AI` 署名。本计划在 `WP-WIKI-01-S01` 新增 `docs/adr/0005-authorized-antigravity-translation-review.md` 并列授权 `Antigravity` 负责本轮新增与修订篇目的四语审校（历史 86+ 篇既有审校记录保持原样不动）。**请确认同意新增 ADR-0005 授权。**
2. **决策点 2（侧边栏扩展为 17 组）**：在既有 14 组（`WIKI-01..13` + `engineering`）基础上，新增 3 个独立技术原理章节——`WIKI-14`（ERP 跨模块业财闭环架构）、`WIKI-15`（主数据治理与异步收敛）、`WIKI-16`（云控制台工作台 IA 与信号卡治理）；7 篇新增 ERP 图文教程归入 `WIKI-03`（全功能图文使用教程）按“平台→CRM/SRM/采购/资产→主数据/销售/库存/制造/财务/项目/人力”编排。
3. **决策点 3（四语截图全覆盖）**：遵循仓库 `screenshot-coverage.yaml` 既有强契约，所有新增业务场景均通过 Docker Playwright 脚本自动切换 `omni-lang` 一次性采集 `zh-CN` / `en-US` / `ja-JP` / `ko-KR` 四语 1440×900 真实界面截图并纳入 `docs/images/`，确保 `docs:screenshots:check` 零豁免通过。

---

## 五、WP 与代码/文档级 Step 详细实施计划（8 WP / 30 Steps）

### WP-WIKI-01：治理基线、ADR-0005 授权、17 组站点骨架与 ERP 工程事实补齐

- **WP 目标与可交付价值**：建立完整交接账本与合规的 `ADR-0005` 审校授权，升级 VitePress 站点生成器支持 `WIKI-14..16`（共 17 组），并彻底消灭 7 个 ERP 模块顶层工程事实文档（`engineering`）缺失/占位与 6 预设文档滞后的问题。
- **前置读取清单（D5）**：
  - `docs/adr/0004-authorized-workbuddy-translation-review.md`
  - `docs/docs-manifest.yaml`、`docs/scripts/prepare-site.mjs`、`docs/scripts/prepare-site.test.mjs`、`docs/scripts/browser-check.mjs`
  - `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`
  - `scaffold/catalog/modules.yaml`、`scaffold/presets/erp-full.yaml`

#### WP-WIKI-01-S01：建立实施账本与 `ADR-0005` 并列 AI 审校授权
- **改动文件与内容**：
  - **新增** `docs/plans/erp-wiki-enhancement/{plan.md, progress.md, handoff.md}`：落盘已批准方案与结构化交接账本。
  - **新增** `docs/adr/0005-authorized-antigravity-translation-review.md`：按 `ADR-0004` 规范记录所有者对 `Antigravity` 的并列 AI 审校授权，明确不改写既有 Codex / WorkBuddy AI 历史记录。
  - **修改** `docs/docs-manifest.yaml`：在 `release_policy.ai_review_authorizations` 追加 `Antigravity` 授权条目（含精确 LF SHA-256），并在 `source_only` 登记 `docs/adr/0005-authorized-antigravity-translation-review.md` 与 `docs/plans/erp-wiki-enhancement/**`。
- **Step 局部验收（L1）**：
  - **验收标准**：`authorized-ai-review.test.ts` 与 `translation-review.test.ts` 全绿；`docs/adr/0005-*.md` LF SHA-256 与 `manifest.yaml` 完全一致。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/authorized-ai-review.test.js dist/test/translation-review.test.js"
    ```

#### WP-WIKI-01-S02：升级站点骨架至 17 组阅读顺序（纳入 `WIKI-14 / 15 / 16`）
- **改动文件与内容**：
  - **修改** `docs/scripts/prepare-site.mjs`：在 `WIKI_SECTIONS` 追加 `'WIKI-14', 'WIKI-15', 'WIKI-16'`，在 `WIKI_DISPLAY_ORDER` 将 3 个新章节安排在 `WIKI-10` 之后（或紧接核心技术之后，保持前 14 组相对顺序不变）。
  - **修改** `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`：在 `chapters` 补齐 `WIKI-14` / `WIKI-15` / `WIKI-16` 四语标题。
  - **修改** `docs/scripts/prepare-site.test.mjs` 与 `docs/scripts/browser-check.mjs`：同步期望章节列表与 `17` 组侧栏/索引行校验断言（注：新章节正文在 WP-WIKI-05 落地前由 `groupWikiSections` 自动隐藏空组，`browser-check.mjs` 的 17 组断言将在 WP-WIKI-05-S04 完成后由 L2/L3 验收）。
- **Step 局部验收（L1）**：
  - **验收标准**：`docs/scripts/prepare-site.test.mjs` 全绿，且 4 个 locale JSON 解析合法。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "npm test"
    ```

#### WP-WIKI-01-S03：升级 7 个 ERP 模块工程事实文档并同步 6 预设衍生文档
- **改动文件与内容**：
  - **新增** `docs/project.md`、`docs/hr.md`（真实领域边界、状态机、权限码、跨服务事件、数据权限与 API 契约）。
  - **重写** `docs/master.md`、`docs/inventory.md`、`docs/finance.md`、`docs/sales.md`、`docs/manufacturing.md`：彻底移除 35 行 CLI 占位文本，以真实源码、表结构、迁移编号、MQ 契约与权限码写实。
  - **修改** `scaffold/catalog/modules.yaml`：为 `project` / `hr` 补齐 `docs` 声明；登记 `service-manufacturing` / `service-project` / `service-hr` 至 `docs/docs-manifest.yaml`（`type: module-guide`，自动进入 `engineering` 组）。
  - **更新** `docs/preset-dependency-matrix.md`、`docs/preset-quick-selection.md`、`README.md`（中文源，四语同步在 WP-WIKI-07 收口）纳入 `erp-full` 预设与 `procurement -> master` 新依赖闭包。
- **Step 局部验收（L1）**：
  - **验收标准**：7 篇模块事实文档均无“只提供安全的服务骨架”残留字样；CLI `catalog.test.js` + `presets.test.js` 全绿；`docs:links:check` 通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js dist/test/presets.test.js && npm run docs:links:check"
    ```

#### WP-WIKI-01 总体验收（L2）
- **验什么**：`documentation` 全套测试 + `cli` `docs:links:check` + `docs:sensitive:check` 全部通过，确认骨架升级与 7 份模块事实文档零断链、零敏感信息。
- **不验什么**：不验四语审校完备性（留待 WP-WIKI-07）。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "npm test"
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:links:check && npm run docs:sensitive:check"
  ```

---

### WP-WIKI-02：真实测试数据闭环实跑与四语分步截图采集（上：工作台、主数据、销售、库存、制造）

- **WP 目标与可交付价值**：在运行中的 `omni-stack` Docker 栈上用真实测试数据完整跑通全部 ERP 业务闭环（验证每个新增功能真实可用，发现阻断缺陷当场最小修复并原地替换），并采集工作台、主数据/参照数据、销售、库存、制造 5 大域的四语 1440×900 真实界面截图。
- **前置读取清单（D5）**：
  - `docs/plans/erp-wiki-enhancement/handoff.md`（WP-WIKI-01 结论）
  - `scripts/fixtures/capture-asset-current-tutorial.mjs`、`scripts/fixtures/erp-repair-browser.mjs`、`scripts/fixtures/erp-business-trade-ledger.mjs`
  - `omni-frontend/e2e-docs/screenshot-manifest.yaml`、`omni-frontend/e2e-docs/screenshot-coverage.yaml`

#### WP-WIKI-02-S01：编写并实跑统一业务剧本数据脚本 `erp-wiki-story-seed.mjs`
- **改动文件与内容**：
  - **新增** `scripts/fixtures/erp-wiki-story-seed.mjs`：通过 Docker 容器连接运行中的 `http://omni-frontend:3000`（使用受控测试身份与真实业务 REST 接口），幂等执行“智造商贸”全套真实数据闭环：
    1. 校验/创建仓库 `WH-WIKI-01` 与库位 `LOC-A01`、会计科目、外币汇率与税务配置；
    2. 在 CRM 创建新客户、在 SRM 审批供应商、在采购创建普通物料 → 实测 RocketMQ 自动收敛至 `omni-master`（`md_partner` / `md_sku` / `md_source_mapping`）；另造 1 个未映射客户用于演示销售 409 拦截与前端补建，1 条冲突记录用于演示 `md_match_review(PENDING)`；
    3. 执行采购直采/PO（10 件 @100）→ 收货验收 6 件 → 库存待检放行入库（验证移动加权平均成本）→ 财务三单匹配（先试 8 件触发零容差差异，再 6 件匹配通过）→ 供应商付款审批与核销；
    4. 执行销售报价→订单（4 件 @150）→ 预留出库 → 应收回款核销 → 银行对账单导入对账 → 盘点差异录入与审批；
    5. 执行制造 BOM/工时费率 → MRP 计划运行（触发未映射物料警告与正常计划）→ 工单领料报工完工与成本归集；
    6. 执行项目立项/工时/费控/盈利汇总，以及 HR 员工/考勤/请假审批/薪资输入与付款交接；
    7. 执行期末试算平衡检查并保留未锁期/可演示关账状态，输出脱敏的 `story-manifest.json`（含全部真实单号、数量、金额勾稽表）至仓外临时目录。
  - **缺陷兜底纪律（D8）**：若上述任意真实接口报错阻断闭环，立刻定位根因，仅做最小代码修复 + 回归单测 + Docker 单版本原地替换对应服务，再重跑脚本直至 100% 绿灯。
- **Step 局部验收（L1）**：
  - **验收标准**：`erp-wiki-story-seed.mjs` 在 Docker 容器内退出码 `0`；`story-manifest.json` 记录全部 7 大业务域真实返回 ID 且借贷/库存数量勾稽核对无误。
  - **验收步骤**：
    ```powershell
    docker run --rm --network omni-stack_default -v "${PWD}:/workspace" -v "${env:TEMP}\omni-wiki-evidence:/evidence" -w /workspace -e BASE_URL=http://omni-frontend:3000 -e STORY_OUT=/evidence/story-manifest.json node:22-bookworm-slim node scripts/fixtures/erp-wiki-story-seed.mjs
    ```

#### WP-WIKI-02-S02：采集工作台新 IA 与主数据/参照数据四语截图
- **改动文件与内容**：
  - **新增** `scripts/fixtures/capture-workspace-mdm-tutorial.mjs`：基于 Playwright Docker 镜像（`mcr.microsoft.com/playwright:v1.61.1-noble`）连接 `http://omni-frontend:3000`，自动遍历 `zh-CN` / `en-US` / `ja-JP` / `ko-KR` 采集 `1440×900` 截图（断言 0 Console 错、0 原始 i18n 键、0 4xx/5xx）：
    - **新工作台（替换过时旧图 + 新增）**：`platform-workspace.png`（概览 4 业务信号卡 + 2 系统卡 + 右轨）、`platform-workspace-apps.png`（全宽 5 域 16 模块目录，`master` 在平台与治理，`base` 显示字典与编码）、`platform-app-drawer.png`（顶栏抽屉）、`platform-approvals.png`、`platform-jobs.png`、`platform-dict-encoding.png`；
    - **主数据与 4 类参照数据**：`master-overview.png`、`master-legal-entity.png`、`master-sku-dict-select.png`（展示受控单位/品类下拉）、`master-partner.png`、`master-source-mapping.png`、`master-source-mapping-import.png`（导入弹窗）、`inventory-warehouse-locations.png`（仓库表 + 库位抽屉）、`finance-account.png`、`finance-exchange-rate.png`、`finance-tax-config.png`。
- **Step 局部验收（L1）**：
  - **验收标准**：16 场景 × 4 语言 = 64 张 PNG 全部生成于仓外 `${env:TEMP}\omni-wiki-evidence\part1\`，脚本退出码 `0`，JSON 回执记录每张图真实尺寸 `1440×900` 与 SHA-256。
  - **验收步骤**：
    ```powershell
    docker run --rm --init --shm-size=1gb --network omni-stack_default -v "${PWD}:/workspace" -v "${env:TEMP}\omni-wiki-evidence:/evidence" -w /workspace -e E2E_RUNTIME_MODE=external -e E2E_BASE_URL=http://omni-frontend:3000 -e E2E_ARTIFACT_DIR=/evidence/part1 mcr.microsoft.com/playwright:v1.61.1-noble node scripts/fixtures/capture-workspace-mdm-tutorial.mjs
    ```

#### WP-WIKI-02-S03：采集销售、库存与制造全流程四语截图
- **改动文件与内容**：
  - **新增** `scripts/fixtures/capture-sales-inventory-mfg-tutorial.mjs`：同样按四语 `1440×900` 采集：
    - **销售**：`sales-overview.png`、`sales-quote-list.png`、`sales-quote-409-mapping-guide.png`（409 缺失映射引导弹窗）、`sales-order-fulfillment.png`（订单与发货/退货）；
    - **库存**：`inventory-overview.png`、`inventory-receipt-status.png`、`inventory-balance-avg-cost.png`、`inventory-stocktake.png`；
    - **制造**：`manufacturing-overview.png`、`manufacturing-rate.png`、`manufacturing-plan-unmapped-alert.png`（MRP 与未映射告警横幅）、`manufacturing-work-order.png`、`manufacturing-cost.png`。
- **Step 局部验收（L1）**：
  - **验收标准**：13 场景 × 4 语言 = 52 张 PNG 全部生成于 `${env:TEMP}\omni-wiki-evidence\part1\`，0 原始 i18n 键、0 控制台报错。
  - **验收步骤**：
    ```powershell
    docker run --rm --init --shm-size=1gb --network omni-stack_default -v "${PWD}:/workspace" -v "${env:TEMP}\omni-wiki-evidence:/evidence" -w /workspace -e E2E_RUNTIME_MODE=external -e E2E_BASE_URL=http://omni-frontend:3000 -e E2E_ARTIFACT_DIR=/evidence/part1 mcr.microsoft.com/playwright:v1.61.1-noble node scripts/fixtures/capture-sales-inventory-mfg-tutorial.mjs
    ```

#### WP-WIKI-02-S04：视觉抽检、资产入库与第一批清单登记
- **改动文件与内容**：
  - 对关键场景截图逐一调用 `read_file` 视觉核验（确认文字清晰、表格有真实业务数据、弹窗无遮挡、无敏感凭证泄露）。
  - 将审核通过的四语 PNG 复制纳入 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`。
  - 生成脱敏溯源回执 `docs/reference/evidence/erp-wiki-part1.json`，更新 `omni-frontend/e2e-docs/screenshot-manifest.yaml` 与 `screenshot-coverage.yaml`（登记 `master`、`sales`、`inventory`、`manufacturing` 及更新后的 `platform` 场景 SHA-256）。
- **Step 局部验收（L1）**：
  - **验收标准**：`docs:screenshots:check` 零错误通过，全部新增截图 PNG 字节 SHA-256 与清单一致。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:screenshots:check
    ```

#### WP-WIKI-02 总体验收（L2）
- **验什么**：确认真实业务剧本全部 7 域走通无阻断 Bug，第一批 29 场景 × 4 语 = 116 张真实截图完整入库、通过视觉审校且 `screenshot-manifest.yaml` 校验 0 错误。
- **不验什么**：不重复 L1 单脚本运行；不验财务/项目/人力截图（WP-WIKI-03）。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:screenshots:check && node scripts/screenshot-manifest-sync.mjs --check"
  ```

---

### WP-WIKI-03：真实测试数据四语分步截图采集（下：财务月结、项目、人力与采购/资产增量）

- **WP 目标与可交付价值**：补齐财务三大分组、项目、人力以及采购/资产 ERP 扩展能力的全部四语真实截图与溯源登记，使全站截图资产达到 100% 业务全覆盖。
- **前置读取清单（D5）**：
  - `docs/plans/erp-wiki-enhancement/handoff.md`（WP-WIKI-02 结论与 `story-manifest.json` 摘要）
  - `omni-frontend/e2e-docs/screenshot-manifest.yaml`、`screenshot-coverage.yaml`

#### WP-WIKI-03-S01：采集财务三大分组（总账、往来、资金税务）四语截图
- **改动文件与内容**：
  - **新增** `scripts/fixtures/capture-finance-tutorial.mjs`：采集四语 `1440×900` 截图：
    - `finance-overview.png`、`finance-voucher-detail.png`（凭证列表与分录借贷详情）、`finance-posting-exception.png`（过账异常与重试）、`finance-closing-statements.png`（试算平衡/财务报表/月结）、`finance-stocktake-accounting.png`（盘点差异核算）、`finance-invoice-match.png`（三单匹配与零容差差异）、`finance-supplier-payment.png`、`finance-ar-ledger.png`、`finance-bank-statement.png`、`finance-tax-receipt.png`、`finance-project-finance.png`、`finance-payroll-payment.png`。
- **Step 局部验收（L1）**：
  - **验收标准**：12 场景 × 4 语言 = 48 张 PNG 全部生成于 `${env:TEMP}\omni-wiki-evidence\part2\`，0 Console 错、0 原始 i18n 键。
  - **验收步骤**：
    ```powershell
    docker run --rm --init --shm-size=1gb --network omni-stack_default -v "${PWD}:/workspace" -v "${env:TEMP}\omni-wiki-evidence:/evidence" -w /workspace -e E2E_RUNTIME_MODE=external -e E2E_BASE_URL=http://omni-frontend:3000 -e E2E_ARTIFACT_DIR=/evidence/part2 mcr.microsoft.com/playwright:v1.61.1-noble node scripts/fixtures/capture-finance-tutorial.mjs
    ```

#### WP-WIKI-03-S02：采集项目与人力资源四语截图
- **改动文件与内容**：
  - **新增** `scripts/fixtures/capture-project-hr-tutorial.mjs`：采集四语 `1440×900` 截图：
    - **项目**：`project-overview.png`、`project-list-tasks.png`、`project-timesheet.png`、`project-profit.png`；
    - **人力**：`hr-overview.png`、`hr-employee.png`、`hr-attendance.png`、`hr-leave.png`、`hr-payroll.png`。
- **Step 局部验收（L1）**：
  - **验收标准**：9 场景 × 4 语言 = 36 张 PNG 全部生成，0 报错。
  - **验收步骤**：
    ```powershell
    docker run --rm --init --shm-size=1gb --network omni-stack_default -v "${PWD}:/workspace" -v "${env:TEMP}\omni-wiki-evidence:/evidence" -w /workspace -e E2E_RUNTIME_MODE=external -e E2E_BASE_URL=http://omni-frontend:3000 -e E2E_ARTIFACT_DIR=/evidence/part2 mcr.microsoft.com/playwright:v1.61.1-noble node scripts/fixtures/capture-project-hr-tutorial.mjs
    ```

#### WP-WIKI-03-S03：补采采购与资产 ERP 扩展场景四语截图
- **改动文件与内容**：
  - **新增** `scripts/fixtures/capture-procurement-asset-erp-ext.mjs`：采集四语 `1440×900` 截图：
    - `procurement-direct-order-return.png`（直采与供应商退货）、`asset-category-dict-select.png`（`asset_category` 受控字典下拉）、`asset-stocktake-dialog.png`（资产盘点弹窗）。
- **Step 局部验收（L1）**：
  - **验收标准**：3 场景 × 4 语言 = 12 张 PNG 全部生成，0 报错。
  - **验收步骤**：
    ```powershell
    docker run --rm --init --shm-size=1gb --network omni-stack_default -v "${PWD}:/workspace" -v "${env:TEMP}\omni-wiki-evidence:/evidence" -w /workspace -e E2E_RUNTIME_MODE=external -e E2E_BASE_URL=http://omni-frontend:3000 -e E2E_ARTIFACT_DIR=/evidence/part2 mcr.microsoft.com/playwright:v1.61.1-noble node scripts/fixtures/capture-procurement-asset-erp-ext.mjs
    ```

#### WP-WIKI-03-S04：第二批视觉审校、资产入库与全量截图清单验收
- **改动文件与内容**：
  - 视觉抽检关键截图 → 复制全部审核通过的四语 PNG 入 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`。
  - 生成脱敏回执 `docs/reference/evidence/erp-wiki-part2.json`，更新 `screenshot-manifest.yaml` 与 `screenshot-coverage.yaml`（补全 `finance`、`project`、`hr` 及 `procurement`/`asset` 扩展流）。
- **Step 局部验收（L1）**：
  - **验收标准**：`docs:screenshots:check`、`screenshot-manifest-sync.mjs --check` 与 `docs:sensitive:check` 全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:screenshots:check && node scripts/screenshot-manifest-sync.mjs --check && npm run docs:sensitive:check"
    ```

#### WP-WIKI-03 总体验收（L2）
- **验什么**：全仓所有新增 ERP 业务模块（7 个）+ 新工作台 + 采购/资产扩展的 53 场景 × 4 语 = 212 张新/换截图全部完成入库、SHA-256 锁定、覆盖契约闭合，且全部来源真实运行数据。
- **不验什么**：不验中文/四语正文写作（WP-WIKI-04~07）。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:screenshots:check && npm run docs:sensitive:check"
  ```

---

### WP-WIKI-04：全功能图文使用教程（WIKI-03）新增 7 篇 ERP 教程与 3 篇既有教程翻新

- **WP 目标与可交付价值**：以“智造商贸”贯通业务剧本与真实分步截图为核心，完成全部 7 个 ERP 新模块图文使用教程（中文源）并翻新平台/采购/资产 3 篇既有教程，让任何业务用户或新成员都能“照着截图一步一步把整套 ERP 跑起来”。
- **前置读取清单（D5）**：
  - `docs/plans/erp-wiki-enhancement/handoff.md`（WP-WIKI-02/03 截图清单与 `story-manifest.json` 真实单号/金额）
  - `docs/wiki/usage-platform.md`、`usage-procurement.md`、`usage-asset.md`
  - `docs/scripts/usage-articles.test.mjs`（重申无代码、无 `/blob/` 红线）

#### WP-WIKI-04-S01：翻新 `docs/wiki/usage-platform.md`（对齐新工作台 IA 与「字典与编码」）
- **改动文件与内容**：
  - **重写** `docs/wiki/usage-platform.md`：
    - 开篇 3 句直入工作台日常开工体验，免责/验证边界折叠至文末 `<details>`；
    - 全面更新工作台章节：4 视角二级导航（`overview` / `apps` / `approvals` / `jobs`）、主栏 4 张业务信号卡与 2 张系统卡、5 业务域 16 模块全宽目录（`master` 在平台与治理，`hr` 在人力与组织）、顶栏全局「应用」抽屉、`/admin/dashboard` 运维收口与纯业务账号自动回落；
    - 第四节更名为「字典与编码」并补充与主数据、领域参照数据的分工口诀 + Mermaid 导航图 + 新截图；
    - 文末增加跳转 `WIKI-16`（工作台 IA 原理）与 `usage-master.md` 的传送门。
- **Step 局部验收（L1）**：
  - **验收标准**：`usage-platform.md` 中不再出现“九个应用”“在同一个页面里，不必在三个页面之间切换”“基础数据”等过时表述；满足无非 Mermaid 代码块约束。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/usage-articles.test.mjs"
    ```

#### WP-WIKI-04-S02：新增 `docs/wiki/usage-master.md` 与 `docs/wiki/usage-sales.md`
- **改动文件与内容**：
  - **新增** `docs/wiki/usage-master.md`（`wiki_section: WIKI-03`, `wiki_order: 6`, `article_kind: usage`）：按角色/前提/入口/动作/预期/排障结构，结合真实截图讲解法人、SKU 受控字典、双角色客商、来源映射自动同步与手动导入弹窗、冲突复核，以及 4 个领域参照数据独立治理页（仓库与库位抽屉、会计科目、外币汇率、税务配置），配 Hub-and-Spoke 业务视角 Mermaid 图与 `WIKI-15` 原理传送门。
  - **新增** `docs/wiki/usage-sales.md`（`wiki_section: WIKI-03`, `wiki_order: 7`, `article_kind: usage`）：串联 CRM 商机 → 报价单 → **故意演示缺失主数据映射触发 409 → 一键跳转预填页补建 → 重试下单成功** → 订单确认/预留/出库/退货 → 跳转财务应收，配销售状态机 Mermaid 图与 `WIKI-14` 传送门。
- **Step 局部验收（L1）**：
  - **验收标准**：两篇均引用的全部截图存在于 `docs/images/zh-CN/`，且通过 `usage-articles.test.mjs`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:links:check
    ```

#### WP-WIKI-04-S03：新增 `docs/wiki/usage-inventory.md` 与 `docs/wiki/usage-manufacturing.md`
- **改动文件与内容**：
  - **新增** `docs/wiki/usage-inventory.md`（`WIKI-03`, `wiki_order: 8`, `article_kind: usage`）：仓库与库位 → 采购收货待检区 → 质检放行 → 移动加权平均成本实时重算案例（用真实数字算给读者看）→ 销售预留出库与禁负库存 → 库存盘点与差异提交审批，配库存流转 Mermaid 图。
  - **新增** `docs/wiki/usage-manufacturing.md`（`WIKI-03`, `wiki_order: 9`, `article_kind: usage`）：工作中心费率 → BOM 与工艺路线 → 运行 MRP 物料需求计划（重点讲未映射采购物料的警告横幅与处理路径）→ 生产工单领料、报工、质检完工、报废 → 工单成本归集与在制品核对，配制造执行 Mermaid 图。
- **Step 局部验收（L1）**：
  - **验收标准**：链接与图片全有效，符合 `usage` 规范。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:links:check
    ```

#### WP-WIKI-04-S04：新增 `docs/wiki/usage-finance.md`、`docs/wiki/usage-project.md` 与 `docs/wiki/usage-hr.md`
- **改动文件与内容**：
  - **新增** `docs/wiki/usage-finance.md`（`WIKI-03`, `wiki_order: 10`, `article_kind: usage`）：按财务三大分组（总账与核算、往来与结算、资金与税务）串联真实剧本：科目/汇率/税务基础配置 → **三单匹配（8 件超量零容差拦截 vs 6 件通过清暂估）** → 供应商付款审批核销 → 销售应收回款 → 银行回单对账 → 税务回执 → 盘点差异核算 → 过账异常重放 → 凭证借贷下钻 → 试算平衡、三大报表与月结锁期，配业财资金流 Mermaid 图。
  - **新增** `docs/wiki/usage-project.md`（`WIKI-03`, `wiki_order: 11`, `article_kind: usage`）：项目立项预算 → 成员工时填报审批 → 采购/销售行归属项目与项目借支报销付款 → 项目盈利看板下钻总账。
  - **新增** `docs/wiki/usage-hr.md`（`WIKI-03`, `wiki_order: 12`, `article_kind: usage`）：员工档案 → 考勤汇总 → 请假审批（含 Flowable 直属回避）→ 外部薪资输入与确认 → 财务薪资付款审批交接。
- **Step 局部验收（L1）**：
  - **验收标准**：3 篇图文教程全部图片路径与内部链接有效，无非 Mermaid 代码块。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:links:check
    ```

#### WP-WIKI-04-S05：增量更新 `usage-procurement.md` 与 `usage-asset.md`，并登记 7 篇新教程至 `docs-manifest.yaml`
- **改动文件与内容**：
  - **修改** `docs/wiki/usage-procurement.md`：补充直采下单、供应商退货与贷项、普通物料收货进入库存待检区与财务暂估/三单匹配的清晰衔接（修正原 L320 易误导表述，增加跳转 `usage-inventory.md` / `usage-finance.md` 链接）+ 采购流程 Mermaid 图 + 折叠文末边界声明。
  - **修改** `docs/wiki/usage-asset.md`：补充 `asset_category` 受控字典下拉、资产盘点（`StocktakeDialog`）实操步骤与截图、固定资产与财务折旧衔接说明 + 资产生命周期 Mermaid 图。
  - **修改** `docs/docs-manifest.yaml`：先为 7 篇新教程登记 `zh-CN` 源条目（`wiki_section: WIKI-03`, `article_kind: usage`），刷新中文源摘要。
- **Step 局部验收（L1）**：
  - **验收标准**：`usage-articles.test.mjs` 对全部 `WIKI-03` 篇目 100% 通过；`docs:links:check` 0 报错。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/usage-articles.test.mjs"
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:links:check
    ```

#### WP-WIKI-04 总体验收（L2）
- **验什么**：`WIKI-03` 全部 12 篇图文使用教程在中文视角下的完整性、Mermaid 图表覆盖（12/12 篇均有图）、截图存在性、`usage` 无代码约束与跨篇链接闭环。
- **不验什么**：不验三语译文（WP-WIKI-07）。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/usage-articles.test.mjs"
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:links:check && npm run docs:sensitive:check"
  ```

---

### WP-WIKI-05：深入浅出的三大新增技术原理专栏（WIKI-14 / 15 / 16）与预设章节升级（WIKI-04）

- **WP 目标与可交付价值**：打造全站最具技术吸引力的 11 篇深入浅出原理深潜文章（ERP 业财闭环、MDM 异步收敛、云控制台工作台 IA 治理），外加 `erp-full` 预设指南与首页 17 组全景导航，让架构师和后端/前端工程师读得津津有味、直接能看懂源码设计哲学。
- **前置读取清单（D5）**：
  - `docs/plans/erp-wiki-enhancement/handoff.md`（WP-WIKI-04 结论）
  - `docs/design/mdm-governance.md`、`docs/design/workspace-ia.md`、`docs/wiki/presets-overview.md`、`docs/wiki/preset-full.md`、`docs/wiki/index.md`
  - 待摘录核心源码：`SalesOrderServiceImpl.java`、`ManufacturingPlanServiceImpl.java`、`MasterSourceSyncServiceImpl.java`、`MasterSourceSyncConsumer.java`、`workspace-signals.ts`、`workspace-telemetry.ts`、`omni-inventory` / `omni-finance` 核心过账与加权平均类。

#### WP-WIKI-05-S01：编写 WIKI-14《ERP 跨模块业财闭环架构》（4 篇）
- **改动文件与内容**：
  - **新增** `docs/wiki/erp-architecture-panorama.md`（`WIKI-14`, `order: 0`）：《一张订单如何撬动七个微服务》——用全景 Mermaid 时序图拆解跨服务边界、幂等动作键（`sourceActionId`）、十进制字符串金额与雪花 ID 防精度丢失。
  - **新增** `docs/wiki/erp-inventory-valuation.md`（`WIKI-14`, `order: 1`）：《库存流水与移动加权平均：为什么禁止负库存与直接改余额》——直觉陷阱对比 + 并发预留扣减状态机 + 真实 `<!-- omni:source -->` 片段。
  - **新增** `docs/wiki/erp-auto-posting-closing.md`（`WIKI-14`, `order: 2`）：《单据驱动自动过账：从收货暂估、三单匹配到月结锁期》——借贷分录如何由规则表驱动、不可变凭证+红字冲销哲学、异常队列重放与锁期迟到消息处置 + 真实源码摘录。
  - **新增** `docs/wiki/erp-mfg-project-hr-integration.md`（`WIKI-14`, `order: 3`）：《制造 MRP、工单成本与项目/人力跨界归集》——BOM 展开、工单 WIP 归集、项目工时与薪资跨模块入账的解耦边界。
- **Step 局部验收（L1）**：
  - **验收标准**：4 篇均含 ≥1 张 Mermaid 图、≥1 组“直觉陷阱 vs 工程解法”对比、全部 `<!-- omni:source -->` 通过 `source-excerpts.test.mjs`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/source-excerpts.test.mjs"
    ```

#### WP-WIKI-05-S02：编写 WIKI-15《主数据治理（MDM）与 Hub-and-Spoke 异步收敛》（4 篇）
- **改动文件与内容**：
  - **新增** `docs/wiki/mdm-why-hub-and-spoke.md`（`WIKI-15`, `order: 0`）：《为什么 CRM 客户、SRM 供应商和物料不能硬塞进一张表》——拆解微服务行级权限（`@ServiceDataScope`）、独立生命周期与双写/三写根因。
  - **新增** `docs/wiki/mdm-authority-boundaries.md`（`WIKI-15`, `order: 1`）：《三层权威边界：主数据、字典编码与领域参照数据》——一张表讲清“什么时候进 `omni-master`、什么时候进 `字典与编码`、什么时候留在领域服务”，附 4 个新参照数据菜单归属决策。
  - **新增** `docs/wiki/mdm-event-sync-inbox.md`（`WIKI-15`, `order: 2`）：《Hub-and-Spoke 事件收敛：Outbox + RocketMQ + `md_sync_inbox`》——完整时序图 + 显式 `ServiceIdentityContext` 租户上下文 + 唯一键去重 + 税号冲突转 `md_match_review(PENDING)` + 真实 `MasterSourceSyncConsumer` / `MasterSourceSyncServiceImpl` 源码摘录。
  - **新增** `docs/wiki/mdm-fallback-and-guardrails.md`（`WIKI-15`, `order: 3`）：《映射缺失时的两种哲学：销售 409 严拦截 vs 制造 MRP 软告警，与 CLI 防漂移单测》——含 `SalesOrderServiceImpl`、`ManufacturingPlanServiceImpl` 与 `catalog.test.ts` 源码摘录。
- **Step 局部验收（L1）**：
  - **验收标准**：`source-excerpts.test.mjs` 零错误通过，Mermaid 图与双向传送门齐全。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/source-excerpts.test.mjs"
    ```

#### WP-WIKI-05-S03：编写 WIKI-16《云控制台工作台 IA 与信号卡治理》（3 篇）
- **改动文件与内容**：
  - **新增** `docs/wiki/workspace-ia-evolution.md`（`WIKI-16`, `order: 0`）：《从“应用墙”到“行动桌面”：工作台为什么做减法重构》——Before/After 结构对比图、单默认落点与 `/admin/dashboard` 运维收口。
  - **新增** `docs/wiki/workspace-navigation-and-perf.md`（`WIKI-16`, `order: 1`）：《16 模块 5 域同源导航与 `mountedTabs` 懒挂载优化》——如何一份数据源同时驱动 `apps` 全宽目录、顶栏抽屉与跨模块搜索，以及零冗余首屏请求的权限+部署双门控。
  - **新增** `docs/wiki/workspace-signal-governance-telemetry.md`（`WIKI-16`, `order: 2`）：《把产品治理写进单元测试，与零 PII 轻量遥测》——容量 `4/4` 上限 + `painPointStatement` 反套话正则门禁 + `POST /_ws_beacon`（Nginx 204）与 FNV-1a 同期 A/B 分桶 + 真实源码摘录。
- **Step 局部验收（L1）**：
  - **验收标准**：`source-excerpts.test.mjs` 零错误通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/source-excerpts.test.mjs"
    ```

#### WP-WIKI-05-S04：升级 `WIKI-04` 预设章节（新增 `preset-erp-full.md`）并更新 `docs/wiki/index.md`
- **改动文件与内容**：
  - **新增** `docs/wiki/preset-erp-full.md`（`WIKI-04`, `order: 6`）：完整介绍 `erp-full` 预设（15 显式模块 → 21 模块闭包 / 23 服务 / 端口 `8108–8114` / 推荐硬件与启动验证步骤），配预设分层 Mermaid 图。
  - **修改** `docs/wiki/presets-overview.md`、`preset-full.md`、`preset-supply-chain.md`：统一更新为**六种预设**、补齐选型决策树 Mermaid 图、修正 `supply-chain` 与 `full` 纳入 `master`（`8108`）后的新闭包与菜单规模。
  - **修改** `docs/wiki/index.md`：更新首表为 **17 组章节**（纳入 `WIKI-14..16`）、目录职责改为“六种预设”、修正第 47 行远端说明（`origin` 为 GitHub，`gitee` 为 Gitee 同步远端）。
  - **修改** `docs/docs-manifest.yaml`：登记上述 12 篇新增文档（`WIKI-14..16` 11 篇 + `preset-erp-full.md`）。
- **Step 局部验收（L1）**：
  - **验收标准**：`index.md` 首表恰好 17 行；`source-excerpts.test.mjs` 与 `docs:links:check` 全部通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/source-excerpts.test.mjs"
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:links:check
    ```

#### WP-WIKI-05 总体验收（L2）
- **验什么**：全部 11 篇新增技术专栏 + `preset-erp-full.md` + `index.md` 的源码摘录真实性（`source-excerpts.test.mjs`）、链接完整性（`docs:links:check`）与敏感词检查。
- **不验什么**：不验三语译文（WP-WIKI-07）。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/source-excerpts.test.mjs scripts/publish-upstream.test.mjs"
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:links:check && npm run docs:sensitive:check"
  ```

---

### WP-WIKI-06：既有核心 Wiki 全文通读与可读性系统优化（WIKI-02 / 05~13 & CRM/SRM 教程）

- **WP 目标与可交付价值**：把原有“高严谨但略显枯燥”的既有核心 Wiki 全面拉齐到新版“深入浅出、图文并茂、有阅读张力”的水准，消除全站剩余的 0 Mermaid 盲区与事实漂移。
- **前置读取清单（D5）**：
  - `docs/plans/erp-wiki-enhancement/handoff.md`（WP-WIKI-05 结论）
  - 既有章节代表篇目（`WIKI-02`、`WIKI-05..13`、`usage-crm.md`、`usage-srm.md`）

#### WP-WIKI-06-S01：优化 `WIKI-02`（Harness）、`WIKI-08`（common）与 `WIKI-09`（二次开发）
- **改动文件与内容**：
  - **修改** `docs/wiki/harness-what-and-why.md`、`harness-omni-stack-practice.md`、`harness-secondary-development.md`：补充 Harness 闭环 Mermaid 图，修正 `harness-secondary-development.md:167`“五预设”→“六预设”，增加 `::: tip` 关键直觉卡片。
  - **修改** `docs/wiki/common-core.md`、`common.md`、`common-mybatis.md`、`common-mqlog.md`：增加“直觉陷阱 vs 工程解法”心智模型卡片与双向跳转至 `WIKI-14/15` 的实践案例。
- **Step 局部验收（L1）**：
  - **验收标准**：`source-excerpts.test.mjs` 与 `docs:links:check` 通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/source-excerpts.test.mjs"
    ```

#### WP-WIKI-06-S02：优化零图重灾区 `WIKI-11`（日志）、`WIKI-12`（MQ）与 `WIKI-13`（定时任务）
- **改动文件与内容**：
  - **修改** `docs/wiki/logging-principles.md`、`logging-pipeline.md`：补齐三类日志分流与 Alloy/Loki 采集 Mermaid 图及 `::: tip` 选型口诀。
  - **修改** `docs/wiki/mq-principles.md`、`mq-outbox.md`、`mq-relay.md`、`mq-practice.md`：补齐 Outbox 状态机 + 指数退避重试 Mermaid 图，并在 `mq-practice.md` 串联 `omni-master` 主数据自动收敛作为活案例。
  - **修改** `docs/wiki/distributed-jobs-principles.md`、`distributed-jobs-usage.md`、`distributed-jobs-recovery.md`：补齐双轨调度 Mermaid 图，并将 `distributed-jobs-usage.md` 入口表述与新工作台独立 `jobs` 视角对齐。
- **Step 局部验收（L1）**：
  - **验收标准**：`WIKI-11 / 12 / 13` 均消灭“0 Mermaid 图”状态；`source-excerpts.test.mjs` 全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/source-excerpts.test.mjs"
    ```

#### WP-WIKI-06-S03：优化 `WIKI-05`（认证）、`WIKI-06`（多租户）、`WIKI-07`（工作流）、`WIKI-10`（可观测）及 `usage-crm.md` / `usage-srm.md`
- **改动文件与内容**：
  - **修改** `docs/wiki/authentication-oauth2.md`（同步 `/admin/dashboard` 运维收口与 `/workspace` 落点）、`authentication-principles.md`、`tenancy-principles.md`、`workflow-principles.md`、`observability-principles.md`：统一提炼开篇钩子、`::: tip` / `::: warning` 呼吸块与跨章节传送门（不破坏既有经校验的源码摘录与精准事实）。
  - **修改** `docs/wiki/usage-crm.md`、`docs/wiki/usage-srm.md`：将前置免责/取证口径收口至文末 `<details>`，补齐模块状态机 Mermaid 图，并增加指向 `usage-sales.md` / `usage-master.md`（客户/供应商自动收敛至主数据）的双向传送门。
- **Step 局部验收（L1）**：
  - **验收标准**：`usage-articles.test.mjs`、`source-excerpts.test.mjs`、`docs:links:check` 全部通过。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/usage-articles.test.mjs scripts/source-excerpts.test.mjs"
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:links:check
    ```

#### WP-WIKI-06 总体验收（L2）
- **验什么**：全站所有中文 Wiki 篇目均完成可读性升级、零死链、全部 `omni:source` 摘录 100% 匹配最新源码、全部 `usage` 篇严守无代码约束。
- **不验什么**：不验三语译文（WP-WIKI-07）。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/usage-articles.test.mjs scripts/source-excerpts.test.mjs scripts/publish-upstream.test.mjs"
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:links:check && npm run docs:sensitive:check"
  ```

---

### WP-WIKI-07：全量四语同步（en-US / ja-JP / ko-KR）、ADR-0005 逐篇审校与质量门归零

- **WP 目标与可交付价值**：将本轮全部新增与修订的中文文档同步至 `en-US`、`ja-JP`、`ko-KR` 三语，按 `ADR-0005` 逐篇完成 5 维语义审校与证据留存，使仓库全部严格文档质量门（含严格 `docs:i18n:check`）零豁免通过。
- **前置读取清单（D5）**：
  - `docs/plans/erp-wiki-enhancement/handoff.md`（WP-WIKI-01~06 全部改动中文源清单）
  - `tools/omni-cli/scripts/translation-review.mjs`、`docs/adr/0005-authorized-antigravity-translation-review.md`

#### WP-WIKI-07-S01：刷新中文源摘要并完成全部新增/修订文档的英文版（`.en.md`）
- **改动文件与内容**：
  - 运行 `docs:source-digests:refresh` 自动刷新 `docs/docs-manifest.yaml` 中所有变动中文源的 `source_sha256`（并自动降级受影响的旧译文状态）。
  - 逐篇编写/同步所有新增与改写文档的英文版（`.en.md`，含 7 篇 ERP 事实文档、7 篇 ERP 教程、11 篇技术专栏、`preset-erp-full.en.md`、`README.en.md`、2 份预设矩阵、以及本轮翻新/优化的既有 Wiki 篇目），确保 `##` 标题数、Mermaid 英文标签、本地化截图路径 `../images/en-US/` 与链接全部准确。
- **Step 局部验收（L1）**：
  - **验收标准**：全部变动文档的 `.en.md` 均存在且 `docs:links:check` 无英文断链。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run docs:links:check
    ```

#### WP-WIKI-07-S02：完成全部新增/修订文档的日文版（`.jp.md`）与韩文版（`.kr.md`）
- **改动文件与内容**：
  - 逐篇编写/同步对应 `.jp.md` 与 `.kr.md`，严格保持术语一致（对齐 `omni-frontend/src/locales/{ja-JP,ko-KR}.ts` 中的菜单与字段译名）、本地化截图路径 `../images/{ja-JP,ko-KR}/` 与标题结构对等。
- **Step 局部验收（L1）**：
  - **验收标准**：`docs:i18n:content:check`（内容完整性与标题对等）与 `usage-articles.test.mjs`（四语无代码校验）全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "node --test scripts/usage-articles.test.mjs"
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run docs:links:check && npm run docs:i18n:content:check"
    ```

#### WP-WIKI-07-S03：按 `ADR-0005` 逐篇 5 维审校、落盘审校证据并刷新清单与复核队列
- **改动文件与内容**：
  - 逐篇对照中文源与三语译文核查 5 项维度（`coverage_and_meaning`、`technical_literals`、`security_and_failure_semantics`、`language_and_terminology`、`images_and_links`），修正任何语义偏差后，输出审校 JSON 至 `docs/reference/reviews/<doc-id>-2026-12-07.json`（含精确 LF SHA-256 与 `ADR-0005` `authorization_sha256`）。
  - 更新 `docs/docs-manifest.yaml` 中对应译文条目（`reviewer: Antigravity`, `review_type: AI_REVIEW`, `status: synchronized`, 精确摘要与证据路径）；运行 `docs-review-queue.mjs --generate` 刷新 `docs/i18n-review-queue.md`。
- **Step 局部验收（L1）**：
  - **验收标准**：严格 `docs:i18n:check`（不带 `--allow-draft`）与 `docs-review-queue.mjs --check` 退出码 `0`，待审队列为 `0`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "node scripts/docs-review-queue.mjs --generate && npm run docs:i18n:check && node scripts/docs-review-queue.mjs --check"
    ```

#### WP-WIKI-07-S04：全量 CLI 文档质量门零警告通关
- **改动文件与内容**：无新增正文（如有门禁提示细节偏差则就地修复并同步更新对应审校摘要）。
- **Step 局部验收（L1）**：
  - **验收标准**：`npm run test:quality-gates`、`screenshot-manifest-sync.mjs --check` 与 `docs:readme:check` 全部退出码 `0`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run test:quality-gates && node scripts/screenshot-manifest-sync.mjs --check"
    ```

#### WP-WIKI-07 总体验收（L2）
- **验什么**：全仓文档清单、四语审校证据、截图清单、链接、敏感词、README 衍生契约一次性联检 100% 绿灯。
- **不验什么**：不验 VitePress 浏览器爬虫与 `omni-frontend` 镜像构建（WP-WIKI-08）。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run test:quality-gates && npm run docs:i18n:content:check && node scripts/screenshot-manifest-sync.mjs --check"
  ```

---

### WP-WIKI-08：Docker 单版本站点构建替换与全站端到端总验收（L3）

- **WP 目标与可交付价值**：完成独立文档站（`compose.docs.yaml`）与内嵌 `/wiki/` 的 `omni-frontend` 单版本原地替换，执行官方四语 Playwright 浏览器全站爬虫验收与 Docker 单版本卫生终检，全流程签收归档。
- **前置读取清单（D5）**：`docs/plans/erp-wiki-enhancement/progress.md` 与 `handoff.md`（确认 WP-WIKI-01 ~ WP-WIKI-07 全部为 `PASSED`）。

#### WP-WIKI-08-S01：独立文档站构建与官方 Playwright 四语全站爬虫验收
- **改动文件与内容**：无源码改动；先跑 `documentation` 单元测+构建，再构建启动 `omni-stack-docs` 并跑 `browser-check.mjs`。
- **Step 局部验收（L1）**：
  - **验收标准**：
    1. `documentation` 测试全绿、`vitepress build` 0 dead links；
    2. `browser-check.mjs` 退出码 `0`：4 语言全部可达页面 HTTP 200、所有图片加载成功、全部 Mermaid 图渲染 SVG（0 `[data-diagram-error="true"]`）、17 组侧栏阅读顺序与索引表严格一致、本地搜索不跨语种泄露、390×844 移动端 0 水平溢出、旧废弃页返回真实 404、0 JS 报错。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation
    $oldDocImg = docker image inspect "omni-stack-wiki:local" --format "{{.Id}}" 2>$null
    docker compose -p omni-stack-docs -f compose.docs.yaml up -d --build
    if ($LASTEXITCODE -ne 0) { throw "DOCS_BUILD_FAILED" }
    $newDocImg = docker image inspect "omni-stack-wiki:local" --format "{{.Id}}"
    if ($oldDocImg -and $oldDocImg -ne $newDocImg) { docker image rm $oldDocImg }
    docker compose -p omni-stack-docs -f compose.docs.yaml --profile verify run --rm browser
    if ($LASTEXITCODE -ne 0) { throw "BROWSER_CHECK_FAILED" }
    docker compose -p omni-stack-docs -f compose.docs.yaml down
    ```

#### WP-WIKI-08-S02：单版本原地替换 `omni-frontend:latest`（嵌入新版 `/wiki/`）与内嵌实机走查
- **改动文件与内容**：无源码改动；重建并原地替换 `omni-frontend`，删除旧镜像，并在浏览器验证 `http://localhost:3000/`（官网 Wiki 首页）与 `http://localhost:3000/wiki/zh-CN/wiki/usage-finance.html`、`erp-architecture-panorama.html`、`mdm-event-sync-inbox.html`、`workspace-ia-evolution.html` 的真实渲染、Mermaid 图与截图加载。
- **Step 局部验收（L1）**：
  - **验收标准**：`omni-frontend` 运行镜像 ID 与最新 `:latest` 一致，旧镜像已删除；内嵌 `/wiki/` 四语切换、Mermaid 图、新 ERP 截图与搜索均 0 报错。
  - **验收步骤**：
    ```powershell
    $oldId = docker image inspect "omni-frontend:latest" --format "{{.Id}}"
    docker compose -p omni-stack --profile full build omni-frontend
    if ($LASTEXITCODE -ne 0) { throw "BUILD_FAILED_FRONTEND" }
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
    if ($LASTEXITCODE -ne 0) { throw "UP_FAILED_FRONTEND" }
    $newId = docker image inspect "omni-frontend:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-omni-frontend-1" --format "{{.Image}}"
    if ($newId -ne $runId) { throw "IMAGE_MISMATCH_FRONTEND" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
    docker image prune -f
    ```

#### WP-WIKI-08-S03：Docker 单版本卫生终检、D8 范围复核与账本归档（L3）
- **改动文件与内容**：更新 `docs/plans/erp-wiki-enhancement/{progress.md, handoff.md}` 全量标记 `PASSED`。
- **Step 局部验收（L3 全局总验收）**：
  - **验收标准**：
    1. 所有运行中的 `omni-stack` 服务（及 `omni-frontend`、`omni-stack-wiki:local`）均满足 `imageCount=1` 且运行容器 Image ID 严格等于当前镜像 ID；
    2. 悬空镜像（`dangling=true`）数量为 `0`，残留退出 `omni-stack-tools` 容器数量为 `0`；
    3. `git status` 检查确认位于保护开发分支 `feat-erp-wiki-enhancement`，无任何仓外临时文件、无未脱敏日志或私有配置混入工作区；
    4. 若本轮实测期间修复过任意后端/前端 Bug，须附带全量后端 `./mvnw clean install` 或前端 6 门禁全绿记录。
  - **验收步骤**：
    ```powershell
    docker images omni-frontend --format "{{.Repository}}:{{.Tag}} {{.ID}}"
    docker images omni-stack-wiki --format "{{.Repository}}:{{.Tag}} {{.ID}}"
    docker images -f "dangling=true" -q
    docker ps -a --filter "label=com.docker.compose.project=omni-stack-tools" --format "{{.Names}}"
    ```

---

## 六、风险与前向修复预案（纯单向修复，无回退设计）

| 风险 | 触发条件 | 前向缓解与修复措施 |
|---|---|---|
| **R1 真实剧本跑通时暴露 ERP 业务边界 Bug** | `WP-WIKI-02-S01` 串跑 7 大模块真实接口时某环节返回 4xx/5xx 或数据勾稽不平 | 严格按 D8 例外条款：立即定位根因 → 最小代码修复 + 回归单测 → Docker 单版本原地替换对应服务 → 记入 `handoff.md` → 重跑剧本直至全绿，绝不绕过或造假数据。 |
| **R2 Mermaid 图表在 VitePress 浏览器中出现语法或主题渲染报错** | 节点标签含未加引号的括号/冒号，或使用了不支持的图表类型 | 统一只用 `flowchart LR/TD`、`sequenceDiagram`、`stateDiagram-v2`、`erDiagram`，凡含特殊符号的节点标签一律双引号包裹；`browser-check.mjs` 自动拦截任何 `[data-diagram-error="true"]`。 |
| **R3 大批量新增四语文档导致 `docs:i18n:check` 摘要/标题数/审校字段失配** | 改了中文源后未刷新 `source_sha256` 或三语 `##` 标题数量不一致 | 统一经 `docs:source-digests:refresh` + `docs:i18n:content:check` + 逐篇生成 `docs/reference/reviews/*.json` + 严格 `docs:i18n:check` 兜底，发现即前向修齐。 |
| **R4 Playwright 截图中出现未翻译原始 i18n 键或空表格** | 某页面字段缺四语词条，或截图时机早于异步接口渲染完成 | 截图脚本内置网络空闲等待 + 表格行可见断言 + 原始键正则扫描（命中即 fail），确保每张入库截图都有真实业务数据且四语干净。 |
| **R5 仅改 `docs/wiki/` 忘记同步重建 `omni-frontend`** | 独立文档站 `4173` 已更新，但用户打开 `localhost:3000/wiki/` 看到旧内容 | `WP-WIKI-08-S02` 强制执行 `omni-frontend:latest` 单版本原地重建替换并实机验证 `localhost:3000/wiki/`。 |

---

## 七、刻意不做的事（范围边界）

1. **不做无关功能开发或大重构**：除非真实数据走查复现阻断性 Bug（按 D8 最小修复闭环），否则不主动新增 ERP 业务功能或重构既有后端/前端架构。
2. **不篡改历史审校签核**：绝不改写既有 `Codex`（ADR-0003）与 `WorkBuddy AI`（ADR-0004）的历史审校署名；未修改的旧文档继续沿用其有效历史签核。
3. **不用 `display-fixtures` 冒充真实业务验收**：所有业务教程截图均在 `E2E_RUNTIME_MODE=external` 真实后端接口与真实数据下采集。
4. **不保留多版本容器或镜像（D3）**：全流程坚持本地 Docker 单版本运行、原地替换、即刻清理旧镜像与悬空层。
5. **不直接在 `main` 分支开发**：所有变更严格在 `feat-erp-wiki-enhancement` 分支完成并全量验收后再由用户决定合并与推送。
