<script setup lang="ts">
/**
 * @module components/workspace/WorkspaceSubNav
 * 工作台吸顶二级视角切换条（借鉴云控制台二级标签栏，高 46px）：
 * 左侧提供「概览 / 应用目录 / 待办审批 / 个人任务」视角切换，
 * 右侧展示来自共享 Store 的真实已授权待办数字胶囊（无权限或未加载完成时不伪造 0）。
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useWorkspaceStore } from '@/stores/workspace'

export type WorkspaceViewTab = 'overview' | 'apps' | 'approvals' | 'jobs'

const props = defineProps<{
  /** 当前激活的工作台视角 */
  activeView: WorkspaceViewTab
  /** 当前账号是否可见工作流审批面板 */
  showWorkflow: boolean
}>()

const emit = defineEmits<{
  (event: 'change', tab: WorkspaceViewTab): void
  (event: 'refresh'): void
}>()

const { t } = useI18n()
const workspaceStore = useWorkspaceStore()

/** 真实待办审批数：仅在工作流卡片已加载成功且存在有效数值时返回，绝不把未加载/失败伪装成 0。 */
const workflowTodoCount = computed<number | null>(() => {
  if (!props.showWorkflow) return null
  const card = workspaceStore.cards.workflow
  if (card.status !== 'loaded' && card.status !== 'empty') return null
  const metric = card.metrics.find((item) => item.id === 'todoCount')
  return typeof metric?.value === 'number' ? metric.value : null
})

/** 视角标签定义（审批视角按权限动态显示）。 */
const viewTabs = computed<{ id: WorkspaceViewTab; labelKey: string; icon: string }[]>(() => {
  const list: { id: WorkspaceViewTab; labelKey: string; icon: string }[] = [
    { id: 'overview', labelKey: 'workspace.tabs.overview', icon: 'Odometer' },
    { id: 'apps', labelKey: 'workspace.tabs.apps', icon: 'Grid' },
  ]
  if (props.showWorkflow) {
    list.push({ id: 'approvals', labelKey: 'workspace.tabs.approvals', icon: 'DocumentChecked' })
  }
  list.push({ id: 'jobs', labelKey: 'workspace.tabs.jobs', icon: 'Timer' })
  return list
})

function selectTab(tab: WorkspaceViewTab): void {
  emit('change', tab)
}
</script>

<template>
  <nav class="ws-subnav" :aria-label="t('workspace.title')">
    <div class="ws-subnav__inner">
      <div class="ws-subnav__tabs" role="tablist">
        <button
          v-for="tab in viewTabs"
          :key="tab.id"
          type="button"
          role="tab"
          :aria-selected="props.activeView === tab.id"
          class="ws-subnav__tab"
          :class="{ 'ws-subnav__tab--active': props.activeView === tab.id }"
          @click="selectTab(tab.id)"
        >
          <el-icon><component :is="tab.icon" /></el-icon>
          <span>{{ t(tab.labelKey) }}</span>
        </button>
      </div>

      <div class="ws-subnav__actions">
        <button
          v-if="workflowTodoCount !== null"
          type="button"
          class="ws-subnav__todo-pill"
          @click="selectTab('approvals')"
        >
          <el-icon><DocumentChecked /></el-icon>
          <span>{{ t('workspace.tabs.todoBadge') }}</span>
          <strong class="omni-num">{{ workflowTodoCount }}</strong>
        </button>
        <el-button text class="ws-subnav__refresh" :title="t('common.refresh')" @click="emit('refresh')">
          <el-icon><Refresh /></el-icon>
          <span class="ws-subnav__refresh-text">{{ t('common.refresh') }}</span>
        </el-button>
      </div>
    </div>
  </nav>
</template>

<style scoped lang="scss">
.ws-subnav {
  position: sticky;
  top: 52px;
  z-index: 90;
  width: 100%;
  background: var(--omni-bg-surface);
  border-bottom: 1px solid var(--omni-border-subtle);
}

.ws-subnav__inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  max-width: 1600px;
  min-height: 46px;
  margin: 0 auto;
  padding: 0 24px;
}

.ws-subnav__tabs {
  display: flex;
  align-items: stretch;
  gap: 4px;
  overflow-x: auto;
  scrollbar-width: none;

  &::-webkit-scrollbar {
    display: none;
  }
}

.ws-subnav__tab {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 46px;
  padding: 0 14px;
  border: 0;
  background: transparent;
  color: var(--omni-text-secondary);
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: color var(--omni-duration-fast) var(--omni-ease-smooth);

  &:hover {
    color: var(--omni-text-primary);
  }

  .el-icon {
    font-size: 15px;
  }
}

.ws-subnav__tab--active {
  color: var(--omni-accent-blue);
  font-weight: 600;

  &::after {
    content: '';
    position: absolute;
    left: 14px;
    right: 14px;
    bottom: 0;
    height: 2px;
    border-radius: 2px 2px 0 0;
    background: var(--omni-accent-blue);
  }
}

.ws-subnav__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.ws-subnav__todo-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 12px;
  border: 1px solid transparent;
  border-radius: var(--omni-radius-full);
  background: var(--omni-accent-soft);
  color: var(--omni-accent-blue);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--omni-duration-fast), border-color var(--omni-duration-fast);

  strong {
    font-weight: 700;
  }

  &:hover {
    background: var(--omni-accent-soft-hover);
    border-color: var(--omni-border-glow);
  }
}

.ws-subnav__refresh {
  height: 30px;
  padding: 0 10px;
  border-radius: var(--omni-radius-md);
  color: var(--omni-text-secondary);
  font-size: 13px;

  &:hover {
    background: var(--omni-bg-subtle);
    color: var(--omni-accent-blue);
  }
}

@media (max-width: 768px) {
  .ws-subnav {
    position: static;
  }

  .ws-subnav__inner {
    padding: 0 12px;
  }

  .ws-subnav__tab {
    padding: 0 10px;
    font-size: 13px;
  }

  .ws-subnav__refresh-text {
    display: none;
  }
}
</style>
