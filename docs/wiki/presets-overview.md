# 预设是什么：源码子集与生成工程的取舍

“预设”不是另一套代码，而是对模块目录的一次命名选择。`scaffold/presets/*.yaml` 只列出显式模块，真正的组件清单由 `scaffold/catalog/modules.yaml` 的依赖关系计算出来。理解这一点，才能判断裁剪的收益和代价。

## 显式模块与依赖闭包

以 core 为例：

```yaml
id: core
displayName: 核心平台
description: 认证、RBAC、组织、字典、日志与基础任务。
modules: [base, gateway, mysql, redis, nacos]
```

文件里只有 5 个显式模块，但 `base` 依赖 `auth`，`auth` 与 `nacos` 依赖 `platform`，`gateway` 依赖 `base`。当前 CLI 解析结果是 7 个模块：

```text
platform, auth, base, nacos, gateway, mysql, redis
```

所以阅读预设时必须区分两件事：

- **显式模块**：人写进预设文件的选择。
- **依赖闭包**：catalog 根据依赖计算出的实际模块集合。

只改显式列表、不检查闭包，容易误以为“没选就没有”。例如没有直接写 `auth`，但 core 的闭包包含它，因为登录与权限是基础平台的前提。

## 两种使用方式

同一份预设可以走两条路：

| 方式 | 命令形态 | 产物 | 适用场景 |
|---|---|---|---|
| 源码子集 | `dev up --preset core` | 在当前源码树内启动闭包对应的服务 | 阅读源码、调试、在同一仓库内开发 |
| 生成工程 | `preset create core --output ...` | 一个新的裁剪工程，含自己的锁、文档和 AI 入口 | 交付独立项目、从更小代码库开始 |

两者不是同义词：

- 源码子集保留完整源码树，只是启动更少的服务；未选模块可能仍在磁盘上。
- 生成工程会裁剪模块、前端资源、文档、种子与配置引用，产物必须自足，不能依赖原仓库路径。
- 两者都仍然需要数据库迁移、种子、私有配置和 Nacos 认证；裁剪减少的是组件，不是这些前置。

## 收益与代价

**收益**

- 更少的服务、端口和进程，启动与排错范围更小。
- 权限、菜单、网关路由和迁移只围绕选定闭包，阅读时噪声更少。
- 生成工程可作为独立交付物，避免把不需要的业务一起带走。

**代价**

- 预设只描述模块选择，不替你填写秘密、租户、端口冲突处理或外部依赖。
- 裁剪后的工程仍要跑迁移和种子；没有数据库，认证和权限无法工作。
- 资源不是零。catalog 为每个模块给出最小/建议内存提示；core 的七个模块合计为最小 3328 MB、建议 5632 MB。这是**配置提示的算术和，不是实测占用**，实际值取决于 JVM、数据库缓存、构建和宿主环境。
- 组件减少不等于复杂度归零：Nacos 配置、网关断言、数据库连接和日志仍要理解。

## 六种预设的定位

| 预设 | 一句话 | 详细页面 |
|---|---|---|
| `core` | 认证、RBAC、组织、字典、日志与基础平台 | [core 预设](preset-core.md) |
| `workflow` | 在基础上加入独立审批服务 | [workflow 预设](preset-workflow.md) |
| `crm` | 加入 CRM 销售链路 | [crm 预设](preset-crm.md) |
| `supply-chain` | 加入主数据、SRM、采购与资产 | [supply-chain 预设](preset-supply-chain.md) |
| `full` | 核心平台、工作流、CRM、供应链与主数据并集 | [full 预设](preset-full.md) |
| `erp-full` | 完整 7 大 ERP 业务域（主数据、库存、财务、销售、制造、项目、人力）全栈组合 | [erp-full 预设](preset-erp-full.md) |

本表只给定位，不复制依赖矩阵；横向对照见[预设选择指南](../preset-quick-selection.md)与[依赖矩阵](../preset-dependency-matrix.md)。选择前应同时看显式模块、闭包、服务、端口和资源提示，而不是只看预设名字。

## 历史五预设 × 两路径：历史实测矩阵（引入 erp-full 前快照）

下表保留引入 `erp-full` 之前、覆盖裁剪缺陷修复前的五预设执行快照，其中的容器数、菜单数和待审数量均为当时数据，不代表当前版本（`erp-full` 见 [erp-full 预设](preset-erp-full.md)）。旧生成器曾因缺少证据而裁掉覆盖要求，因此旧 G7 和 `automated-delivery-pass` **不能作为当前完整验收依据**。构建、启动和交付角色隔离的历史证据可在输入仍有效时复用；当前发布必须重新通过未删减适用要求的 G6/G7 和必要的 G11。

| 预设 | 源码路径：同一 `omni-stack` 环境原位替换 | 生成路径：固定产物位 + 交付角色 |
|---|---|---|
| [core](preset-core.md) | 4 个镜像构建并原位替换（auth/base/gateway/frontend）；healthy、前端 200；真实验证码登录 200；菜单 57 节点，其中 36 个业务码来自共享库既有授权（菜单⇔授权机制与种子裁剪 141→0 已证）；结束恢复 15 容器。**未实测**：core 种子空库首装的运行时“无业务菜单”。 | G6 7 模块/8 服务；G7 生成物后端与前端 build/lint 通过；交付角色 NO_SOURCE/NO_SOCKET 自足；4 个生成镜像原位替换并以真实登录/菜单/工作台核验；随后恢复仓镜像；交付门 `automated-delivery-pass`（18 项检查 0 失败、162 条译文待审、`release_ready=false`）。 |
| [workflow](preset-workflow.md) | 5 个镜像替换；healthy、前端 200；真实验证码登录第 2 次尝试 code 200（第 1/3 次为目视读码错误，已如实记录）；菜单 57 含 workflow 五码；恢复 15 容器。 | G6 8 模块/9 服务；G7 一次通过（卷内 Maven 热缓存 + 代理）；交付角色自足；5 个生成镜像替换、登录 200、菜单含 workflow 五码、工作台截图目视；仓镜像重建恢复；交付门 `automated-delivery-pass`（modules=8、177 待审、`release_ready=false`）。 |
| [crm](preset-crm.md) | 5 个镜像替换；healthy、前端 200；`/api/crm/leads` 无令牌 401；登录 200、菜单 57 含 6 个 CRM 菜单；只读数据 lead 8/customer 5/opportunity 6/activity 13/stage 6；恢复 15 容器。**未验证**：CRM 页面的浏览器视觉渲染（归视觉门）。 | G6 8 模块/9 服务；前端首跑因 rolldown 原生绑定缺失与 Maven TLS 中断失败，经代理与热缓存后 G7 通过；交付角色自足（首跑检出提交镜像残留 socket，改基础镜像重跑）；5 个生成镜像替换、登录 200、菜单含 crm 六码；`pre-wp14` 备份标签恢复；交付门 `automated-delivery-pass`（modules=8、171 待审、`release_ready=false`）。 |
| [supply-chain](preset-supply-chain.md) | 8 个镜像替换（CRM 停用）；healthy、前端 200；4 条业务路由无令牌 401；管理员登录 200、菜单 57（srm 11/采购 8/资产 5/workflow 5）；只读数据供应商 2、门户用户 2、物料/申请/订单/资产 0；门户身份按正式邀请→注册→入驻 Saga 取得（25 秒内 COMPLETED、门户关联 ACTIVE、重新登录、三页签可用、内部管理端 403）；恢复 15 容器。**未完成**：`supplier1` 种子口令登录（口令只以哈希存在，未猜测、未绕过）。 | G6 13 模块/15 服务；G7 一次通过；交付角色自足；8 个生成镜像替换、登录 200、菜单 57、截图目视；`pre-wp15` 备份恢复；交付门前两轮因 srm 截图覆盖旧标记 partial 报红，核实 8 个 required_flows 均有经门校验的真实截图后据实翻 covered，第 4 轮 `automated-delivery-pass`（modules=13、201 待审、`release_ready=false`）。 |
| [full](preset-full.md) | 9 个镜像替换；healthy、前端 200；5 条业务路由无令牌 401；管理员真实验证码登录 200、菜单 57（CRM 7/SRM 11/采购 8/资产 5/工作流 5/系统 13/基础 4）；保持 15 容器 full 基线，无额外项目/网络/卷/端口。 | G6 14 模块/16 服务；G7 一次通过；交付角色自足；9 个生成镜像替换、登录/菜单/工作台核验；`pre-wp16` 备份恢复九服务；交付门首轮因 srm 截图标记、171 待审与 post-build `npm ci` ECONNRESET 报 `automated-delivery-fail`，第 5 轮 `automated-delivery-pass`（modules=14、210 待审、`release_ready=false`）。 |

三点共同边界：

- **历史五预设空库首次安装均未实测**：当时验证环境是 full 已初始化的共享库，且不允许第二环境、新库或清库；共享库结果不能当作空库安装结果。
- **发布就绪不能只看待审数**：表中 `release_ready=false` 和 18 项绿灯属于历史结果；还必须核对当前译文审校、完整覆盖及实际门禁，不能把旧通过记录直接继承到新生成物。
- **healthy 与登录成功不等于业务闭环**：表中历史窗口没有验证跨模块深度链路；后续完成的链路只能由对应版本的真实业务证据支持，不能从本表推断。

## 选择时先问四个问题

1. **需要哪些身份与权限？** 没有业务模块时，core 是否已覆盖登录、租户、角色、组织与字典。
2. **需要哪些运行时依赖？** 数据库、Redis、Nacos 是否都在闭包内；调度中心、消息队列是否被选入。
3. **配置从哪里来？** `.env`、Nacos 配置、数据库初始化分别由谁提供。
4. **要源码子集还是生成工程？** 前者适合开发，后者适合交付；验证口径不同。

## 一个容易忽略的边界

core 的描述包含“基础任务”，但当前 core 闭包**不包含 xxl-job**。`platform` 带有任务公共模块，`base` 也包含任务相关代码与接口，但调度中心服务不在 core 的 Compose 服务集合中。需要实际运行系统/个人定时任务时，应选择包含 `xxl-job` 的预设，或明确接受“任务代码存在、调度中心缺席”的限制。不要把模块代码的存在写成调度已可用。

下一步阅读 [core 预设的实际组件](preset-core.md)、[full 预设的组合能力](preset-full.md)或 [erp-full 预设](preset-erp-full.md)，也可回到[预设选择指南](../preset-quick-selection.md)。
