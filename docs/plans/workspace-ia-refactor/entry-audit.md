# 工作台入口地位前置审计报告（A5 & A1 基线留档）

> **计划编号**：`WORKSPACE-IA-2026`  
> **步骤编号**：`WP-WS-01-S01`（调研型 Step）  
> **采集时间**：`2026-12-06 10:55 +08:00`  
> **采集窗口**：近 14 个自然日（`--since 336h`）  
> **基线前端镜像 ID**：`sha256:bdf5cb68d97d88bb0cb02fd85eb3d19b39fbab5c3f55c106993a4eea76bdbdc7`

---

## 1. 原始查询结果（移走目录之前）

| 数据源 | 查询口径 | 实测结果 | 说明 |
| --- | --- | --- | --- |
| `omni-stack-omni-gateway-1` 日志 | `docker logs --since 336h` 匹配 `/api/base/my-job/stats` | `564` 行 | 工作台专属统计接口调用频次 |
| `omni-stack-omni-frontend-1` Nginx 日志 | `docker logs --since 336h` 匹配 `/workspace/overview` | `389` 行 | 前端冷启动/直达工作台概览访问 |
| `omni-stack-omni-frontend-1` Nginx 日志 | `docker logs --since 336h` 匹配 `/api/base/my-job/stats` | `44` 行 | 经 Nginx 代理的工作台统计调用 |
| `omni-stack-omni-frontend-1` Nginx 日志 | 匹配 `/api/(crm\|srm\|procurement\|asset\|finance\|inventory\|sales\|manufacturing\|project\|hr)/` | `41` 行 | 经 Nginx 代理的业务模块 API 调用 |
| `omni-stack-mysql-1` (`omni_auth.sys_audit_log`) | `SELECT COUNT(DISTINCT user_id), COUNT(*) FROM sys_audit_log` | 去重用户 `4` 人 / 总事件 `64` 条 | 当前为本地开发/验证环境 |

---

## 2. 指标计算与阈值核对

- `system_dau`（全系统去重活跃用户基数）：`≤ 4` 人（低于定量判定门槛 `20` 人）。
- `workspace_dau`（工作台去重活跃用户数）：受本地环境无多租户真实流量所限，无法拆分出统计有效的工作日日均去重人数；从 Nginx 代理请求对比看，工作台统计调用（`44` 次）与业务模块 API 调用（`41` 次）处于同一量级，说明在当前开发/验收使用中工作台确为高频落点，但不构成生产多用户统计样本。
- `workspace_entry_ratio`：因 `system_dau = 4 < 20`，**不具备统计学定量占比效力**。

---

## 3. 门禁结论（A5）

`GATE_DECISION: DEFER_WAIT_PILOT`

### 分支执行说明
1. **WP-WS-01（双落点收口、治理门禁、测试拆分）与 WP-WS-02（概览纯减法、目录下沉 `apps`、审批/任务懒挂载）**：无条件继续执行（属于结构性债务与首屏冗余请求修复）。
2. **WP-WS-03（CRM 单卡最小闭环 + 同期 A/B 机制 + Nginx `204` 信标）**：当前环境为本地验证环境，由用户确认按 `workspace_ia_refactor_plan.md` 启动工程落地，采用**小样本验证模式**（验证 CRM 单卡权限门控、`@ServiceDataScope` 隔离、Nginx `204` 日志与浏览器人工走查；保留同期 A/B 分流机制供后续首个试点租户采集 10 日日志使用）。
3. **WP-WS-04（扩至 SRM/Procurement/Asset 满编 4/4）**：须在 WP-WS-03 完成实测与验收后，依据 `handoff.md` 中的 `EXPAND_WP04` 门禁状态与用户确认后再推进。
