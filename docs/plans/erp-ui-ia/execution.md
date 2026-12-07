# 执行约束、Docker 单版本替换与交接规范

## 一、本机 Docker 硬约束

1. **禁止宿主机运行服务与构建**：全部前端构建、Lint、单测、i18n 校验在 `omni-stack-tools` 内执行；全部运行态镜像构建、迁移与容器替换在 `omni-stack` 内执行。
2. **标准工具门禁命令**：
   ```powershell
   docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build
   docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint
   docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run test:unit
   docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
   docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:check
   docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run typecheck:e2e
   ```
3. **单版本原地替换命令**（每个交付 WP 结尾必须执行）：
   ```powershell
   $oldId = docker image inspect omni-frontend:latest --format "{{.Id}}"
   docker compose -p omni-stack --profile full build omni-frontend
   docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
   docker inspect omni-stack-omni-frontend-1 --format "container={{.Image}}"
   docker image inspect omni-frontend:latest --format "latest={{.Id}}"
   # 若旧镜像仍残留则删除
   docker image rm $oldId
   ```
4. **数据库迁移命令**（WP-UI-03 必须执行）：
   ```powershell
   docker compose -p omni-stack --profile full run --rm -e DB_MIGRATOR_COMMAND=status omni-db-migrator
   docker compose -p omni-stack --profile full run --rm omni-db-migrator
   ```

## 二、强制交接读写门禁

- **Pre-Flight Read Gate**：每个 WP 和每个 Step 启动前必须先读取 `progress.md` 与 `handoff.md` 中前一步结论、修改清单、最新镜像 ID 与遗留注意点；前序未 `PASSED` 不得跳步。
- **Post-Step Write Gate**：每个 Step 完成后必须先完成本 Step 局部验收，再向 `handoff.md` 追加结构化交接段落并更新 `progress.md`。
- **WP 结束总体验收**：每个 WP 完成最后一个 Step 后必须执行 WP 全套门禁 + 原地镜像替换与旧镜像清理 + 浏览器实测，方可标记该 WP 为 `PASSED`。
