<script setup lang="ts">
/**
 * @module views/workspace/index
 * 个人工作台云控制台 Bento 驾驶舱：
 * - 顶部吸顶二级视角条（概览 / 应用目录 / 待办审批 / 个人任务），解决超长单页拥挤问题；
 * - 概览态采用 68%/32% 非对称 Bento 栅格：左栏承载「最近访问」紧凑横排与「按业务域分组的应用目录」（含分段切换与域筛选胶囊），
 *   右信息轨承载「账户身份」「待办快捷入口」「任务与流程统计运营卡」「我的收藏」；
 * - 所有导航条目、应用分组、收藏与最近访问均源自统一导航派生结果与共享 Store，失权项自动求交剔除，绝不合成假入口或假统计；
 * - 审批与个人任务沿用既有视图与权限守卫，兼容 `/workspace/approvals`、`/workspace/jobs` 与 `#approvals`、`#my-tasks` 锚点定位。
 */
import { computed, defineAsyncComponent, nextTick, onMounted, ref, watch, type Component } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { usePermissionStore } from '@/stores/permission'
import { useUserStore } from '@/stores/user'
import { useWorkspaceStore } from '@/stores/workspace'
import { useWorkspaceSignalsStore } from '@/stores/workspaceSignals'
import { useApplicationNavigation } from '@/composables/useApplicationNavigation'
import { getRolesFromToken } from '@/utils/jwt'
import { emitWorkspaceClick } from '@/utils/workspace-telemetry'
import WorkspaceSubNav, { type WorkspaceViewTab } from '@/components/workspace/WorkspaceSubNav.vue'
import WorkspaceAppCatalog from '@/components/workspace/WorkspaceAppCatalog.vue'
import WorkspaceEntryList from '@/components/workspace/WorkspaceEntryList.vue'
import WorkspaceSignalCard from '@/components/workspace/WorkspaceSignalCard.vue'
import WorkspaceStatsCard from '@/components/workspace/WorkspaceStatsCard.vue'
import WorkspaceJobs from '@/views/workspace/jobs/index.vue'
import type { NavigationEntry } from '@/utils/application-navigation'

const { t, te } = useI18n()
const router = useRouter()
const route = useRoute()
const permissionStore = usePermissionStore()
const userStore = useUserStore()
const workspaceStore = useWorkspaceStore()
const workspaceSignalsStore = useWorkspaceSignalsStore()
const { menuLoadState } = storeToRefs(permissionStore)

/** 当前工作台视角：默认总览；切入应用目录、审批或任务时主内容全宽展示。 */
const activeView = ref<WorkspaceViewTab>('overview')

/** 已首次激活过的视角集合：审批与个人任务面板首次切换时才挂载，避免首屏并发拉取重表格。 */
const mountedTabs = ref<Set<WorkspaceViewTab>>(new Set(['overview']))

function markTabMounted(tab: WorkspaceViewTab): void {
  if (mountedTabs.value.has(tab)) return
  mountedTabs.value = new Set([...mountedTabs.value, tab])
}

/** 可选审批视图只在当前生成物包含该模块时解析，避免核心预设留下缺失导入。 */
const approvalModules = import.meta.glob('/src/views/workspace/approvals/index.vue')
const approvalLoader = approvalModules['/src/views/workspace/approvals/index.vue']
const WorkspaceApprovals = approvalLoader
  ? defineAsyncComponent(approvalLoader as () => Promise<{ default: Component }>)
  : null

/** 同时检查实际模块和当前权限，失权时卸载审批面板。 */
const showWorkflow = computed(() =>
  WorkspaceApprovals !== null && permissionStore.permissions.some((code) => code === 'workflow' || code.startsWith('workflow:')),
)

const { modules, pages, pagesOfApp } = useApplicationNavigation()

/** 标题解析与侧栏、抽屉一致：有 i18n 键取译文，缺键回退后端名称，不编造标题。 */
function titleOf(titleKey: string | null, fallback: string): string {
  return titleKey !== null && te(titleKey) ? t(titleKey) : fallback
}

/** 账户身份只取当前登录状态；未登录时角色为空数组，不用空令牌解出假角色。 */
const account = computed(() => ({
  name: userStore.username,
  roles: userStore.token === '' ? [] : getRolesFromToken(userStore.token),
}))

/** 头像文字只取用户名首字符大写，不引入外部图片，也不伪造昵称。 */
const accountInitial = computed(() => account.value.name.slice(0, 1).toUpperCase())

/** 加载与失败态沿用同一份菜单加载状态，不把失败粉饰成空集合。 */
const isLoading = computed(() => menuLoadState.value === 'idle' || menuLoadState.value === 'loading')
const isFailed = computed(() => menuLoadState.value === 'failed')

/**
 * 模块入口 href：与抽屉同源方案，只由路由表解析派生；
 * matched 为空表示该目标当前不可解析，返回 null 交由列表渲染为禁用项，绝不合成新标签死链。
 */
function moduleEntryHref(routePath: string | null): string | null {
  if (routePath === null) return null
  const resolved = router.resolve(routePath)
  return resolved.matched.length > 0 ? resolved.href : null
}

/** 应用目录条目：模块集合与抽屉共用，计数取同一份叶子派生结果，不另发请求。 */
const appEntries = computed(() =>
  modules.value.map((app) => ({
    id: String(app.id),
    permissionCode: app.permissionCode,
    title: titleOf(app.titleKey, app.fallbackTitle),
    icon: app.icon,
    meta: t('common.appMenuCount', { count: pagesOfApp(app.id).length }),
    href: moduleEntryHref(app.routePath),
    routePath: app.routePath,
  })),
)

/** 失败后只重试菜单本身，不重载整页或改写其他状态。 */
function retryMenus(): void {
  void permissionStore.retryLoadMenus().catch(() => undefined)
}

/** 可见导航索引：模块与叶子按稳定 ID 建表，收藏与最近访问的标题、目标和可见性只从这张表取。 */
const visibleEntries = computed(() => {
  const map = new Map<string, NavigationEntry>()
  for (const entry of [...modules.value, ...pages.value]) map.set(String(entry.id), entry)
  return map
})

/** 记录 ID → 概览条目：标题与归属每次重新解析，目标仍由路由表派生，不缓存也不合成。 */
function entryOf(entry: NavigationEntry): {
  id: string
  title: string
  icon: string | null
  meta: string
  href: string | null
  routePath: string | null
  permissionCode: string
} {
  const app = modules.value.find((module) => module.id === entry.appId)
  return {
    id: String(entry.id),
    title: titleOf(entry.titleKey, entry.fallbackTitle),
    icon: entry.icon,
    meta: app === undefined ? entry.appCode : titleOf(app.titleKey, app.fallbackTitle),
    href: moduleEntryHref(entry.routePath),
    routePath: entry.routePath,
    permissionCode: app?.permissionCode ?? entry.appCode,
  }
}

/** 收藏条目：按记录的稳定顺序与当前可见集合求交，失权或跨账号 ID 自然不再出现。 */
function entriesOf(ids: string[]): ReturnType<typeof entryOf>[] {
  return ids
    .map((id) => visibleEntries.value.get(id))
    .filter((entry): entry is NavigationEntry => entry !== undefined)
    .map((entry) => entryOf(entry))
}

const favoriteEntries = computed(() => entriesOf(workspaceStore.favoriteIds))
const recentEntries = computed(() => entriesOf(workspaceStore.recentIds))

/** 最近访问点击埋点：仅上报最近访问来源面与权限根编码，零阻塞、零 PII。 */
function handleRecentClick(item: { permissionCode?: string; meta?: string }): void {
  const identity = workspaceSignalsStore.currentIdentity
  if (identity === null) return
  emitWorkspaceClick({
    surface: 'recent_entry',
    moduleCode: item.permissionCode ?? item.meta ?? '',
    bucket: workspaceSignalsStore.experimentBucket,
    tenantId: identity.tenantId,
    userId: identity.userId,
  })
}

/** 收藏写入只接受当前可见集合里的 ID：收藏永远给不出访问权限，也存不进不可见的目标。 */
function toggleFavorite(id: string): void {
  if (!visibleEntries.value.has(id)) return
  workspaceStore.toggleFavorite(id)
}

/** 子面板写操作成功后只刷新对应真实统计；并发由 Store 合并，不重载整个工作台。 */
function refreshStats(cardId: 'jobs' | 'workflow'): void {
  void workspaceStore.loadCard(cardId)
}

/** 顶部刷新按钮同时刷新已授权系统统计卡与业务信号卡。 */
function refreshAllStats(): void {
  refreshStats('jobs')
  if (showWorkflow.value) refreshStats('workflow')
  workspaceSignalsStore.refreshVisible()
}

/** 切换工作台视角并登记首次挂载状态。 */
function handleViewChange(tab: WorkspaceViewTab): void {
  markTabMounted(tab)
  activeView.value = tab
}

/** 兼容旧地址和同页锚点，自动切至对应视角并定位已登记面板。 */
async function scrollToPanel(): Promise<void> {
  if (route.hash === '#approvals' && showWorkflow.value) {
    markTabMounted('approvals')
    activeView.value = 'approvals'
    await nextTick()
    document.getElementById('approvals')?.scrollIntoView({ block: 'start' })
    return
  }
  if (route.hash === '#my-tasks') {
    markTabMounted('jobs')
    activeView.value = 'jobs'
    await nextTick()
    document.getElementById('my-tasks')?.scrollIntoView({ block: 'start' })
  }
}
watch(() => route.hash, scrollToPanel, { flush: 'post' })

/** 若当前视角为审批但权限被撤销，自动回落至总览。 */
watch(showWorkflow, (allowed) => {
  if (!allowed && activeView.value === 'approvals') activeView.value = 'overview'
})

/** 挂载时载入当前身份偏好并定位实际面板；身份变化由 Store 负责。 */
onMounted(() => workspaceStore.loadPreferences())
onMounted(scrollToPanel)
</script>

<template>
  <div class="ws-shell">
    <!-- 吸顶二级视角切换条 -->
    <WorkspaceSubNav
      :active-view="activeView"
      :show-workflow="showWorkflow"
      @change="handleViewChange"
      @refresh="refreshAllStats"
    />

    <div
      class="ws-overview"
      :class="{ 'ws-overview--focused': activeView === 'apps' || activeView === 'approvals' || activeView === 'jobs' }"
    >
      <div class="ws-main">
        <!-- 总览主栏：行动与状态中枢（不依赖菜单加载态），先展示待办与实时运营状态卡。 -->
        <div v-show="activeView === 'overview'" class="ws-overview-hub">
          <!-- 快捷待办行动区：点击直达全宽审批/任务执行面板，保留 #approvals/#my-tasks 锚点兼容。 -->
          <section class="ws-card ws-card--todo" aria-labelledby="ws-overview-todo">
            <header class="ws-card__head">
              <span class="ws-card__chip"><el-icon><Tickets /></el-icon></span>
              <h2 id="ws-overview-todo" class="ws-card__title">{{ t('workspace.overview.actionHub') }}</h2>
            </header>
            <div class="ws-inset">
              <ul class="ws-todo ws-todo--grid">
                <li v-if="showWorkflow">
                  <a class="ws-todo__tile" href="#approvals" @click.prevent="handleViewChange('approvals')">
                    <span class="ws-todo__left">
                      <el-icon><DocumentChecked /></el-icon>
                      <span>{{ t('workflow.todo') }}</span>
                    </span>
                    <span class="ws-todo__action">{{ t('workspace.catalog.openPanel') }}</span>
                  </a>
                </li>
                <li>
                  <a class="ws-todo__tile" href="#my-tasks" @click.prevent="handleViewChange('jobs')">
                    <span class="ws-todo__left">
                      <el-icon><Timer /></el-icon>
                      <span>{{ t('workspace.myJobs') }}</span>
                    </span>
                    <span class="ws-todo__action">{{ t('workspace.catalog.openPanel') }}</span>
                  </a>
                </li>
              </ul>
            </div>
          </section>

          <!-- 系统状态运营卡：各自独立加载、独立失败重试，不受菜单加载态阻塞。 -->
          <div class="ws-stats-grid">
            <WorkspaceStatsCard card-id="jobs" title-key="workspace.stats.jobsTitle" />
            <template v-if="showWorkflow">
              <WorkspaceStatsCard card-id="workflow" title-key="workspace.stats.workflowTitle" />
            </template>
          </div>

          <!-- 业务信号卡区：严格按权限、部署模块与同期 A/B 分桶渲染，无可见卡时不占空框。 -->
          <div v-if="workspaceSignalsStore.visibleDefinitions.length > 0" class="ws-signals-grid">
            <WorkspaceSignalCard
              v-for="def in workspaceSignalsStore.visibleDefinitions"
              :key="def.id"
              :definition="def"
            />
          </div>
        </div>

        <!-- 独立全宽应用目录：仅在 apps 视角按需挂载，不再在 overview 平铺。 -->
        <WorkspaceAppCatalog
          v-if="activeView === 'apps'"
          :entries="appEntries"
          :is-loading="isLoading"
          :is-failed="isFailed"
          :favorite-ids="workspaceStore.favoriteIds"
          @retry="retryMenus"
          @toggle-favorite="toggleFavorite"
        />

        <!-- 审批与个人任务全宽操作面板：首次激活才挂载，切换后保留筛选与分页态。 -->
        <section
          v-if="showWorkflow && mountedTabs.has('approvals')"
          v-show="activeView === 'approvals'"
          id="approvals"
          class="ws-card ws-card--panel"
          aria-labelledby="ws-approvals-title"
        >
          <header class="ws-card__head">
            <span class="ws-card__chip"><el-icon><DocumentChecked /></el-icon></span>
            <h2 id="ws-approvals-title" class="ws-card__title">{{ t('workflow.todo') }}</h2>
          </header>
          <component :is="WorkspaceApprovals" embedded @changed="refreshStats('workflow')" />
        </section>

        <section
          v-if="mountedTabs.has('jobs')"
          v-show="activeView === 'jobs'"
          id="my-tasks"
          class="ws-card ws-card--panel"
          :aria-label="t('workspace.myJobs')"
        >
          <WorkspaceJobs embedded @changed="refreshStats('jobs')" />
        </section>
      </div>

      <!-- 右侧信息轨：仅在总览视角展示身份、最近访问 Top 6 与收藏夹。 -->
      <aside v-show="activeView === 'overview'" class="ws-side">
        <!-- 账户卡：只读当前身份与 JWT 角色，不依赖菜单加载态。 -->
        <section class="ws-card ws-card--account" aria-labelledby="ws-overview-account">
          <header class="ws-card__head ws-card__head--compact">
            <span class="ws-card__chip"><el-icon><User /></el-icon></span>
            <h2 id="ws-overview-account" class="ws-card__title">{{ t('workspace.overview.account') }}</h2>
          </header>
          <div class="ws-account">
            <el-avatar :size="46" class="ws-account__avatar">{{ accountInitial }}</el-avatar>
            <div class="ws-account__meta">
              <p class="ws-account__name">{{ account.name }}</p>
              <div v-if="account.roles.length > 0" class="ws-account__roles">
                <el-tag
                  v-for="role in account.roles"
                  :key="role"
                  type="primary"
                  size="small"
                  effect="light"
                >
                  {{ role }}
                </el-tag>
              </div>
            </div>
          </div>
        </section>

        <!-- 最近访问 Top 6：头部提供直达全部应用目录入口。 -->
        <section class="ws-card ws-card--recent" aria-labelledby="ws-overview-recent">
          <header class="ws-card__head ws-card__head--between">
            <div class="ws-card__head-left">
              <span class="ws-card__chip"><el-icon><Timer /></el-icon></span>
              <h2 id="ws-overview-recent" class="ws-card__title">{{ t('workspace.overview.recent') }}</h2>
            </div>
            <el-button text type="primary" size="small" @click="handleViewChange('apps')">
              {{ t('workspace.overview.viewAllApps') }}
            </el-button>
          </header>
          <div class="ws-inset">
            <p v-if="isLoading" class="ws-card__status" role="status">{{ t('common.loading') }}</p>
            <p v-else-if="isFailed" class="ws-card__status" role="alert">{{ t('request.menuLoadFailed') }}</p>
            <WorkspaceEntryList
              v-else
              variant="list"
              :items="recentEntries"
              :max-items="6"
              :on-entry-click="handleRecentClick"
              :empty-text="t('workspace.overview.noRecent')"
              :new-tab-title="t('common.openInNewTab')"
              :favorite-ids="workspaceStore.favoriteIds"
              :favorite-title="t('common.favorite')"
              :unfavorite-title="t('common.unfavorite')"
              @toggle-favorite="toggleFavorite"
            />
          </div>
        </section>

        <!-- 收藏：与可见集合求交后的真实条目。 -->
        <section class="ws-card ws-card--favorites" aria-labelledby="ws-overview-favorites">
          <header class="ws-card__head">
            <span class="ws-card__chip"><el-icon><Star /></el-icon></span>
            <h2 id="ws-overview-favorites" class="ws-card__title">{{ t('workspace.overview.favorites') }}</h2>
          </header>
          <div class="ws-inset">
            <p v-if="isLoading" class="ws-card__status" role="status">{{ t('common.loading') }}</p>
            <p v-else-if="isFailed" class="ws-card__status" role="alert">{{ t('request.menuLoadFailed') }}</p>
            <WorkspaceEntryList
              v-else
              variant="list"
              :items="favoriteEntries"
              :empty-text="t('workspace.overview.noFavorites')"
              :new-tab-title="t('common.openInNewTab')"
              :favorite-ids="workspaceStore.favoriteIds"
              :favorite-title="t('common.favorite')"
              :unfavorite-title="t('common.unfavorite')"
              @toggle-favorite="toggleFavorite"
            />
          </div>
        </section>
      </aside>
    </div>
  </div>
</template>

<style scoped lang="scss">
/*
 * 云控制台非对称 Bento 驾驶舱：左主栏 + 340px 右信息轨，
 * 借鉴阿里云控制台三层无噪面域（L0 冰蓝画布 / L1 纯白主卡 / L2 冷灰分组盒 / L3 精致白瓦片），
 * 窄屏自动收为单列；min-width:0 与 anywhere 折行防止长用户名/权限码撑出横向滚动。
 */
.ws-shell {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.ws-overview {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: 18px;
  align-items: start;
  max-width: 1600px;
  width: 100%;
  margin: 0 auto;
  padding: 20px 24px 36px;
  animation: omni-fade-in-up 0.28s var(--omni-ease-smooth) both;
}

.ws-overview--focused {
  grid-template-columns: minmax(0, 1fr);
}

.ws-main,
.ws-side {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.ws-overview-hub {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.ws-stats-grid,
.ws-signals-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 16px;
  min-width: 0;
}

.ws-todo--grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 10px;
}

/* L1 纯白大圆角主卡片：柔和细描边 + 轻弥散阴影。 */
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

.ws-card__head--compact {
  margin-bottom: 12px;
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

/* L2 内嵌浅冷灰分组容器 */
.ws-inset {
  padding: 10px;
  border-radius: var(--omni-radius-panel);
  background: var(--omni-bg-subtle);
}

/* 全宽操作面板：内嵌表格不溢出，锚点预留双顶栏高度。 */
.ws-card--panel {
  scroll-margin-top: 112px;
  :deep(.el-table), :deep(.el-tabs), :deep(.jobs-page) { min-width: 0; max-width: 100%; }
  :deep(.pagination) { overflow-x: auto; justify-content: flex-start; }
}

/* 右信息轨账户卡 */
.ws-account {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
  padding: 12px;
  border-radius: var(--omni-radius-panel);
  background: var(--omni-bg-subtle);
}

.ws-account__avatar {
  flex: none;
  background: var(--omni-gradient-primary);
  font-size: 19px;
  font-weight: 600;
}

.ws-account__meta {
  min-width: 0;
}

.ws-account__name {
  margin: 0 0 6px;
  font-size: 15.5px;
  font-weight: 600;
  color: var(--omni-text-primary);
  overflow-wrap: anywhere;
}

.ws-account__roles {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

/* 待办快捷行 */
.ws-todo {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.ws-todo__tile {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 42px;
  padding: 8px 12px;
  border: 1px solid var(--omni-border-subtle);
  border-radius: var(--omni-radius-md);
  background: var(--omni-bg-tile);
  color: var(--omni-text-primary);
  font-size: 13px;
  font-weight: 500;
  text-decoration: none;
  transition: border-color var(--omni-duration-fast), color var(--omni-duration-fast);

  &:hover {
    border-color: var(--omni-border-glow);
    color: var(--omni-accent-blue);
  }
}

.ws-todo__left {
  display: inline-flex;
  align-items: center;
  gap: 8px;

  .el-icon {
    color: var(--omni-accent-blue);
    font-size: 15px;
  }
}

.ws-todo__action {
  font-size: 12px;
  color: var(--omni-accent-blue);
}

@media (max-width: 1024px) {
  .ws-overview {
    grid-template-columns: 1fr;
    padding: 16px;
  }

  .ws-main,
  .ws-side {
    grid-column: 1;
  }
}

@media (max-width: 768px) {
  .ws-overview {
    grid-template-columns: 1fr;
    padding: 12px;
  }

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
