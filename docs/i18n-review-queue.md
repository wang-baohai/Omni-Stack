# 文档翻译复核队列

> 本文件由 `node tools/omni-cli/scripts/docs-review-queue.mjs --generate` 自动生成，
> 请勿手工编辑条目；复核人必须在 manifest 中更新 status/reviewed_at 后重新生成本文件。

- 生成时间：2026-12-23
- 中文事实源：139 篇（Chinese-only 11 篇；需翻译 128 篇）
- 译文待复核：0 篇（en-US/ja-JP/ko-KR）
- 已完成复核：384 篇（HUMAN_REVIEW 0；AI_REVIEW 384）
- Chinese-only 文档（不生成译文行）：partner-mdm-architecture, mdm-governance, workspace-ia, repository-governance, adr-wiki-ai-assets, curated-changelog, adr-0001-scaffold-upgrade-foundations, adr-0003-authorized-ai-translation-review, adr-0004-authorized-workbuddy-translation-review, adr-0005-authorized-antigravity-translation-review, adr-0006-native-alertmanager-localization

## 复核流程

1. 复核人对照中文事实源逐节核对译文：术语、代码块、命令、路径、链接、数字与表格必须与源一致；
2. 代码块、命令、API 路径、权限码不翻译；叙述性文案保持目标语言自然表达；
3. 按当前授权完成实际复核后记录 reviewer、reviewed_at、review_type、reviewed_source_sha256 和 translation_sha256；HUMAN_REVIEW 要求真人，AI_REVIEW 要求清单中的所有者授权及摘要绑定的逐项审校证据，不能冒称人工；
4. 全部 synchronized 后 `npm run docs:i18n:check` 才能转绿；严禁未经复核直接改状态或日期。

## P0 system-truth 系统真相（5 篇 × 3 语言）

| 文档 | 中文事实源 | 源摘要(前12) | en-US | ja-JP | ko-KR |
| --- | --- | --- | --- | --- | --- |
| architecture | docs/architecture.md | 2ec6f9728f45 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| api-contract | docs/api-contract.md | e3e92242f2f2 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| core-flows | docs/core-flows.md | f1b66513183d | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| asset | docs/asset.md | 9e394acc8d34 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| procurement | docs/procurement.md | 43fb96224b4a | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |

## P1 开发/模块指南（15 篇 × 3 语言）

| 文档 | 中文事实源 | 源摘要(前12) | en-US | ja-JP | ko-KR |
| --- | --- | --- | --- | --- | --- |
| backend-patterns | docs/backend-patterns.md | 4f3538dd5931 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| frontend-patterns | docs/frontend-patterns.md | b5fea8c10b7d | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| scheduling | docs/scheduling.md | 6b1834227094 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workflow | docs/workflow.md | a25ba6fa68d2 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| crm | docs/crm.md | 5c78cb756520 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| srm | docs/srm.md | 594d1206b2bb | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| mq-reliability | docs/mq-reliability.md | b69bcc5b6e42 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| guide-scaffold-development | docs/guides/scaffold-development.md | 9462bdb58470 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| service-master | docs/master.md | 1104d40559da | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| service-inventory | docs/inventory.md | cf453177a2ca | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| service-finance | docs/finance.md | 4a7b0e96e0fa | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| service-sales | docs/sales.md | 30622b0e63a7 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| service-manufacturing | docs/manufacturing.md | 64132d261e9f | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| service-project | docs/project.md | 72f817bf0a4e | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| service-hr | docs/hr.md | 0eb524f50501 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |

## P2 其他（108 篇 × 3 语言）

| 文档 | 中文事实源 | 源摘要(前12) | en-US | ja-JP | ko-KR |
| --- | --- | --- | --- | --- | --- |
| docker-deployment | docs/docker-deployment.md | 573c5cedc57f | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| observability | docs/observability.md | 4adf05bec8b5 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| crm-design | docs/design/crm-design.md | d191c9786cfc | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| srm-design | docs/design/srm-design.md | c7e5829b0f2f | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| procurement-design | docs/design/procurement-design.md | 33631cd66c66 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| asset-design | docs/design/asset-design.md | 2e087ac120a0 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-quick-selection | docs/preset-quick-selection.md | a5701e70ad37 | synchronized@2026-12-07 17:40:00 | synchronized@2026-12-07 17:40:00 | synchronized@2026-12-07 17:40:00 |
| preset-maintenance | docs/preset-maintenance.md | d174bfe252ae | synchronized@2026-10-13 12:17:37 | synchronized@2026-10-13 12:17:37 | synchronized@2026-10-13 12:17:37 |
| preset-dependency-matrix | docs/preset-dependency-matrix.md | 8ee6e536fc3d | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| custom-preset-tutorial | docs/custom-preset-tutorial.md | e3471229fe9f | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-upgrade-guide | docs/preset-upgrade-guide.md | 2991c5aaebf3 | synchronized@2026-10-13 12:17:37 | synchronized@2026-10-13 12:17:37 | synchronized@2026-10-13 12:17:37 |
| wiki-index | docs/wiki/index.md | a626445836ec | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| source-map | docs/reference/source-map.md | e4ae2ac9e9a1 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| shared-ai-assets | ai/README.md | cfac61950f70 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| project-readme | README.md | 8db485bc2bc5 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| wiki-site-interface-copy | docs/.vitepress/locales/zh-CN.json | 6066e97495ae | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| harness-what-and-why | docs/wiki/harness-what-and-why.md | 999f335df94a | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |
| harness-anatomy | docs/wiki/harness-anatomy.md | 3aaab4088fb7 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 |
| harness-industry-practice | docs/wiki/harness-industry-practice.md | 24d85d073fe5 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 |
| harness-omni-stack-practice | docs/wiki/harness-omni-stack-practice.md | 0647bc2a15cf | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 |
| harness-fact-maintenance | docs/wiki/harness-fact-maintenance.md | 2deeaa1f6dce | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 |
| harness-improvement | docs/wiki/harness-improvement.md | bd725db14f15 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 | synchronized@2026-10-29 20:25:03 |
| harness-secondary-development | docs/wiki/harness-secondary-development.md | b1e369307b1a | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-platform | docs/wiki/usage-platform.md | dc44b4f9507b | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-crm | docs/wiki/usage-crm.md | cd003778663c | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-srm | docs/wiki/usage-srm.md | 2cfb5e9e0614 | synchronized@2026-12-23 10:30:00 | synchronized@2026-12-23 10:30:00 | synchronized@2026-12-23 10:30:00 |
| presets-overview | docs/wiki/presets-overview.md | 6dba3ce91d79 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-core | docs/wiki/preset-core.md | 7172750c3569 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-workflow | docs/wiki/preset-workflow.md | 1279bf6a12da | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-crm | docs/wiki/preset-crm.md | 9cdd4b9d3a9f | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-supply-chain | docs/wiki/preset-supply-chain.md | b7059df45995 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-full | docs/wiki/preset-full.md | c2491569983b | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| authentication-principles | docs/wiki/authentication-principles.md | b9c15a56d4ea | synchronized@2026-10-24 12:36:37 | synchronized@2026-10-24 12:36:37 | synchronized@2026-10-24 12:36:37 |
| authentication-design | docs/wiki/authentication-design.md | 90102bdf5ada | synchronized@2026-10-24 12:36:37 | synchronized@2026-10-24 12:36:37 | synchronized@2026-10-24 12:36:37 |
| authentication-framework | docs/wiki/authentication-framework.md | 0570e5526e66 | synchronized@2026-10-24 17:12:40 | synchronized@2026-10-24 17:12:40 | synchronized@2026-10-24 17:12:40 |
| authentication-password | docs/wiki/authentication-password.md | a5b83d4bc0e6 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| authentication-oauth2 | docs/wiki/authentication-oauth2.md | f3845d29829a | synchronized@2026-10-24 12:40:16 | synchronized@2026-10-24 12:40:16 | synchronized@2026-10-24 12:40:16 |
| authentication-device-social | docs/wiki/authentication-device-social.md | 56c414170ab9 | synchronized@2026-10-24 18:05:27 | synchronized@2026-10-24 12:40:16 | synchronized@2026-10-24 12:40:16 |
| authentication-security | docs/wiki/authentication-security.md | d696642d63e8 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| tenancy-principles | docs/wiki/tenancy-principles.md | b3f3fc101085 | synchronized@2026-10-24 13:29:40 | synchronized@2026-10-24 13:29:40 | synchronized@2026-10-24 13:29:40 |
| tenancy-design | docs/wiki/tenancy-design.md | c0e88b1be2a8 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| tenancy-framework | docs/wiki/tenancy-framework.md | cd46333e64d4 | synchronized@2026-10-24 17:12:40 | synchronized@2026-10-24 17:12:40 | synchronized@2026-10-24 17:12:40 |
| tenancy-request | docs/wiki/tenancy-request.md | dda9cf7bedc4 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| tenancy-permissions | docs/wiki/tenancy-permissions.md | fefe1d72374b | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| tenancy-background | docs/wiki/tenancy-background.md | 6c549beabb38 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workflow-principles | docs/wiki/workflow-principles.md | f9fff9b99b56 | synchronized@2026-10-24 14:08:55 | synchronized@2026-10-24 14:08:55 | synchronized@2026-10-24 14:08:55 |
| workflow-design | docs/wiki/workflow-design.md | 564927fc9c8d | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workflow-framework | docs/wiki/workflow-framework.md | 86d0413ebdcc | synchronized@2026-10-24 14:08:55 | synchronized@2026-10-24 14:08:55 | synchronized@2026-10-24 14:08:55 |
| workflow-models | docs/wiki/workflow-models.md | aa2c8b152a5a | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workflow-assignment | docs/wiki/workflow-assignment.md | 838af172258d | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workflow-tasks | docs/wiki/workflow-tasks.md | 651713a1a5f1 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workflow-events | docs/wiki/workflow-events.md | a7171f7913b1 | synchronized@2026-10-24 14:08:55 | synchronized@2026-10-24 14:08:55 | synchronized@2026-10-24 14:08:55 |
| common-core | docs/wiki/common-core.md | 314c73db9c87 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| common | docs/wiki/common.md | fbff987ea784 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| common-mybatis | docs/wiki/common-mybatis.md | 7ba6c5633fac | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |
| common-redis | docs/wiki/common-redis.md | 1a562d4043fe | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |
| common-redis-reactive | docs/wiki/common-redis-reactive.md | 3f92c193d26b | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| common-service | docs/wiki/common-service.md | 35b92a9a898a | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| common-operlog | docs/wiki/common-operlog.md | 382506d046a4 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| common-job | docs/wiki/common-job.md | b9323954b7c1 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| common-mqlog | docs/wiki/common-mqlog.md | a65b2991de01 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| common-workflow | docs/wiki/common-workflow.md | 6c1574cdfa17 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-procurement | docs/wiki/usage-procurement.md | ebb61310a229 | synchronized@2026-12-23 10:30:00 | synchronized@2026-12-23 10:30:00 | synchronized@2026-12-23 10:30:00 |
| usage-asset | docs/wiki/usage-asset.md | 32bf15f1894a | synchronized@2026-12-23 10:30:00 | synchronized@2026-12-23 10:30:00 | synchronized@2026-12-23 10:30:00 |
| observability-principles | docs/wiki/observability-principles.md | de0643a261a3 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| observability-design | docs/wiki/observability-design.md | 731293e49d92 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| observability-metrics | docs/wiki/observability-metrics.md | 093ab3aef8e8 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| observability-tracing | docs/wiki/observability-tracing.md | 6828791dc048 | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 |
| observability-alerts | docs/wiki/observability-alerts.md | 79e7469d124d | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 |
| observability-practice | docs/wiki/observability-practice.md | a465432a89dd | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 |
| logging-principles | docs/wiki/logging-principles.md | 16133ad27842 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |
| logging-design | docs/wiki/logging-design.md | 871b5de0b1c5 | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 |
| logging-pipeline | docs/wiki/logging-pipeline.md | 1ca43ab1ea44 | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 |
| logging-audit | docs/wiki/logging-audit.md | 59e08c1b8b06 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| logging-practice | docs/wiki/logging-practice.md | 45b92097818e | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 |
| logging-extension | docs/wiki/logging-extension.md | 4944308acba2 | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 | synchronized@2026-10-24 23:29:12 |
| mq-principles | docs/wiki/mq-principles.md | 4bf428cf01fa | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |
| mq-design | docs/wiki/mq-design.md | 38f1f9717133 | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 |
| mq-outbox | docs/wiki/mq-outbox.md | af57a88d53ec | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 |
| mq-relay | docs/wiki/mq-relay.md | 7e2e3707ba56 | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 |
| mq-practice | docs/wiki/mq-practice.md | d4cb680a99ad | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 |
| mq-extension | docs/wiki/mq-extension.md | a87a2447e1bc | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 | synchronized@2026-10-24 23:29:13 |
| distributed-jobs-principles | docs/wiki/distributed-jobs-principles.md | ab8966b3477e | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| distributed-jobs-design | docs/wiki/distributed-jobs-design.md | 1e62b54b714e | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 |
| distributed-jobs-framework | docs/wiki/distributed-jobs-framework.md | 9c2d110a9555 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 |
| distributed-jobs-project | docs/wiki/distributed-jobs-project.md | 99f085e73812 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| distributed-jobs-admin | docs/wiki/distributed-jobs-admin.md | d6203409d7a1 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 |
| distributed-jobs-usage | docs/wiki/distributed-jobs-usage.md | 89d3d7aee903 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |
| distributed-jobs-recovery | docs/wiki/distributed-jobs-recovery.md | 0dfdf8cc71b9 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 |
| usage-master | docs/wiki/usage-master.md | b056adfe4fc5 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-sales | docs/wiki/usage-sales.md | 7afbf7281efc | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-inventory | docs/wiki/usage-inventory.md | db54d49c77df | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-manufacturing | docs/wiki/usage-manufacturing.md | cf1841876884 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-finance | docs/wiki/usage-finance.md | a44b36d25ef1 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-project | docs/wiki/usage-project.md | 945fb0767aa9 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| usage-hr | docs/wiki/usage-hr.md | 3514e65690e8 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| preset-erp-full | docs/wiki/preset-erp-full.md | de8553f9196b | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| erp-architecture-panorama | docs/wiki/erp-architecture-panorama.md | 1b70d36e6dae | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| erp-inventory-valuation | docs/wiki/erp-inventory-valuation.md | 2ddc0c2f1b94 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| erp-auto-posting-closing | docs/wiki/erp-auto-posting-closing.md | 5e6bc8c70ef1 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| erp-mfg-project-hr-integration | docs/wiki/erp-mfg-project-hr-integration.md | be88363084c4 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| mdm-why-hub-and-spoke | docs/wiki/mdm-why-hub-and-spoke.md | 96883ee41b75 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| mdm-authority-boundaries | docs/wiki/mdm-authority-boundaries.md | c04c0b2ab700 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| mdm-event-sync-inbox | docs/wiki/mdm-event-sync-inbox.md | dbc6e47151f4 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| mdm-fallback-and-guardrails | docs/wiki/mdm-fallback-and-guardrails.md | 8de9b88dba36 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workspace-ia-evolution | docs/wiki/workspace-ia-evolution.md | 061a9b271018 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 | synchronized@2026-12-22 11:00:00 |
| workspace-navigation-and-perf | docs/wiki/workspace-navigation-and-perf.md | df4d78c7e4c0 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |
| workspace-signal-governance-telemetry | docs/wiki/workspace-signal-governance-telemetry.md | e6fee384d342 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 | synchronized@2026-12-08 15:50:00 |

## Chinese-only 文档（仅中文事实源）

| 文档 | 类型 | 中文事实源 |
| --- | --- | --- |
| partner-mdm-architecture | design | docs/design/partner-mdm-architecture.md |
| mdm-governance | design | docs/design/mdm-governance.md |
| workspace-ia | design | docs/design/workspace-ia.md |
| repository-governance | governance | docs/repository-governance.md |
| adr-wiki-ai-assets | adr | docs/adr/0002-repository-wiki-and-ai-assets.md |
| curated-changelog | history | CHANGELOG.md |
| adr-0001-scaffold-upgrade-foundations | adr | docs/adr/0001-scaffold-upgrade-foundations.md |
| adr-0003-authorized-ai-translation-review | adr | docs/adr/0003-authorized-ai-translation-review.md |
| adr-0004-authorized-workbuddy-translation-review | adr | docs/adr/0004-authorized-workbuddy-translation-review.md |
| adr-0005-authorized-antigravity-translation-review | adr | docs/adr/0005-authorized-antigravity-translation-review.md |
| adr-0006-native-alertmanager-localization | adr | docs/adr/0006-native-alertmanager-localization.md |

## 复核记录（由复核人追加）

| 日期 | 复核人 | 文档 | 语言 | 结论 |
| --- | --- | --- | --- | --- |
|  |  |  |  |  |

## 章节结构差异（复核优先级提示）

未发现 `##` 节数不一致的译文；结构漂移风险低。
