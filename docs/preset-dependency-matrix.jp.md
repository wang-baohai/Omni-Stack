<!-- generated-by: @omni-stack/cli preset-docs; catalog-version: 1.0.0 -->
# プリセット依存関係マトリクス

> `scaffold/catalog/modules.yaml` から自動生成されます。事実表を手動で編集しないでください。

## モジュール

| モジュール | 種別 | 必須依存 | 任意モジュール | 競合 | バックエンド | Compose サービス | 権限ルート |
|---|---|---|---|---|---|---|---|
| platform | foundation | なし | なし | なし | omni-common-core, omni-common, omni-common-mybatis, omni-common-redis, omni-common-redis-reactive, omni-common-operlog, omni-common-job, omni-common-mqlog, omni-common-service, omni-common-archunit, omni-db-migrator | omni-db-migrator, omni-frontend | なし |
| auth | foundation | platform | rocketmq, xxl-job | なし | omni-auth | omni-auth | system |
| base | foundation | auth | rocketmq, xxl-job, crm | なし | omni-base | omni-base | base, dict, job, monitor |
| workflow | capability | base | rocketmq, xxl-job, master | なし | omni-common-workflow, omni-workflow | omni-workflow | workflow |
| crm | business | base | rocketmq, xxl-job, master | なし | omni-crm | omni-crm | crm |
| srm | business | workflow | rocketmq, xxl-job, procurement | なし | omni-srm | omni-srm | srm |
| master | business | auth, base | rocketmq, xxl-job, sales, finance, workflow | なし | omni-master | omni-master | master |
| procurement | business | srm, master | rocketmq, xxl-job, finance, workflow | なし | omni-procurement | omni-procurement | procurement |
| asset | business | procurement, srm | rocketmq, xxl-job, master, finance, workflow | なし | omni-asset | omni-asset | asset |
| nacos | infrastructure | platform | mysql | なし | なし | nacos | なし |
| xxl-job | infrastructure | platform | mysql, nacos | なし | なし | xxl-job-admin | なし |
| gateway | foundation | base | なし | なし | omni-gateway | omni-gateway | なし |
| mysql | infrastructure | なし | なし | なし | なし | mysql | なし |
| redis | infrastructure | なし | なし | なし | なし | redis | なし |
| rocketmq | infrastructure | なし | なし | なし | なし | rocketmq-namesrv, rocketmq-broker | なし |
| inventory | business | auth, base, master | なし | なし | omni-inventory | omni-inventory | inventory |
| finance | business | auth, base, master | rocketmq, xxl-job, asset, inventory, manufacturing, procurement, project, sales, srm, workflow | なし | omni-finance | omni-finance | finance |
| sales | business | auth, base, crm, master, inventory, finance | rocketmq, xxl-job | なし | omni-sales | omni-sales | sales |
| manufacturing | business | platform, auth, base, master, inventory, procurement | finance, sales | なし | omni-manufacturing | omni-manufacturing | manufacturing |
| project | business | platform, auth, base | なし | なし | omni-project | omni-project | project |
| hr | business | platform, auth, base, workflow | finance | なし | omni-hr | omni-hr | hr |
| flight | business | platform, auth, base | rocketmq, xxl-job | なし | omni-flight | omni-flight | flight |
| pricing | business | platform, auth, base, workflow, master | rocketmq, xxl-job | なし | omni-pricing | omni-pricing | pricing |
| booking | business | platform, auth, base, workflow, crm, master, flight, pricing | rocketmq, xxl-job | なし | omni-booking | omni-booking | booking |

## プリセット

| プリセット | 明示モジュール | 依存クロージャ | メモリ（最小/推奨） |
|---|---|---|---|
| core | base, gateway, mysql, redis, nacos | platform, auth, base, nacos, gateway, mysql, redis | 3328 MB / 5632 MB |
| crm | crm, gateway, mysql, redis, nacos | platform, auth, base, crm, nacos, gateway, mysql, redis | 3840 MB / 6400 MB |
| erp-full | crm, asset, master, inventory, finance, sales, manufacturing, project, hr, gateway, mysql, redis, nacos, rocketmq, xxl-job | platform, auth, base, workflow, crm, srm, master, procurement, asset, nacos, xxl-job, gateway, mysql, redis, rocketmq, inventory, finance, sales, manufacturing, project, hr | 10880 MB / 17152 MB |
| full | crm, asset, gateway, mysql, redis, nacos, rocketmq, xxl-job | platform, auth, base, workflow, crm, srm, master, procurement, asset, nacos, xxl-job, gateway, mysql, redis, rocketmq | 7808 MB / 12544 MB |
| supply-chain | asset, gateway, mysql, redis, nacos, rocketmq, xxl-job | platform, auth, base, workflow, srm, master, procurement, asset, nacos, xxl-job, gateway, mysql, redis, rocketmq | 7296 MB / 11776 MB |
| workflow | workflow, gateway, mysql, redis, nacos | platform, auth, base, workflow, nacos, gateway, mysql, redis | 4096 MB / 6656 MB |
