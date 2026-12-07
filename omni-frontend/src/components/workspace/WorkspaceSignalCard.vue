<script setup lang="ts">
/**
 * @module components/workspace/WorkspaceSignalCard
 * 工作台单张业务信号卡：
 * - 挂载时按卡片定义触发 `workspaceSignalsStore.loadCard(def.id)`，各自独立加载、独立失败重试；
 * - 展示 2~3 个等宽数字指标（异常项支持警告高亮），缺失字段渲染 `—` 绝不伪造 0；
 * - 行动按钮采用与抽屉/目录一致的同源真实 `href` 新标签方案（由 `router.resolve(def.actionRoute)` 派生，不可解析时禁用），
 *   点击时触发零阻塞轻量信标 `emitWorkspaceClick`（零 PII）。
 */
import { computed, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { resolveDisplayText } from '@/utils/errors'
import { useWorkspaceSignalsStore } from '@/stores/workspaceSignals'
import { emitWorkspaceClick } from '@/utils/workspace-telemetry'
import type { WorkspaceSignalCardDefinition } from '@/utils/workspace-signals'

const props = defineProps<{
  definition: WorkspaceSignalCardDefinition
}>()

const { t } = useI18n()
const router = useRouter()
const signalsStore = useWorkspaceSignalsStore()

const card = computed(() => signalsStore.cards[props.definition.id])
const isBusy = computed(() => card.value.status === 'idle' || card.value.status === 'loading')
const headingId = computed(() => `ws-signal-${props.definition.id}-title`)

const failureText = computed(() =>
  card.value.display === null ? t('request.requestFailed') : resolveDisplayText(card.value.display),
)

/** 同源真实 href：不可解析时返回 null 渲染为禁用态，绝不合成死链。 */
const actionHref = computed<string | null>(() => {
  const resolved = router.resolve(props.definition.actionRoute)
  return resolved.matched.length > 0 ? resolved.href : null
})

function load(): void {
  void signalsStore.loadCard(props.definition.id)
}

function handleActionClick(): void {
  const identity = signalsStore.currentIdentity
  if (identity === null) return
  emitWorkspaceClick({
    surface: 'signal_card',
    moduleCode: props.definition.moduleCode,
    cardId: props.definition.id,
    bucket: signalsStore.experimentBucket,
    tenantId: identity.tenantId,
    userId: identity.userId,
  })
}

onMounted(load)
</script>

<template>
  <section class="ws-card ws-signal" :aria-labelledby="headingId">
    <header class="ws-card__head ws-card__head--between">
      <div class="ws-card__head-left">
        <span class="ws-card__chip"><el-icon><component :is="props.definition.icon" /></el-icon></span>
        <h2 :id="headingId" class="ws-card__title">{{ t(props.definition.titleKey) }}</h2>
      </div>
      <a
        v-if="actionHref !== null"
        class="ws-signal__action"
        :href="actionHref"
        target="_blank"
        rel="noopener noreferrer"
        :title="t('common.openInNewTab')"
        @click="handleActionClick"
      >
        <span>{{ t(props.definition.actionLabelKey) }}</span>
        <el-icon><ArrowRight /></el-icon>
      </a>
      <button v-else type="button" class="ws-signal__action ws-signal__action--disabled" disabled>
        <span>{{ t(props.definition.actionLabelKey) }}</span>
      </button>
    </header>

    <div class="ws-signal__panel">
      <p v-if="isBusy" class="ws-card__status" role="status">{{ t('common.loading') }}</p>
      <p v-else-if="card.status === 'unavailable'" class="ws-card__status">{{ t('workspace.stats.unavailable') }}</p>
      <p v-else-if="card.status === 'empty'" class="ws-card__status">{{ t('workspace.stats.empty') }}</p>
      <div v-else-if="card.status === 'failed'" class="ws-card__status ws-card__status--failed" role="alert">
        <span>{{ failureText }}</span>
        <el-button text type="primary" @click="load">
          <el-icon><Refresh /></el-icon>
          <span>{{ t('common.retry') }}</span>
        </el-button>
      </div>
      <dl v-else class="ws-signal__list">
        <div v-for="metric in card.metrics" :key="metric.id" class="ws-signal__item">
          <dt class="ws-signal__label">{{ t(metric.labelKey) }}</dt>
          <dd
            class="ws-signal__value omni-num"
            :class="{ 'ws-signal__value--warn': metric.emphasis === 'warning' && typeof metric.value === 'number' && metric.value > 0 }"
          >
            {{ metric.value === null ? '—' : metric.value }}
          </dd>
        </div>
      </dl>
    </div>
  </section>
</template>

<style scoped lang="scss">
.ws-signal {
  min-width: 0;
  padding: 18px 20px;
  border: 1px solid var(--omni-border-subtle);
  border-radius: var(--omni-radius-card);
  background: var(--omni-bg-surface);
  box-shadow: var(--omni-shadow-sm);
}

.ws-card__head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.ws-card__head--between {
  justify-content: space-between;
  flex-wrap: wrap;
}

.ws-card__head-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.ws-card__chip {
  flex: none;
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 7px;
  background: var(--omni-accent-soft);
  color: var(--omni-accent-blue);
  font-size: 15px;
}

.ws-card__title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--omni-text-primary);
}

.ws-signal__action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border: 0;
  border-radius: var(--omni-radius-sm);
  background: transparent;
  color: var(--omni-accent-blue);
  font-size: 12.5px;
  font-weight: 500;
  text-decoration: none;
  cursor: pointer;

  &:hover {
    background: var(--omni-accent-soft);
  }
}

.ws-signal__action--disabled {
  color: var(--omni-text-tertiary);
  cursor: default;
  opacity: 0.55;

  &:hover {
    background: transparent;
  }
}

.ws-signal__panel {
  padding: 10px;
  border-radius: var(--omni-radius-panel);
  background: var(--omni-bg-subtle);
}

.ws-card__status {
  margin: 0;
  padding: 6px 4px;
  color: var(--omni-text-secondary);
  font-size: 13px;
}

.ws-card__status--failed {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ws-signal__list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
}

.ws-signal__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-width: 0;
  min-height: 40px;
  padding: 8px 14px;
  border: 1px solid var(--omni-border-subtle);
  border-radius: var(--omni-radius-md);
  background: var(--omni-bg-tile);
}

.ws-signal__label {
  min-width: 0;
  color: var(--omni-text-secondary);
  font-size: 13px;
}

.ws-signal__value {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--omni-text-primary);
}

.ws-signal__value--warn {
  color: var(--el-color-warning);
}
</style>
