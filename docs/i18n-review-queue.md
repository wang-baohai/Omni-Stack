# 文档翻译复核队列

> 本文件由 `node tools/omni-cli/scripts/docs-review-queue.mjs --generate` 自动生成，
> 请勿手工编辑条目；复核人必须在 manifest 中更新 status/reviewed_at 后重新生成本文件。

- 生成时间：2026-12-30
- 中文事实源：182 篇（Chinese-only 11 篇；需翻译 171 篇）
- 译文待复核：0 篇（en-US/ja-JP/ko-KR）
- 已完成复核：513 篇（HUMAN_REVIEW 0；AI_REVIEW 513）
- Chinese-only 文档（不生成译文行）：partner-mdm-architecture, mdm-governance, workspace-ia, repository-governance, adr-wiki-ai-assets, curated-changelog, adr-0001-scaffold-upgrade-foundations, adr-0003-authorized-ai-translation-review, adr-0004-authorized-workbuddy-translation-review, adr-0005-authorized-antigravity-translation-review, adr-0006-native-alertmanager-localization

## 复核流程

1. 复核人对照中文事实源逐节核对译文：术语、代码块、命令、路径、链接、数字与表格必须与源一致；
2. 代码块、命令、API 路径、权限码不翻译；叙述性文案保持目标语言自然表达；
3. 按当前授权完成实际复核后记录 reviewer、reviewed_at、review_type、reviewed_source_sha256 和 translation_sha256；HUMAN_REVIEW 要求真人，AI_REVIEW 要求清单中的所有者授权及摘要绑定的逐项审校证据，不能冒称人工；
4. 全部 synchronized 后 `npm run docs:i18n:check` 才能转绿；严禁未经复核直接改状态或日期。

## P0 system-truth 系统真相（5 篇 × 3 语言）

| 文档 | 中文事实源 | 源摘要(前12) | en-US | ja-JP | ko-KR |
| --- | --- | --- | --- | --- | --- |
| architecture | docs/architecture.md | 4ec43af37c26 | synchronized@2026-12-30 13:25:00 | synchronized@2026-12-30 13:25:00 | synchronized@2026-12-30 13:25:00 |
| api-contract | docs/api-contract.md | a3053d3d57b1 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| core-flows | docs/core-flows.md | cfbcd6504556 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| asset | docs/asset.md | 577c0f5b166a | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| procurement | docs/procurement.md | 9225cb456830 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |

## P1 开发/模块指南（16 篇 × 3 语言）

| 文档 | 中文事实源 | 源摘要(前12) | en-US | ja-JP | ko-KR |
| --- | --- | --- | --- | --- | --- |
| backend-patterns | docs/backend-patterns.md | 35c67996982b | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| frontend-patterns | docs/frontend-patterns.md | 11d9f9741683 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| scheduling | docs/scheduling.md | 01c885d44a3b | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow | docs/workflow.md | 1a04221eb129 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| crm | docs/crm.md | 5c6a4d3a3d76 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| srm | docs/srm.md | d886c7d6a763 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mq-reliability | docs/mq-reliability.md | 0c35f2dcda82 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| guide-scaffold-development | docs/guides/scaffold-development.md | 7f3d92873d3c | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| service-master | docs/master.md | 6882122ad6f7 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| service-inventory | docs/inventory.md | b0ada0c88ac3 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| service-finance | docs/finance.md | f269d7c27d92 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| service-sales | docs/sales.md | e31212a0756b | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| service-manufacturing | docs/manufacturing.md | a266723f0bcd | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| service-project | docs/project.md | 295c106a07aa | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| service-hr | docs/hr.md | 57fd6725cc28 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| cargo-booking | docs/cargo-booking.md | 3586e6adcfaf | synchronized@2026-12-29 10:50:00 | synchronized@2026-12-29 10:50:00 | synchronized@2026-12-29 10:50:00 |

## P2 其他（150 篇 × 3 语言）

| 文档 | 中文事实源 | 源摘要(前12) | en-US | ja-JP | ko-KR |
| --- | --- | --- | --- | --- | --- |
| docker-deployment | docs/docker-deployment.md | 00db78a63da2 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| observability | docs/observability.md | 349e4fc3b72f | synchronized@2026-12-30 10:45:00 | synchronized@2026-12-30 10:45:00 | synchronized@2026-12-30 10:45:00 |
| crm-design | docs/design/crm-design.md | 596cc1758434 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| srm-design | docs/design/srm-design.md | decccd710f34 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| procurement-design | docs/design/procurement-design.md | edba266398bf | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| asset-design | docs/design/asset-design.md | 2cc0b5d4d1f8 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-quick-selection | docs/preset-quick-selection.md | 8f98b2c3629c | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-maintenance | docs/preset-maintenance.md | 55e43b10cc9c | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-dependency-matrix | docs/preset-dependency-matrix.md | 0d2fca3139d6 | synchronized@2026-12-30 11:40:00 | synchronized@2026-12-30 11:40:00 | synchronized@2026-12-30 11:40:00 |
| custom-preset-tutorial | docs/custom-preset-tutorial.md | 1e20c3860417 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-upgrade-guide | docs/preset-upgrade-guide.md | 2906cb14ec87 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| wiki-index | docs/wiki/index.md | c1e5cf60f215 | synchronized@2026-12-26 22:15:00 | synchronized@2026-12-26 22:15:00 | synchronized@2026-12-26 22:15:00 |
| source-map | docs/reference/source-map.md | cd7a042fa80f | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| shared-ai-assets | ai/README.md | 64dd07b09748 | synchronized@2026-12-30 11:40:00 | synchronized@2026-12-30 11:40:00 | synchronized@2026-12-30 11:40:00 |
| project-readme | README.md | e9fef36ad566 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| wiki-site-interface-copy | docs/.vitepress/locales/zh-CN.json | f4a0233d9e8c | synchronized@2026-12-30 13:45:00 | synchronized@2026-12-30 13:45:00 | synchronized@2026-12-30 13:45:00 |
| harness-what-and-why | docs/wiki/harness-what-and-why.md | d7c0f0eb373b | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| harness-anatomy | docs/wiki/harness-anatomy.md | c3f1a7a9b9e7 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| harness-industry-practice | docs/wiki/harness-industry-practice.md | 34e32905453d | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| harness-omni-stack-practice | docs/wiki/harness-omni-stack-practice.md | e5453d614251 | synchronized@2026-12-30 13:45:00 | synchronized@2026-12-30 13:45:00 | synchronized@2026-12-30 13:45:00 |
| harness-guardrails-and-tooling | docs/wiki/harness-guardrails-and-tooling.md | 9a89c81d88f7 | synchronized@2026-12-30 13:45:00 | synchronized@2026-12-30 13:45:00 | synchronized@2026-12-30 13:45:00 |
| harness-fact-maintenance | docs/wiki/harness-fact-maintenance.md | e7af41fccb7d | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| harness-improvement | docs/wiki/harness-improvement.md | a84cf0e19b96 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| harness-secondary-development | docs/wiki/harness-secondary-development.md | 51e348c9ee17 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| usage-platform | docs/wiki/usage-platform.md | 30e65833f1cf | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-crm | docs/wiki/usage-crm.md | 4c2088658abe | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| usage-srm | docs/wiki/usage-srm.md | d3b75f7b7cee | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| presets-overview | docs/wiki/presets-overview.md | 9e4ad25a3ae1 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-core | docs/wiki/preset-core.md | 6d2748b238fe | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-workflow | docs/wiki/preset-workflow.md | abb01dd31c3f | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-crm | docs/wiki/preset-crm.md | 0ddb4011e8b8 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-supply-chain | docs/wiki/preset-supply-chain.md | 348c5a090357 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| preset-full | docs/wiki/preset-full.md | 14dff7abb9fd | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| authentication-principles | docs/wiki/authentication-principles.md | 41d528fbefc0 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| authentication-design | docs/wiki/authentication-design.md | 421f5a6fce55 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| authentication-framework | docs/wiki/authentication-framework.md | 9ba53eb95ad6 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| authentication-password | docs/wiki/authentication-password.md | 750a977ead35 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| authentication-oauth2 | docs/wiki/authentication-oauth2.md | a1bf3ceb1181 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| authentication-device-social | docs/wiki/authentication-device-social.md | edea9ea4c026 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| authentication-security | docs/wiki/authentication-security.md | abb3aeb1c0d0 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| tenancy-principles | docs/wiki/tenancy-principles.md | 44db72a53461 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| tenancy-design | docs/wiki/tenancy-design.md | 2ccd9eed1929 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| tenancy-framework | docs/wiki/tenancy-framework.md | 780b3bea3360 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| tenancy-request | docs/wiki/tenancy-request.md | ec49e64aa68d | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| tenancy-permissions | docs/wiki/tenancy-permissions.md | 84a7c1ba66ec | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| tenancy-background | docs/wiki/tenancy-background.md | ba20d51a0a4a | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow-principles | docs/wiki/workflow-principles.md | 24087da609be | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow-design | docs/wiki/workflow-design.md | 3ec39e06de64 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow-framework | docs/wiki/workflow-framework.md | 89451b3c043d | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow-models | docs/wiki/workflow-models.md | 1cc6937e03e2 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow-assignment | docs/wiki/workflow-assignment.md | 3784c27e8dbd | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow-tasks | docs/wiki/workflow-tasks.md | 7079cf604213 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workflow-events | docs/wiki/workflow-events.md | 66534deea015 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-core | docs/wiki/common-core.md | 73897489ade1 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common | docs/wiki/common.md | 67c60860fb66 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-mybatis | docs/wiki/common-mybatis.md | c2fb36b8d33e | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-redis | docs/wiki/common-redis.md | a78cbcd73864 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-redis-reactive | docs/wiki/common-redis-reactive.md | 00b009a4ea2c | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-service | docs/wiki/common-service.md | 1f45a0d34887 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-operlog | docs/wiki/common-operlog.md | a8e608e93fec | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-job | docs/wiki/common-job.md | 75ce6ba579ae | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-mqlog | docs/wiki/common-mqlog.md | 9caa26b4904e | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| common-workflow | docs/wiki/common-workflow.md | 0a7d23e96576 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| usage-procurement | docs/wiki/usage-procurement.md | 89e3b36a2617 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| usage-asset | docs/wiki/usage-asset.md | 580527a687b4 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| observability-principles | docs/wiki/observability-principles.md | d55b0e608885 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| observability-design | docs/wiki/observability-design.md | ec4fef41405e | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| observability-metrics | docs/wiki/observability-metrics.md | 47df75ddb2c3 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| observability-tracing | docs/wiki/observability-tracing.md | 6828791dc048 | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 |
| observability-alerts | docs/wiki/observability-alerts.md | c66101cc77f3 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| observability-practice | docs/wiki/observability-practice.md | a465432a89dd | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 | synchronized@2026-10-25 19:58:24 |
| logging-principles | docs/wiki/logging-principles.md | 42bebc029fe8 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| logging-design | docs/wiki/logging-design.md | 0c7101b25047 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| logging-pipeline | docs/wiki/logging-pipeline.md | 65df781eb19b | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| logging-audit | docs/wiki/logging-audit.md | 93b97ff621a7 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| logging-practice | docs/wiki/logging-practice.md | d8b26c391fd2 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| logging-extension | docs/wiki/logging-extension.md | 0c866ee36b5a | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mq-principles | docs/wiki/mq-principles.md | ca00b6a2fcc1 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mq-design | docs/wiki/mq-design.md | 5d51b704a7a2 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mq-outbox | docs/wiki/mq-outbox.md | 5130f52bad8d | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mq-relay | docs/wiki/mq-relay.md | b8497b434456 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mq-practice | docs/wiki/mq-practice.md | a96d69f41fc8 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mq-extension | docs/wiki/mq-extension.md | 66548aec16cf | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| distributed-jobs-principles | docs/wiki/distributed-jobs-principles.md | 8504cbbf856d | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| distributed-jobs-design | docs/wiki/distributed-jobs-design.md | 5956a30d43f6 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| distributed-jobs-framework | docs/wiki/distributed-jobs-framework.md | 3166ee926a40 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| distributed-jobs-project | docs/wiki/distributed-jobs-project.md | 75e103b75374 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| distributed-jobs-admin | docs/wiki/distributed-jobs-admin.md | d6203409d7a1 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 | synchronized@2026-10-25 20:02:37 |
| distributed-jobs-usage | docs/wiki/distributed-jobs-usage.md | 6967f1958ee7 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| distributed-jobs-recovery | docs/wiki/distributed-jobs-recovery.md | a891f2392e53 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| usage-master | docs/wiki/usage-master.md | 50fe88b162f4 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-sales | docs/wiki/usage-sales.md | df0f4146222f | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-inventory | docs/wiki/usage-inventory.md | 9f4405455458 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-manufacturing | docs/wiki/usage-manufacturing.md | 2da42fbaf10b | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-finance | docs/wiki/usage-finance.md | 7207978ee6c5 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-project | docs/wiki/usage-project.md | 517bf17a014f | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-hr | docs/wiki/usage-hr.md | 9bbee405267d | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| preset-erp-full | docs/wiki/preset-erp-full.md | ac1ee8aaadb7 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| erp-architecture-panorama | docs/wiki/erp-architecture-panorama.md | e8e174924945 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| erp-sales-o2c-credit | docs/wiki/erp-sales-o2c-credit.md | 6c1fcd8f4df4 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| erp-inventory-valuation | docs/wiki/erp-inventory-valuation.md | 4d5a6097eb86 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| erp-manufacturing-mrp-wip | docs/wiki/erp-manufacturing-mrp-wip.md | add6a2d59e35 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| erp-auto-posting-closing | docs/wiki/erp-auto-posting-closing.md | 3a35267eff7a | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| erp-finance-apar-treasury | docs/wiki/erp-finance-apar-treasury.md | e5645d9af3ab | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| erp-project-profitability | docs/wiki/erp-project-profitability.md | e90b9f80fabb | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| erp-hr-privacy-payroll | docs/wiki/erp-hr-privacy-payroll.md | bc5cc83d5f44 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mdm-why-hub-and-spoke | docs/wiki/mdm-why-hub-and-spoke.md | 72e0d11c5122 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mdm-authority-boundaries | docs/wiki/mdm-authority-boundaries.md | 0541e345859e | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mdm-event-sync-inbox | docs/wiki/mdm-event-sync-inbox.md | 16de4c785c57 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| mdm-fallback-and-guardrails | docs/wiki/mdm-fallback-and-guardrails.md | 97e2fe91ea13 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workspace-ia-evolution | docs/wiki/workspace-ia-evolution.md | eb466dd2defc | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workspace-navigation-and-perf | docs/wiki/workspace-navigation-and-perf.md | 7d84d8025c0a | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| workspace-signal-governance-telemetry | docs/wiki/workspace-signal-governance-telemetry.md | f41b27293d8b | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| usage-cargo | docs/wiki/usage-cargo.md | aa16b7330e9f | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 |
| usage-cargo-flight-capacity | docs/wiki/usage-cargo-flight-capacity.md | 44c81cd8a416 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 |
| usage-cargo-capacity-pricing | docs/wiki/usage-cargo-capacity-pricing.md | 887ce195f4f3 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 |
| usage-cargo-booking-approve | docs/wiki/usage-cargo-booking-approve.md | 03d386139e23 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 |
| usage-cargo-change-cba-pull | docs/wiki/usage-cargo-change-cba-pull.md | 7ceaef418004 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 |
| usage-cargo-portal-rules | docs/wiki/usage-cargo-portal-rules.md | 6f08ef19f58d | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 | synchronized@2026-12-29 11:15:00 |
| cargo-architecture-three-services | docs/wiki/cargo-architecture-three-services.md | a8839e9ce260 | synchronized@2026-12-29 10:50:00 | synchronized@2026-12-29 10:50:00 | synchronized@2026-12-29 10:50:00 |
| cargo-validation-and-pricing-engine | docs/wiki/cargo-validation-and-pricing-engine.md | c14c0f5fec0b | synchronized@2026-12-26 21:10:00 | synchronized@2026-12-26 21:10:00 | synchronized@2026-12-26 21:10:00 |
| cargo-approval-allocation-and-change | docs/wiki/cargo-approval-allocation-and-change.md | f8d0a615b701 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| cargo-cba-fbl-and-pull-goods | docs/wiki/cargo-cba-fbl-and-pull-goods.md | 889496f0189c | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| cargo-portal-openapi-and-flags | docs/wiki/cargo-portal-openapi-and-flags.md | c903906a099f | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 | synchronized@2026-12-25 14:25:00 |
| cargo-capacity-season-scr-and-gantt | docs/wiki/cargo-capacity-season-scr-and-gantt.md | 632975d5f268 | synchronized@2026-12-29 10:50:00 | synchronized@2026-12-29 10:50:00 | synchronized@2026-12-29 10:50:00 |
| erp-fundamentals-basics | docs/wiki/erp-fundamentals-basics.md | f6728c8e1600 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 |
| erp-fundamentals-mechanics | docs/wiki/erp-fundamentals-mechanics.md | 87d80956ee5c | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 |
| erp-fundamentals-evolution | docs/wiki/erp-fundamentals-evolution.md | 2173942fefe6 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 |
| cargo-fundamentals-basics | docs/wiki/cargo-fundamentals-basics.md | 1e034d832bf2 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 |
| cargo-fundamentals-mechanics | docs/wiki/cargo-fundamentals-mechanics.md | 586dc689d0e7 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 |
| cargo-fundamentals-evolution | docs/wiki/cargo-fundamentals-evolution.md | 3928b7d34f45 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 | synchronized@2026-12-25 19:50:00 |
| usage-workflow | docs/wiki/usage-workflow.md | 8858aae48c14 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| usage-ops-monitor | docs/wiki/usage-ops-monitor.md | 452ac94c4ed1 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 | synchronized@2026-12-26 22:35:00 |
| mdm-fundamentals-and-flows | docs/wiki/mdm-fundamentals-and-flows.md | f5937315c17d | synchronized@2026-12-27 15:30:00 | synchronized@2026-12-27 15:30:00 | synchronized@2026-12-27 15:30:00 |
| mdm-four-layer-architecture | docs/wiki/mdm-four-layer-architecture.md | b7f23f843262 | synchronized@2026-12-27 15:30:00 | synchronized@2026-12-27 15:30:00 | synchronized@2026-12-27 15:30:00 |
| console-rbac-and-governance | docs/wiki/console-rbac-and-governance.md | baac7e92ac8e | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 |
| auth-console-architecture-and-data | docs/wiki/auth-console-architecture-and-data.md | 52de80a06f3e | synchronized@2026-12-27 15:30:00 | synchronized@2026-12-27 15:30:00 | synchronized@2026-12-27 15:30:00 |
| tenancy-architecture-and-data | docs/wiki/tenancy-architecture-and-data.md | ff4c73d4e3e4 | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 |
| workflow-architecture-and-data | docs/wiki/workflow-architecture-and-data.md | 9ccad9d058f2 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| mq-architecture-and-data | docs/wiki/mq-architecture-and-data.md | 6faf906127a5 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| distributed-jobs-architecture-and-data | docs/wiki/distributed-jobs-architecture-and-data.md | 08400c759f28 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| logging-architecture-and-data | docs/wiki/logging-architecture-and-data.md | 098cacd7c14a | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| observability-architecture-and-data | docs/wiki/observability-architecture-and-data.md | 458630236558 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| common-overview-and-architecture | docs/wiki/common-overview-and-architecture.md | c8473857f53a | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 |
| harness-ai-architecture-and-facts | docs/wiki/harness-ai-architecture-and-facts.md | 93f347bb3563 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| erp-crm-pipeline-and-security | docs/wiki/erp-crm-pipeline-and-security.md | 283c61115de6 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| erp-srm-lifecycle-and-portal-saga | docs/wiki/erp-srm-lifecycle-and-portal-saga.md | b0f8a411fc12 | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 | synchronized@2026-12-27 16:20:00 |
| erp-procurement-p2p-boundaries | docs/wiki/erp-procurement-p2p-boundaries.md | 61dbf0152af9 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| erp-asset-lifecycle-and-occupancy | docs/wiki/erp-asset-lifecycle-and-occupancy.md | 3e97138c152a | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |
| cargo-four-layer-architecture | docs/wiki/cargo-four-layer-architecture.md | 8e41db441fc0 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 | synchronized@2026-12-27 16:00:00 |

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
