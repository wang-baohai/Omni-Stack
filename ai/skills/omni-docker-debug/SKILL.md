---
name: omni-docker-debug
description: Diagnose local Omni-Stack Docker container health, image single-version drift, logs, Nacos/DB/MQ issues, and Prometheus/Loki observability without starting host servers.
---

Read `ai/knowledge/docker-verification.md`, `docs/docker-deployment.md`, and `docs/observability.md`.

1. **Host Zero-Server Rule**: Never launch Spring Boot, Vite, or VitePress directly on the host. Inspect and rebuild strictly inside local Docker (`-p omni-stack` for apps, `-p omni-stack-tools` for build/test runners).
2. **Baseline Triage**:
   - Run `omni dev doctor` (or MCP `omni_docker_inspect`) to verify `desktop-linux` context, container health, and running image ID vs local `:latest` tag parity.
   - Check fixed ports (`3000`, `3306`, `8100–8117`, management `19900–19917`); never drift ports to hide conflicts.
3. **Log & Trace Correlation**:
   - Use `omni dev logs --module <id> --tail 200 --project-name omni-stack` or query Loki/Tempo via observability stack (`--observability`) by `traceId` / `msgId`. Never paste tokens, cookies, or `.env` values into reports or logs.
4. **Single-Version In-Place Replacement**:
   - Rebuild only the affected service: `docker compose -p omni-stack --profile full build <service>`
   - Replace cleanly: `docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build <service>`
   - Verify container `.Image` equals tag `.Id`, run `docker image prune -f`, and never delete persistent named data volumes.
