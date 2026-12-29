# WP-2 交接单：首页门户（`WIKI-01`）与航空货运全系列（10 篇）真人化改写与补图

## 1. 本 WP 达成摘要

- **状态**：`DONE`（2026-12-25 13:57:00 → 2026-12-25 14:04:00）
- **核心产出**：
  1. **首页门户重构（`README.md` + `docs/wiki/index.md`）**：彻底重写原 `README.md` 中“满屏蓝块 + 加粗 + 箭头堆砌”的 AI 腔段落，改写为平实自然的手写工程说明，并紧附官网 Wiki 门户、云控制台工作台、航空货运五面板批舱作业台与本地 Docker 25 容器实景截图；同步更新 `docs/wiki/index.md` 至 25 篇使用教程（含融入的 ERP 8 篇）与 `WIKI-17` 3 子菜单结构。
  2. **航空货运 10 篇精修与补图**：`WIKI-03` 5 篇使用教程（`usage-cargo*`）与 `WIKI-17` 5 篇架构专题（`cargo-*`）全部清零正文加粗与多余反引号，并将 WP-1 新采的 4 组交互细节图（运价试算沙箱、模拟拉货弹窗、安排补运弹窗、代理门户运价试算）与 1 组 `booking.sql` 6 开关源码实证图紧贴附于对应说明段落之后。
  3. **全站中文去加粗/去冗余反引号基线清洗**：编写安全版 `clean-prose-style.mjs`（保护代码块、`<!-- omni:source -->`、`<!-- omni:preset-* -->`、`<!-- generated-by: -->` 与含 `* | < >` 的行内代码）完成全站基线清洗并验证 `docs test` 29/29 通过。

## 2. 关键资产清单

| 文件 | 变更说明 |
|---|---|
| `README.md` | 彻底重写去 AI 腔，附挂 4 张真实实景/容器截图 |
| `docs/wiki/index.md` | 同步取消独立 `WIKI-14` 后新频道地图，附挂工作台实景图 |
| `docs/wiki/usage-cargo{,-capacity-pricing,-booking-approve,-change-cba-pull,-portal-rules}.md` | 清零加粗与异色反引号，补嵌 4 组新增操作细节截图 |
| `docs/wiki/cargo-{architecture-three-services,validation-and-pricing-engine,approval-allocation-and-change,cba-fbl-and-pull-goods,portal-openapi-and-flags}.md` | 清零加粗与异色反引号，补嵌 `evidence-cargo-booking-flags-sql.png` |

## 3. 验收证据

- 12 篇中文文件零残留 `**` 加粗标记（不含合法 `/.../**` 路由通配符）。
- `npm --prefix /workspace/docs test` → **29/29 PASS**（含 `usage-articles.test.mjs` 与 `architecture-facts.test.mjs`）。

## 4. 遗留风险与已知约束

- `README.md` 与 `usage-cargo*` / `cargo-*` 的英、日、韩三语译文将在 WP-6 与全站同步刷新并签核。

## 5. 下一 WP 入口检查项（WP-3 / WP-4 / WP-5）

- [x] 全站基线风格清洗与测试守卫已就绪
- [x] WP-3（ERP 融入 + MDM，24 篇）、WP-4（平台专题，48 篇）、WP-5（预设/底座/Harness/工程事实，69 篇）并行子代理已按互不重叠的文件集合分派执行

## 6. 交接指令

等待 WP-3、WP-4、WP-5 三个并行中文精修与全量挂图子代理完成回报，统一执行全站 153 篇中文最终验收（0 加粗、0 无图核心章节、`docs test` 29/29 PASS），再进入 WP-6 四语全量译文同步与 AI 审校。
