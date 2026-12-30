# omni-frontend/AGENTS.md

本文件承载前端开发规范（配合根 `AGENTS.md` 与 `docs/frontend-patterns.md` 生效）。

## 1. 核心约定
- 技术栈：Vue 3.5 + TypeScript 5.9 + Vite 8 + Element Plus + Pinia 3 + Vue Router 5 + Vue I18n（`zh-CN` / `en-US` / `ja-JP` / `ko-KR`）。
- 共享响应类型（`ApiResponse`、`PageResult`）唯一定义在 `src/types/api.ts`，禁止重复定义；OpenAPI 派生参考类型位于 `src/types/generated/`（只读，由 `omni contract gen-types` 生成）。
- Vue SFC 区块顺序严格为 `<script setup>` → `<template>` → `<style scoped>`（由 ESLint `vue/block-order` 强制检查）。
- `v-permission` 必须保留 `display: none` 行为（不得 `removeChild`），写按钮必须声明与后端 `@PreAuthorize` 匹配的权限码。
- 所有 `el-date-picker` 统一 `value-format="YYYY-MM-DD HH:mm:ss"`；高精度金额/单价字段按十进制字符串处理，禁止浮点数直接运算。

## 2. 零债务静态门禁（容器内执行）
```bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c 'npm run lint && npm run build && npm run test:unit'
```
- `npm run lint` 强制 `--max-warnings 0`，零错误零警告。
- 涉及界面文案变更时同步 4 语词条并运行 `npm run ui:i18n:check`。
