# 预设是什么：源码子集与生成工程的取舍

“预设”不是另一套代码，而是对模块目录的一次命名选择。scaffold/presets/*.yaml 只列出显式模块，真正的组件清单由 scaffold/catalog/modules.yaml 的依赖关系计算出来。理解这一点，才能判断裁剪的收益和代价。

## 显式模块与依赖闭包

以 core 为例：

```yaml
id: core
displayName: 核心平台
description: 认证、RBAC、组织、字典、日志与基础任务。
modules: [base, gateway, mysql, redis, nacos]
```

文件里只有 5 个显式模块，但 base 依赖 auth，auth 与 nacos 依赖 platform，gateway 依赖 base。当前 CLI 解析结果是 7 个模块：

```text
platform, auth, base, nacos, gateway, mysql, redis
```

所以阅读预设时必须区分两件事：

- 显式模块：人写进预设文件的选择。
- 依赖闭包：catalog 根据依赖计算出的实际模块集合。

只改显式列表、不检查闭包，容易误以为“没选就没有”。例如没有直接写 auth，但 core 的闭包包含它，因为登录与权限是基础平台的前提。

## 两种使用方式

同一份预设可以走两条路：

| 方式 | 命令形态 | 产物 | 适用场景 |
|---|---|---|---|
| 源码子集 | dev up --preset core | 在当前源码树内启动闭包对应的服务 | 阅读源码、调试、在同一仓库内开发 |
| 生成工程 | preset create core --output ... | 一个新的裁剪工程，含自己的锁、文档和 AI 入口 | 交付独立项目、从更小代码库开始 |

两者不是同义词：

- 源码子集保留完整源码树，只是启动更少的服务；未选模块可能仍在磁盘上。
- 生成工程会裁剪模块、前端资源、文档、种子与配置引用，产物必须自足，不能依赖原仓库路径。
- 两者都仍然需要数据库迁移、种子、私有配置和 Nacos 认证；裁剪减少的是组件，不是这些前置。

下图展示了在标准 omni-stack Docker Compose 项目中各容器全部处于健康状态时的运行面貌：

![Docker Compose 集群中 25 个服务容器的健康运行状态](../images/zh-CN/evidence-docker-compose-ps.png)

## 收益与代价

收益

- 更少的服务、端口和进程，启动与排错范围更小。
- 权限、菜单、网关路由和迁移只围绕选定闭包，阅读时噪声更少。
- 生成工程可作为独立交付物，避免把不需要的业务一起带走。

代价

- 预设只描述模块选择，不替你填写秘密、租户、端口冲突处理或外部依赖。
- 裁剪后的工程仍要跑迁移和种子；没有数据库，认证和权限无法工作。
- 资源不是零。catalog 为每个模块给出最小/建议内存提示；core 的七个模块合计为最小 3328 MB、建议 5632 MB。这是配置提示的算术和，不是实测占用，实际值取决于 JVM、数据库缓存、构建和宿主环境。
- 组件减少不等于复杂度归零：Nacos 配置、网关断言、数据库连接和日志仍要理解。

## 六种预设的定位

| 预设 | 一句话 | 详细页面 |
|---|---|---|
| core | 认证、RBAC、组织、字典、日志与基础平台 | [core 预设](preset-core.md) |
| workflow | 在基础上加入独立审批服务 | [workflow 预设](preset-workflow.md) |
| crm | 加入 CRM 销售链路 | [crm 预设](preset-crm.md) |
| supply-chain | 加入主数据、SRM、采购与资产 | [supply-chain 预设](preset-supply-chain.md) |
| full | 核心平台、工作流、CRM、供应链与主数据并集 | [full 预设](preset-full.md) |
| erp-full | 完整 7 大 ERP 业务域（主数据、库存、财务、销售、制造、项目、人力）全栈组合 | [erp-full 预设](preset-erp-full.md) |

本表只给定位，不复制依赖矩阵；横向对照见[预设选择指南](../preset-quick-selection.md)与[依赖矩阵](../preset-dependency-matrix.md)。选择前应同时看显式模块、闭包、服务、端口和资源提示，而不是只看预设名字。

下图对应源仓库 scaffold/presets/ 目录下的六份正式预设 YAML 声明与模块清单：

![六种正式预设的 scaffold/presets YAML 配置总览](../images/zh-CN/evidence-omni-cli-presets.png)

## 历史验证快照与口径边界

引入 erp-full 之前针对旧五预设（core / workflow / crm / supply-chain / full）的源码路径与生成路径实测记录已归档至仓内证据 docs/evidence/historical-five-presets-snapshot.md。历史快照只保留当时的容器数与阶段过程线索，不能代替当前版本的空库首装、完整覆盖门禁或跨模块业务闭环验证。

## 选择时先问四个问题

1. 需要哪些身份与权限？ 没有业务模块时，core 是否已覆盖登录、租户、角色、组织与字典。
2. 需要哪些运行时依赖？ 数据库、Redis、Nacos 是否都在闭包内；调度中心、消息队列是否被选入。
3. 配置从哪里来？ .env、Nacos 配置、数据库初始化分别由谁提供。
4. 要源码子集还是生成工程？ 前者适合开发，后者适合交付；验证口径不同。

## 一个容易忽略的边界

core 的描述包含“基础任务”，但当前 core 闭包不包含 xxl-job。platform 带有任务公共模块，base 也包含任务相关代码与接口，但调度中心服务不在 core 的 Compose 服务集合中。需要实际运行系统/个人定时任务时，应选择包含 xxl-job 的预设，或明确接受“任务代码存在、调度中心缺席”的限制。不要把模块代码的存在写成调度已可用。

下一步阅读 [core 预设的实际组件](preset-core.md)、[full 预设的组合能力](preset-full.md)或 [erp-full 预设](preset-erp-full.md)，也可回到[预设选择指南](../preset-quick-selection.md)。
