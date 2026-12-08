# 映射缺失时的两种哲学：销售 409 严拦截 vs 制造 MRP 软告警，与 CLI 防漂移

本文阐述主数据异步同步出现短暂延迟或历史数据缺失时的**分级降级策略（强拦截 vs 软告警）与脚手架依赖防漂移护栏**，避免“一刀切硬报错卡死全厂排产”或“静默放行产生无主应收账”，并用 CLI 静态单测守住模块依赖完整性。

## 一、为什么不能一刀切：按业务风险分级处置

异步事件同步非常优雅，但工程世界永远有“万一”：比如业务员在 CRM 建完客户 1 秒内就切到销售页下单，MQ Relay 还没来得及投递；或者历史采购订单里有一条还没建立 SKU 映射的旧物料。面对“主数据映射缺失”，不同业务场景绝不能采用同一种处理方式。

Omni-Stack 按业务风险高低，刻意采取了截然相反的两种工程哲学：直接触达库存扣减与财务应收挂账的销售下单实行零容忍 409 严拦截，而汇总上百条供需明细的制造 MRP 排产则采用不中断算力的软告警放行，两条路径最终都引导用户一键前往来源映射页完成补建：

```mermaid
flowchart TD
    MISS["主数据映射缺失<br/>异步延迟或历史缺漏"] --> RISK{"评估业务风险"}
    RISK -- "触发扣库与挂账" --> HARD["销售下单：409 严拦截<br/>携带前缀引导补建"]
    RISK -- "批量汇总排产" --> SOFT["制造 MRP：软告警放行<br/>记日志并页顶提示"]
    HARD --> FIX["跳转来源映射页<br/>补齐后重试生效"]
    SOFT --> FIX
```

## 二、销售下单：零容忍结构化 409 严拦截 + 一键跳转补建

销售订单直接触发库存扣减与财务应收挂账，缺少权威交易伙伴映射就会产生“无主应收账”。因此 `SalesOrderServiceImpl` 在映射缺失时果断抛出带机器可解析前缀的 HTTP 409：

<!-- omni:source path="omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java" -->
```java
        if (response == null || response.getCode() != 200 || response.getData() == null
                || response.getData().getTargetId() == null) {
            throw new BusinessException(409,
                    "MASTER_MAPPING_MISSING:CRM:CUSTOMER:" + customerId + " CRM 客户未映射到主数据伙伴");
        }
```

前端报价页捕获 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<id>` 后，不再只弹一句冷冰冰的“操作失败”，而是引导用户一键跳转到预填好参数的 `/admin/master/source-mapping` 补建映射，补齐后返回原单重试即可直接成功。

## 三、制造 MRP：不中断全厂排产，显式日志 + 页面黄色告警

反观制造 MRP 计划，一次运算往往汇总上百条销售需求与采购在途行。如果因为其中 1 条历史采购在途物料缺 SKU 映射就整个接口 409 崩溃，全厂生产计划都会被卡死。但历史上“静默降级不提示”同样危险——计划员会误以为所有在途供给都已计入。

因此 `ManufacturingPlanServiceImpl` 折中为 **“不中断算力 + 双重显式告警”**：后端打 `@Slf4j` `log.warn` 并将缺失清单写入 `PlanView.unmappedSupplyWarnings`，前端在计划页顶部以醒目的黄色 `<el-alert type="warning">` 展示并直链来源映射页：

<!-- omni:source path="omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java" -->
```java
            if (skuId == null) {
                log.warn("MRP 采购在途物料未建立主数据 SKU 映射: tenantId={}, materialId={}, materialCode={}",
                        tenantId, line.materialId(), line.materialCode());
                unmappedSupplyWarnings.add(line.materialCode() + " (ID:" + line.materialId() + ")");
            }
```

## 四、把模块依赖防漂移写进 CLI 单测

历史上 `sales`、`manufacturing`、`procurement` 代码里都调用了 `omni-master`，但 `scaffold/catalog/modules.yaml` 漏声明了 `master` 依赖且漏配了 7 个 ERP 模块的前端 globs，导致生成工程缺少主数据服务。现在 `tools/omni-cli/test/catalog.test.ts` 已固化两道静态扫描单测：
- 自动扫描全部后端 `@FeignClient` / `masterClient` 调用并核对 `modules.yaml` 依赖闭包；
- 自动校验凡在 `omni-frontend/src/views/<module>` 有真实视图的业务模块，`viewGlobs` 与 `apiGlobs` 绝不能为空数组。

## 五、实景验证入口

查看销售 409 恢复引导与制造 MRP 计划操作界面，请阅读 [销售管理教程](usage-sales.md) 与 [制造执行教程](usage-manufacturing.md)。
