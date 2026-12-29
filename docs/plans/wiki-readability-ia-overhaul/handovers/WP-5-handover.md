# WP-5 交接单：预设部署、公共底座、Harness 与工程事实全站清洗与补证

## 1. 本 WP 达成摘要

- **状态**：`DONE`（2026-12-25 13:59:00 → 2026-12-25 14:11:00）
- **核心产出**：完成全站最后 50 篇核心中文文档（`WIKI-04` 预设与部署 11 篇、`WIKI-08` Common 公共库 10 篇、`WIKI-02` Harness 与二次开发 8 篇、`engineering` 平台与业务域工程事实 21 篇）的去加粗/去 AI 腔清洗，并将 12 组高清非 UI 源码/终端/配置实证截图精准附挂至对应引用段落后；同步清零 `docs/design/*.md`、`docs/reference/source-map.md`、`ai/README.md` 加粗残留。

## 2. 关键资产清单

| 分组 | 篇数 | 新增实证图数 |
|---|---:|---:|
| `WIKI-04` 预设选型与 Docker 部署（跳过自动生成的 `preset-dependency-matrix.md`） | 11 | 19 |
| `WIKI-08` Common 公共支撑库 | 10 | 14 |
| `WIKI-02` Harness 与二次开发 | 8 | 11 |
| `engineering` 平台与业务域事实文档 | 21 | 27 |
| **合计** | **50** | **71** |

## 3. 验收证据

- 50 篇文档：**0 篇 0 图**、**0 处加粗**、**71/71 相对图片路径四语齐全**、**0 BOM / 0 CRLF**。
- `docker-deployment.md`（20 处）与 `scaffold-development.md`（8 处）条件模块标记及 `architecture-facts.test.mjs` 全部契约数值完好无损。

## 4. 遗留风险与已知约束

- 全站 153 篇中文改造至此全部完成，需在 WP-6 将所有受影响文档同步至 `en-US` / `ja-JP` / `ko-KR` 并重新签核 ADR-0005 授权 AI 审校证据。

## 5. 下一 WP 入口检查项（WP-6 Entry Gate）

- [x] WP-2（12 篇）+ WP-3（24 篇）+ WP-4（48 篇）+ WP-5（50 篇）中文全量改写与挂图闭环
- [ ] 待容器复跑 `docs test`、`docs-quality --scope=links` 与 `style-audit-matrix.csv` 全站终检通过后立即启动 WP-6

## 6. 交接指令

下一阶段立即执行 **WP-6**：
1. 对全站 142 篇非 Chinese-only 文档的三语译文（`.en.md` / `.jp.md` / `.kr.md`，共 426 份文件）执行去加粗/去多余反引号清洗 + 同步中文新增/修改的段落与对应语种实证截图（确保 1:1 图片配对、零 `../images/zh-CN/` 泄漏）；
2. 特别针对彻底重写的 `README.{en,jp,kr}.md`、`docs/wiki/index.{en,jp,kr}.md`、`usage-cargo*.{en,jp,kr}.md`、`cargo-*.{en,jp,kr}.md`、`erp-*.{en,jp,kr}.md` 做高质量全篇三语对齐重写；
3. 批量生成所有变化文档的 `docs/reference/reviews/<id>-2026-12-25.json` 授权 AI 审校证据，刷新 `docs/docs-manifest.yaml` 与 `docs/i18n-review-queue.md`（待复核 = 0）。
