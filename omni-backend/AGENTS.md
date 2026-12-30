# omni-backend/AGENTS.md

本文件承载后端通用编码与机械式护栏约定（配合根 `AGENTS.md` 与 `docs/backend-patterns.md` 生效）。

## 1. 机械式护栏（自动执行，零豁免）
- **ArchUnit**（`omni-common-archunit`）：全 18 个微服务均挂载 `ArchitectureGuardTest`，编译测试期强制拦截 `@Autowired` 字段注入、`System.out/err`、缺少 `serialVersionUID`、业务控制器未返回 `R<T>`、外部写端点缺 `@PreAuthorize`、跨栈混用阻塞/响应式 Redis、非 `omni-workflow` 引入 Flowable、`omni-auth` 引入 `omni-common-operlog`。
- **Checkstyle**（`omni-backend/config/checkstyle/checkstyle.xml`）：禁止通配符导入（仅放行 `org.springframework.web.bind.annotation.*`）、禁止 `System.out/err/printStackTrace`、`// TODO` 必须带 `[module]` 前缀。
- **SpotBugs**（`effort=Max`, `threshold=High`）与 **JaCoCo** 覆盖率报告由父 POM 统一管理；子模块不得覆写父 POM 受管版本。

## 2. 分层与公共库规则
- 构建顺序：`omni-common-core` → 其他 `omni-common-*` → 业务微服务（Reactor 自动排序）。
- Servlet 业务服务引入 `omni-common-service` 即可获得标准预认证、内部 API、TenantLine/DataScope 与 XSS 回源能力；WebFlux 网关仅依赖 `omni-common-redis-reactive`。
- Service 层遵循 `XxxService` + `XxxServiceImpl`；构造器注入使用 `@RequiredArgsConstructor` + `private final`；所有日期查询参数声明 `@DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")`；金额 JSON 统一十进制字符串。
- `DataPermissionInterceptor` 必须位于 `PaginationInnerInterceptor` 之前，`DataScopeContext` 必须在 `finally` 清理。
- MQ 可靠消息必须通过 `ReliableMessageRelay.send(bindingName, payload, tenantId)` 显式传 `tenantId`，禁止隐式 ThreadLocal 解析。

## 3. 容器验证命令
- 增量验证（推荐）：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- verify --changed`
- 单模块构建：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl <module> -am test checkstyle:check spotbugs:check`
- 全量 Reactor：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw clean install`
