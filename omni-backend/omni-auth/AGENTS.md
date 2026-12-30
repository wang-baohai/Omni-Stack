# omni-auth/AGENTS.md

- 权威事实：`docs/core-flows.md`、`docs/architecture.md`（6.1 / 11 节）。
- `omni-auth` 不引入 `omni-common-operlog`，不在控制器使用 `@OperLog`（由 ArchUnit 机械强制）；认证行为由 `sys_audit_log` 留存。
- 自助注册 `POST /api/auth/register` 为公开端点，必须校验一次性验证码与租户内用户名唯一性；所有用户创建路径必须调用 `assignDefaultRole()` 分配默认 `USER` 角色。
- 社交登录自动建号使用 `gh_` / `go_` / `ge_` 前缀并处理冲突回退。
- XSS 开关/规则写操作必须立即失效 Redis 缓存 `xss:enabled:{tenantId}` 与 `xss:rules:{tenantId}`。
