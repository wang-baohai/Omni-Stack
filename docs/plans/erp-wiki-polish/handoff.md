# Wiki 整体整改交接账本（ERP-WIKI-POLISH-2026）

> 按 D5 纪律在每个 WP 完成后追加结构化交接记录，留存改动清单、验证证据与下一步前置条件。


---

### WP-POLISH-01（PASSED）

- **时间**：2026-12-08
- **结论**：落盘整改账本（锁定决策点 1=选项 A、决策点 2=选项 A），修复 [DiagramLayout.vue](file:///d:/工作区/Omni-Stack/docs/.vitepress/theme/DiagramLayout.vue) 与 [custom.css](file:///d:/工作区/Omni-Stack/docs/.vitepress/theme/custom.css) 的 `.vp-doc p` 边距侵入 Mermaid `<foreignObject>` 根因，并在 [browser-check.mjs](file:///d:/工作区/Omni-Stack/docs/scripts/browser-check.mjs) 增加 Mermaid 节点文字溢出与字面量 `\n` 拦截断言。
- **验证结果**：Docker `documentation` `npm test` -> **23/23 PASS**。
- **下一步前置条件**：进入 `WP-POLISH-02`，规范化全部 27 处高/中风险 Mermaid 块，修复 `workspace-navigation-and-perf.md`、`distributed-jobs-usage.md` 与预设章节的事实漂移。


---

### WP-POLISH-02 & WP-POLISH-03（PASSED）

- **时间**：2026-12-08
- **结论**：并行完成全站 44 篇中文 Wiki 的叙事重构、Mermaid 防裁切规范化与事实漂移修复——全部 12 篇 `WIKI-03` 教程及 `WIKI-14`/`15`/`09` 均改为「模块定位与业务痛点 → 角色分工与核心能力速览 → 精炼 Mermaid 全景图（零 `\n`、≤ 2 行）→ 分步实操/原理」；修正 `workspace-navigation-and-perf.md` 5 业务域与抽屉边界、`distributed-jobs-usage.md` 4 视角任务面板、`presets-overview`/`preset-full`/`preset-supply-chain`/`harness-secondary-development` 6 预设与服务闭包数；按决策点 2=A 将 5 篇预设与 9 篇 `common*.md` 及 `usage-crm/srm/asset.md` 顶部过程性免责声明折叠移至文末 `<details>`。
- **验证结果**：
  - Docker `documentation` `npm test` -> **23/23 PASS**；
  - Docker `cli` `docs:links:check` -> **PASS**。
- **下一步前置条件**：进入 `WP-POLISH-04`，签发受控 E2E 测试令牌，在 Docker Playwright 中重采 56 组四语截图（224 PNG）并逐批目视审校入库。


---

### WP-POLISH-04（PASSED）

- **时间**：2026-12-08
- **结论**：通过受控 `E2eTokenFixture` 签发测试令牌，在 Docker Playwright (`mcr.microsoft.com/playwright:v1.49.0-jammy`) 中分 3 批并行完成 **56 组 × 4 语言 = 224 张 `1440×900` 真实浅色新壳截图**重采（工作台 3 误落图 + 任务弹窗 + 资产审批/台账 28 张、CRM + 日志/MQ 68 张、平台核心 + SRM/采购/资产入口 128 张），均 0 `pageerror`、0 失败 API、0 原始 i18n 键；逐批目视抽检确认完全命中目标视角与真实数据，保留既有 `required_flows`/`states` 同步更新 `screenshot-manifest.yaml` 共 244 条记录并生成 `docs/reference/evidence/erp-wiki-polish-2026-12-08.json`（保留 `platform-dict.png` 以满足 `platform-tutorial:dict` 契约）。
- **验证结果**：
  - `docs:screenshots:check` -> `文档质量检查通过：scope=screenshots`；
  - `docs:sensitive:check` -> `文档质量检查通过：scope=sensitive`。
- **下一步前置条件**：进入 `WP-POLISH-05`，将全部改动过的中文 Wiki 文档并行同步至 `.en.md` / `.jp.md` / `.kr.md`，按 `ADR-0005` 完成 5 维审校并使全部 CLI 质量门归零。


---

### WP-POLISH-05（PASSED）

- **时间**：2026-12-08
- **结论**：将本轮 44 篇变更中文文档并行同步至 132 份 `.en.md` / `.jp.md` / `.kr.md` 译文（严格保持 `## ` 标题数一致、Mermaid 仅 `<br/>` 且 ≤ 2 行、`usage` 零非 Mermaid 代码块、`omni:source` 逐字节一致），按 `ADR-0005` 完成逐篇 5 维审校并刷新 `docs/reference/reviews/*-2026-12-08.json`、`docs/docs-manifest.yaml` 与 `docs/i18n-review-queue.md`。
- **验证结果**：
  - `npm run test:quality-gates` -> **ALL PASS**（待复核 `0` / 已完成 `435`）；
  - `npm run docs:i18n:content:check` -> **PASS**；
  - `documentation` `npm test` -> **23/23 PASS**。
- **下一步前置条件**：进入 `WP-POLISH-06`，先原位重建 `omni-frontend:latest`，实采浅色单顶栏终版首页 `platform-site-home.png`（4 语），随后执行终版单版本替换、全站 448 页 + Mermaid 防截断 L3 爬虫验收与 Docker 单版本卫生终检。


---

### WP-POLISH-06 & L3 全局总验收（PASSED）

- **时间**：2026-12-08
- **结论**：完成首次原位重建并实采终版四语浅色单顶栏官网首页截图 `platform-site-home.png`（入库 `docs/images/` 与 `docs/reference/evidence/erp-wiki-polish-home-2026-12-08.json`），随后执行终版 `omni-frontend:latest` 单版本原位替换、增强版全站 Playwright 爬虫 L3 验收与 Docker 单版本卫生终检。
- **验证结果**：
  - `docs:screenshots:check` -> PASS；`npm run test:quality-gates` -> ALL PASS（待复核 `0` / 已完成 `435`）；
  - 增强版 `docs/scripts/browser-check.mjs`（含 Mermaid `<foreignObject>` 防截断与零 `\n` 断言）-> **PASS**：
    - `448` 可达页面全 HTTP 200、0 JS 报错、0 横向溢出、全站 Mermaid 零文字截断与零字面 `\n`；
    - `876` 张图片全加载、`11364` 站内锚点全有效、`140` 历史页真实 404；
    - `zh-CN` / `en-US` / `ja-JP` / `ko-KR` 四语 17 组导航、本地搜索与 `390×844` 移动端全绿。
- **最终状态**：`ERP-WIKI-POLISH-2026` 全部 6 个 WP、22 个 Step 与 L1/L2/L3 三层验收均已 **PASSED**。
