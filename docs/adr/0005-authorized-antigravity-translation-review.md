# ADR-0005：经所有者授权的 Antigravity AI 审校

- 状态：Accepted；每篇译文仍须完成实际审校与严格门验证
- 日期：2026-12-07
- 适用起点：`feat-erp-wiki-enhancement` 分支（ERP 新增功能全量 Wiki 完善与既有文档可读性升级，计划 `ERP-WIKI-2026`）
- 依据：项目所有者于 2026-12-07 明确批准由当前执行者（Antigravity）负责本轮新增与修订篇目的四语同步与 5 维语义审校，并新增并列授权
- 关系：不替代 ADR-0003（Codex）与 ADR-0004（WorkBuddy AI）；三条授权在 `release_policy.ai_review_authorizations` 中并列生效，既有历史审校记录保持原样不动

## 背景与选项

ADR-0003 与 ADR-0004 分别授权 Codex 与 WorkBuddy AI 作为 AI 审校工具。本轮 `ERP-WIKI-2026` 在保护开发分支 `feat-erp-wiki-enhancement` 上新增 7 个 ERP 模块图文使用教程、3 个新增技术原理专栏（`WIKI-14` / `WIKI-15` / `WIKI-16`）、`erp-full` 预设指南、7 份顶层 ERP 模块事实文档，并优化既有核心 Wiki 的可读性与事实准确性。

严格发布门 `docs:i18n:check` 要求每条译文记录的 `reviewer` 精确匹配授权条目并绑定 ADR 摘要，禁止冒用既往工具署名或篡改历史签核。因此采用与 ADR-0004 一致的并列授权机制，为 `Antigravity` 建立独立授权与可追溯证据链。

## 决定

在 `docs/docs-manifest.yaml` 的 `release_policy.ai_review_authorizations` 中新增 `reviewer: Antigravity` 授权条目，绑定本 ADR 路径与 LF 规范化 SHA-256 摘要。

本次授权仅覆盖本轮新增及修订的文档与站点界面文案。每篇审校仍须逐篇核对中文源与 `en-US` / `ja-JP` / `ko-KR` 三语译文，逐项检查：
1. `coverage_and_meaning`：章节、步骤与业务语义完整一致；
2. `technical_literals`：命令、路径、端口、权限码、接口与协议字面量无篡改；
3. `security_and_failure_semantics`：租户隔离、权限边界与失败/恢复语义准确；
4. `language_and_terminology`：目标语言自然通顺且与前端四语词条术语一致；
5. `images_and_links`：本地化截图路径、Mermaid 图表与相对链接准确有效。

每篇审校证据保存在 `docs/reference/reviews/`，记录当前中文源 LF 摘要、三语译文 LF 摘要、审校时间、审校者 `Antigravity`、5 项检查结论与问题处理结果，`docs/docs-manifest.yaml` 绑定对应证据文件 LF 摘要。

## 后果与复审

并列授权保证了不同阶段审校来源的真实性与可审计性，历史 Codex 与 WorkBuddy AI 记录无需任何改动即可持续通过校验。本 ADR 不声明真人签核，也不替代真实业务数据实跑、Docker Playwright 截图取证或官方站点浏览器验收。
