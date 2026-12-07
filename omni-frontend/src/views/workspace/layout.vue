<script setup lang="ts">
/**
 * 个人工作台布局壳层：共享顶栏提供全授权应用、搜索、语言、主题和账户。
 * 品牌只展示平台标识与当前工作台胶囊，不提供返回官网/Wiki或独立私有子页的导航。
 * 主体由工作台驾驶舱及兼容路由承载，业务列表继续沿用原权限和接口。
 * 壳层自身不发起任何私有统计或业务请求；数据加载由各子页按现有守卫与 API 负责。
 */
import { useI18n } from 'vue-i18n'
import ConsoleHeader from '@/components/ConsoleHeader.vue'

const { t } = useI18n()
</script>

<template>
  <div class="workspace-layout">
    <ConsoleHeader>
      <template #brand>
        <div class="workspace-brand-group">
          <strong class="workspace-brand gradient-text">{{ t('common.appName') }}</strong>
          <span class="workspace-pill">
            <el-icon><Odometer /></el-icon>
            <span>{{ t('workspace.title') }}</span>
          </span>
        </div>
      </template>
    </ConsoleHeader>

    <main class="ws-body">
      <router-view />
    </main>
  </div>
</template>

<style scoped lang="scss">
.workspace-layout {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  background: transparent;
}

.workspace-brand-group {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.workspace-brand {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.01em;
}

.workspace-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 26px;
  padding: 0 10px;
  border-radius: var(--omni-radius-md);
  background: var(--omni-bg-subtle);
  color: var(--omni-text-primary);
  font-size: 12.5px;
  font-weight: 600;

  .el-icon {
    color: var(--omni-accent-blue);
    font-size: 14px;
  }
}

.ws-body {
  flex: 1;
  min-width: 0;
  width: 100%;
}

@media (max-width: 640px) {
  .workspace-brand {
    font-size: 14px;
  }

  .workspace-pill {
    padding: 0 8px;
    font-size: 12px;
  }
}
</style>
