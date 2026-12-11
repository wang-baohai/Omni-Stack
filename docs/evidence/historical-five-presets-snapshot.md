# 历史五预设 × 两路径实测快照（引入 erp-full 前）

> 本文件归档自 [预设概览与取舍](../wiki/presets-overview.md)，保留引入 `erp-full` 之前、覆盖裁剪缺陷修复前的五预设执行快照，供追溯历史背景使用，**不代表当前版本或完整发布验收结论**。

下表中的容器数、菜单数和待审数量均为当时数据（`erp-full` 见 [erp-full 预设](../wiki/preset-erp-full.md)）。旧生成器曾因缺少证据而裁掉覆盖要求，因此旧 G7 和 `automated-delivery-pass` **不能作为当前完整验收依据**。构建、启动和交付角色隔离的历史证据可在输入仍有效时复用；当前发布必须重新通过未删减适用要求的 G6/G7 和必要的 G11。

| 预设 | 源码路径：同一 `omni-stack` 环境原位替换 | 生成路径：固定产物位 + 交付角色 |
|---|---|---|
| [core](../wiki/preset-core.md) | 4 个镜像构建并原位替换（auth/base/gateway/frontend）；healthy、前端 200；真实验证码登录 200；菜单 57 节点，其中 36 个业务码来自共享库既有授权（菜单⇔授权机制与种子裁剪 141→0 已证）；结束恢复 15 容器。**未实测**：core 种子空库首装的运行时“无业务菜单”。 | G6 7 模块/8 服务；G7 生成物后端与前端 build/lint 通过；交付角色 NO_SOURCE/NO_SOCKET 自足；4 个生成镜像原位替换并以真实登录/菜单/工作台核验；随后恢复仓镜像；交付门 `automated-delivery-pass`（18 项检查 0 失败、162 条译文待审、`release_ready=false`）。 |
| [workflow](../wiki/preset-workflow.md) | 5 个镜像替换；healthy、前端 200；真实验证码登录第 2 次尝试 code 200（第 1/3 次为目视读码错误，已如实记录）；菜单 57 含 workflow 五码；恢复 15 容器。 | G6 8 模块/9 服务；G7 一次通过（卷内 Maven 热缓存 + 代理）；交付角色自足；5 个生成镜像替换、登录 200、菜单含 workflow 五码、工作台截图目视；仓镜像重建恢复；交付门 `automated-delivery-pass`（modules=8、177 待审、`release_ready=false`）。 |
| [crm](../wiki/preset-crm.md) | 5 个镜像替换；healthy、前端 200；`/api/crm/leads` 无令牌 401；登录 200、菜单 57 含 6 个 CRM 菜单；只读数据 lead 8/customer 5/opportunity 6/activity 13/stage 6；恢复 15 容器。**未验证**：CRM 页面的浏览器视觉渲染（归视觉门）。 | G6 8 模块/9 服务；前端首跑因 rolldown 原生绑定缺失与 Maven TLS 中断失败，经代理与热缓存后 G7 通过；交付角色自足（首跑检出提交镜像残留 socket，改基础镜像重跑）；5 个生成镜像替换、登录 200、菜单含 crm 六码；`pre-wp14` 备份标签恢复；交付门 `automated-delivery-pass`（modules=8、171 待审、`release_ready=false`）。 |
| [supply-chain](../wiki/preset-supply-chain.md) | 8 个镜像替换（CRM 停用）；healthy、前端 200；4 条业务路由无令牌 401；管理员登录 200、菜单 57（srm 11/采购 8/资产 5/workflow 5）；只读数据供应商 2、门户用户 2、物料/申请/订单/资产 0；门户身份按正式邀请→注册→入驻 Saga 取得（25 秒内 COMPLETED、门户关联 ACTIVE、重新登录、三页签可用、内部管理端 403）；恢复 15 容器。**未完成**：`supplier1` 种子口令登录（口令只以哈希存在，未猜测、未绕过）。 | G6 13 模块/15 服务；G7 一次通过；交付角色自足；8 个生成镜像替换、登录 200、菜单 57、截图目视；`pre-wp15` 备份恢复；交付门前两轮因 srm 截图覆盖旧标记 partial 报红，核实 8 个 required_flows 均有经门校验的真实截图后据实翻 covered，第 4 轮 `automated-delivery-pass`（modules=13、201 待审、`release_ready=false`）。 |
| [full](../wiki/preset-full.md) | 9 个镜像替换；healthy、前端 200；5 条业务路由无令牌 401；管理员真实验证码登录 200、菜单 57（CRM 7/SRM 11/采购 8/资产 5/工作流 5/系统 13/基础 4）；保持 15 容器 full 基线，无额外项目/网络/卷/端口。 | G6 14 模块/16 服务；G7 一次通过；交付角色自足；9 个生成镜像替换、登录/菜单/工作台核验；`pre-wp16` 备份恢复九服务；交付门首轮因 srm 截图标记、171 待审与 post-build `npm ci` ECONNRESET 报 `automated-delivery-fail`，第 5 轮 `automated-delivery-pass`（modules=14、210 待审、`release_ready=false`）。 |

## 三点共同边界

- **历史五预设空库首次安装均未实测**：当时验证环境是 full 已初始化的共享库，且不允许第二环境、新库或清库；共享库结果不能当作空库安装结果。
- **发布就绪不能只看待审数**：表中 `release_ready=false` 和 18 项绿灯属于历史结果；还必须核对当前译文审校、完整覆盖及实际门禁，不能把旧通过记录直接继承到新生成物。
- **healthy 与登录成功不等于业务闭环**：表中历史窗口没有验证跨模块深度链路；后续完成的链路只能由对应版本的真实业务证据支持，不能从本表推断。
