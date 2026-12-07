<script setup lang="ts">
/**
 * @module components/workspace/WorkspaceAppCatalog
 * 独立全宽应用目录组件（仅在工作台 `apps` 视角按需挂载）：
 * - 消费父级传入的统一导航派生条目（与顶栏应用抽屉完全同源，不发任何菜单或业务请求）；
 * - 当可见模块数 <= 5（如 preset-core 裁剪部署）时默认平铺网格，隐藏冗余业务域筛选胶囊条；
 * - 当可见模块数 > 5 时提供「按业务域 / 全部模块 / 我的收藏」分段切换与域筛选胶囊，并将平台运维域排在末位以视觉分隔。
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useWorkspaceSignalsStore } from '@/stores/workspaceSignals'
import { groupWorkspaceModulesByDomain, type WorkspaceDomainId } from '@/utils/workspace-domains'
import { emitWorkspaceClick } from '@/utils/workspace-telemetry'
import WorkspaceEntryList from '@/components/workspace/WorkspaceEntryList.vue'

/** 应用目录单条已授权模块项。 */
export interface AppCatalogEntry {
  id: string
  permissionCode: string
  title: string
  icon: string | null
  meta: string
  href: string | null
  routePath: string | null
}

const props = defineProps<{
  entries: AppCatalogEntry[]
  isLoading: boolean
  isFailed: boolean
  favoriteIds: string[]
}>()

const emit = defineEmits<{
  (event: 'retry'): void
  (event: 'toggle-favorite', id: string): void
}>()

const { t } = useI18n()
const signalsStore = useWorkspaceSignalsStore()

/** 捕获目录内模块链接点击并上报对照组/实验组纯入口点击事件，不阻塞原生链接跳转。 */
function handleCatalogClick(event: MouseEvent): void {
  const target = event.target instanceof Element ? event.target.closest('a.entry-list__link') : null
  if (!(target instanceof HTMLAnchorElement)) return
  const identity = signalsStore.currentIdentity
  if (identity === null) return
  const matched = props.entries.find((item) => item.href !== null && target.getAttribute('href') === item.href)
  if (!matched) return
  emitWorkspaceClick({
    surface: 'app_catalog',
    moduleCode: matched.permissionCode,
    bucket: signalsStore.experimentBucket,
    tenantId: identity.tenantId,
    userId: identity.userId,
  })
}

/** 展示模式：按业务域分组 / 全部模块平铺 / 仅看收藏。 */
const catalogMode = ref<'domain' | 'all' | 'favorites'>('domain')

/** 当前选中的业务域筛选胶囊（`all` 表示显示全部非空业务域）。 */
const selectedDomain = ref<'all' | WorkspaceDomainId>('all')

/** 本地快速筛选关键字（仅在已授权可见模块集合内过滤，不发任何请求）。 */
const catalogKeyword = ref('')

/** 小规模部署（<= 5 模块）直接平铺，避免强套过多业务域分组盒。 */
const showDomainGrouping = computed(() => props.entries.length > 5)

/** 全部非空业务域分组（按已授权模块派生，平台与治理域保持末位）。 */
const allDomainGroups = computed(() => groupWorkspaceModulesByDomain(props.entries))

/** 按关键字与收藏模式过滤后的应用条目。 */
const filteredAppEntries = computed(() => {
  const kw = catalogKeyword.value.trim().toLowerCase()
  return props.entries.filter((item) => {
    if (catalogMode.value === 'favorites' && !props.favoriteIds.includes(item.id)) return false
    if (kw !== '' && !item.title.toLowerCase().includes(kw) && !item.permissionCode.toLowerCase().includes(kw)) {
      return false
    }
    return true
  })
})

/** 按域筛选 + 关键字过滤后的 Bento 分组列表。 */
const visibleDomainGroups = computed(() => {
  const groups = groupWorkspaceModulesByDomain(filteredAppEntries.value)
  if (selectedDomain.value === 'all') return groups
  return groups.filter((group) => group.id === selectedDomain.value)
})

/** 若当前选中的业务域因失权或切换而消失，自动回到全部。 */
watch(allDomainGroups, (groups) => {
  if (selectedDomain.value !== 'all' && !groups.some((group) => group.id === selectedDomain.value)) {
    selectedDomain.value = 'all'
  }
})
</script>

<template>
  <section class="ws-card ws-card--apps" aria-labelledby="ws-overview-apps" @click.capture="handleCatalogClick">
    <header class="ws-card__head ws-card__head--between">
      <div class="ws-card__head-left">
        <span class="ws-card__chip"><el-icon><Grid /></el-icon></span>
        <h2 id="ws-overview-apps" class="ws-card__title">{{ t('workspace.overview.apps') }}</h2>
        <span v-if="!props.isLoading && !props.isFailed" class="ws-card__count omni-num">{{ props.entries.length }}</span>
      </div>

      <div v-if="showDomainGrouping" class="ws-segmented" role="group" :aria-label="t('workspace.overview.apps')">
        <button
          type="button"
          class="ws-segmented__btn"
          :class="{ 'ws-segmented__btn--active': catalogMode === 'domain' }"
          @click="catalogMode = 'domain'"
        >
          {{ t('workspace.catalog.byDomain') }}
        </button>
        <button
          type="button"
          class="ws-segmented__btn"
          :class="{ 'ws-segmented__btn--active': catalogMode === 'all' }"
          @click="catalogMode = 'all'"
        >
          {{ t('workspace.catalog.allModules') }}
        </button>
        <button
          type="button"
          class="ws-segmented__btn"
          :class="{ 'ws-segmented__btn--active': catalogMode === 'favorites' }"
          @click="catalogMode = 'favorites'"
        >
          {{ t('workspace.catalog.onlyFavorites') }}
        </button>
      </div>
    </header>

    <p v-if="props.isLoading" class="ws-card__status" role="status">{{ t('common.loading') }}</p>
    <div v-else-if="props.isFailed" class="ws-card__status ws-card__status--failed" role="alert">
      <span>{{ t('request.menuLoadFailed') }}</span>
      <el-button text type="primary" @click="emit('retry')">
        <el-icon><Refresh /></el-icon>
        <span>{{ t('common.retry') }}</span>
      </el-button>
    </div>
    <template v-else>
      <div v-if="props.entries.length > 0" class="ws-catalog-toolbar">
        <div v-if="showDomainGrouping && catalogMode === 'domain'" class="ws-domain-pills">
          <button
            type="button"
            class="ws-domain-pill"
            :class="{ 'ws-domain-pill--active': selectedDomain === 'all' }"
            @click="selectedDomain = 'all'"
          >
            <span>{{ t('workspace.domains.all') }}</span>
            <span class="ws-domain-pill__num omni-num">{{ props.entries.length }}</span>
          </button>
          <button
            v-for="group in allDomainGroups"
            :key="group.id"
            type="button"
            class="ws-domain-pill"
            :class="{ 'ws-domain-pill--active': selectedDomain === group.id }"
            @click="selectedDomain = group.id"
          >
            <span>{{ t(group.titleKey) }}</span>
            <span class="ws-domain-pill__num omni-num">{{ group.items.length }}</span>
          </button>
        </div>
        <el-input
          v-model="catalogKeyword"
          clearable
          size="small"
          class="ws-catalog-filter"
          :placeholder="t('workspace.catalog.filterPlaceholder')"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>

      <div v-if="showDomainGrouping && catalogMode === 'domain' && props.entries.length > 0" class="ws-domain-grid">
        <p v-if="visibleDomainGroups.length === 0" class="ws-card__status">
          {{ t('workspace.catalog.noMatch') }}
        </p>
        <div
          v-for="group in visibleDomainGroups"
          :key="group.id"
          class="ws-domain-box"
          :class="{ 'ws-domain-box--platform': group.id === 'platform-gov' }"
        >
          <header class="ws-domain-box__head">
            <span class="ws-domain-box__icon"><el-icon><component :is="group.icon" /></el-icon></span>
            <h3 class="ws-domain-box__title">{{ t(group.titleKey) }}</h3>
            <span class="ws-domain-box__count omni-num">{{ group.items.length }}</span>
          </header>
          <WorkspaceEntryList
            variant="bento"
            :items="group.items"
            :empty-text="t('common.noAccessibleApp')"
            :new-tab-title="t('common.openInNewTab')"
            :favorite-ids="props.favoriteIds"
            :favorite-title="t('common.favorite')"
            :unfavorite-title="t('common.unfavorite')"
            @toggle-favorite="emit('toggle-favorite', $event)"
          />
        </div>
      </div>

      <WorkspaceEntryList
        v-else
        variant="bento"
        :items="filteredAppEntries"
        :empty-text="props.entries.length === 0 ? t('common.noAccessibleApp') : (catalogMode === 'favorites' ? t('workspace.overview.noFavorites') : t('workspace.catalog.noMatch'))"
        :new-tab-title="t('common.openInNewTab')"
        :favorite-ids="props.favoriteIds"
        :favorite-title="t('common.favorite')"
        :unfavorite-title="t('common.unfavorite')"
        @toggle-favorite="emit('toggle-favorite', $event)"
      />
    </template>
  </section>
</template>

<style scoped lang="scss">
.ws-card {
  min-width: 0;
  padding: 20px 22px;
  border: 1px solid var(--omni-border-subtle);
  border-radius: var(--omni-radius-card);
  background: var(--omni-bg-surface);
  box-shadow: var(--omni-shadow-sm);
}

.ws-card__head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.ws-card__head--between {
  justify-content: space-between;
  flex-wrap: wrap;
}

.ws-card__head-left {
  display: flex;
  align-items: center;
  gap: 10px;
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
  font-size: 15.5px;
  font-weight: 600;
  color: var(--omni-text-primary);
}

.ws-card__count {
  padding: 1px 9px;
  border-radius: var(--omni-radius-full);
  background: var(--omni-accent-soft);
  color: var(--omni-accent-blue);
  font-size: 12px;
  font-weight: 600;
}

.ws-card__status {
  margin: 0;
  color: var(--omni-text-secondary);
  font-size: 13px;
}

.ws-card__status--failed {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--omni-space-sm);
}

.ws-segmented {
  display: inline-flex;
  align-items: center;
  padding: 3px;
  border-radius: var(--omni-radius-md);
  background: var(--omni-bg-subtle);
  gap: 2px;
}

.ws-segmented__btn {
  height: 28px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--omni-radius-sm);
  background: transparent;
  color: var(--omni-text-secondary);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--omni-duration-fast), color var(--omni-duration-fast), box-shadow var(--omni-duration-fast);

  &:hover {
    color: var(--omni-text-primary);
  }
}

.ws-segmented__btn--active {
  background: var(--omni-bg-surface);
  color: var(--omni-accent-blue);
  font-weight: 600;
  box-shadow: var(--omni-shadow-sm);
}

.ws-catalog-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.ws-domain-pills {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.ws-domain-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 11px;
  border: 0;
  border-radius: var(--omni-radius-sm);
  background: transparent;
  color: var(--omni-text-secondary);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--omni-duration-fast), color var(--omni-duration-fast);

  &:hover {
    background: var(--omni-bg-subtle);
    color: var(--omni-text-primary);
  }
}

.ws-domain-pill__num {
  font-size: 12px;
  opacity: 0.78;
}

.ws-domain-pill--active {
  background: var(--omni-accent-blue);
  color: #ffffff;

  &:hover {
    background: var(--omni-accent-blue);
    color: #ffffff;
  }

  .ws-domain-pill__num {
    opacity: 0.92;
  }
}

.ws-catalog-filter {
  width: 220px;
  flex-shrink: 0;
}

.ws-domain-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 14px;
}

.ws-domain-box {
  min-width: 0;
  padding: 14px;
  border-radius: var(--omni-radius-panel);
  background: var(--omni-bg-subtle);
}

.ws-domain-box--platform {
  border: 1px dashed var(--omni-border-subtle);
}

.ws-domain-box__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.ws-domain-box__icon {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  background: var(--omni-accent-blue);
  color: #ffffff;
  font-size: 13px;
}

.ws-domain-box__title {
  margin: 0;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--omni-text-primary);
}

.ws-domain-box__count {
  margin-left: auto;
  font-size: 12px;
  color: var(--omni-text-tertiary);
}

@media (max-width: 768px) {
  .ws-card {
    padding: 16px;
  }

  .ws-domain-grid {
    grid-template-columns: 1fr;
  }

  .ws-catalog-filter {
    width: 100%;
  }
}
</style>
