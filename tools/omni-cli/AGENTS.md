# tools/omni-cli/AGENTS.md

本文件承载 `@omni-stack/cli`、`tools/omni-mcp` 与 `tools/omni-eval` 工具链开发约定。

## 1. 单一版本与事务安全
- `tools/omni-cli/package.json` 的 `version` 与 `src/service-generator.ts` 的 `GENERATOR_VERSION` 必须保持唯一一致（由 `fact-drift-check.mjs` 强制校验）。
- 任何写工作区的生成器（`preset create`、`create-service`、`service integrate`、`generate crud`）必须默认只读预览，仅显式 `--apply` 才执行跨文件原子写入，并保留写前 Git 脏文件与摘要校验。
- 只读/校验命令提供 `--json` 稳定输出信封（符合 `scaffold/schemas/cli-output.schema.json`），stdout 仅输出纯 JSON，诊断输出走 stderr。

## 2. 容器内测试命令
```bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm test
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:quality-gates
```
