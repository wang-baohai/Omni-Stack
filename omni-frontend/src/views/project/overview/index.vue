<script setup lang="ts">
/** 项目管理概览页：聚合项目、任务与工时规模指标，并提供快捷业务入口。 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { listProjects, listTasks, listTimesheets } from '@/api/project'

const router = useRouter()
const { t } = useI18n()

const loading = ref(false)
const metrics = reactive<{
  projectCount: number | null
  taskCount: number | null
  timesheetCount: number | null
}>({
  projectCount: null,
  taskCount: null,
  timesheetCount: null,
})

const entries = [
  { key: 'list', titleKey: 'common.projectList', path: '/admin/project/list', metricKey: 'projectCount' as const },
  { key: 'timesheet', titleKey: 'common.projectTimesheet', path: '/admin/project/timesheet', metricKey: 'timesheetCount' as const },
  { key: 'profit', titleKey: 'common.projectProfit', path: '/admin/project/profit', metricKey: 'projectCount' as const },
]

/** 加载项目概览指标。 */
async function loadOverview() {
  loading.value = true
  try {
    const projectRes = await listProjects()
    const projects = projectRes.data.data
    metrics.projectCount = projects.length
    if (projects.length > 0) {
      const firstId = projects[0].id
      await Promise.allSettled([
        listTasks(firstId).then((res) => {
          metrics.taskCount = res.data.data.length
        }),
        listTimesheets(firstId).then((res) => {
          metrics.timesheetCount = res.data.data.length
        }),
      ])
    } else {
      metrics.taskCount = 0
      metrics.timesheetCount = 0
    }
  } finally {
    loading.value = false
  }
}

function navigateTo(path: string) {
  void router.push(path)
}

onMounted(() => {
  void loadOverview()
})
</script>

<template>
  <div v-loading="loading" class="erp-overview-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('projectPage.management') }}</h1>
        <p class="omni-page-header__desc">{{ t('projectPage.overviewDesc') }}</p>
      </div>
      <el-button @click="loadOverview">{{ t('common.refresh') }}</el-button>
    </header>

    <section class="erp-kpi-grid">
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('projectPage.projectCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.projectCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('projectPage.taskCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.taskCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('projectPage.timesheetCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.timesheetCount ?? '—' }}</strong>
      </div>
    </section>

    <section class="omni-bento-card erp-quick-section">
      <div class="erp-section-header">
        <h2>{{ t('projectPage.quickEntries') }}</h2>
      </div>
      <div class="erp-quick-grid">
        <button
          v-for="entry in entries"
          :key="entry.key"
          type="button"
          class="omni-bento-tile erp-quick-tile"
          @click="navigateTo(entry.path)"
        >
          <span class="erp-quick-tile__title">{{ t(entry.titleKey) }}</span>
          <span class="erp-quick-tile__metric omni-num">{{ metrics[entry.metricKey] ?? '—' }}</span>
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.erp-overview-page {
  display: grid;
  gap: 16px;
}

.erp-kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 14px;
}

.erp-kpi-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px 18px;
}

.erp-kpi-card__label {
  color: var(--omni-text-secondary);
  font-size: 13px;
}

.erp-kpi-card__value {
  color: var(--omni-text-primary);
  font-size: 26px;
  font-weight: 600;
  line-height: 1.2;
}

.erp-quick-section {
  padding: 18px;
}

.erp-section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;

  h2 {
    margin: 0;
    font-size: 15px;
    font-weight: 600;
    color: var(--omni-text-primary);
  }
}

.erp-quick-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 12px;
}

.erp-quick-tile {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 14px 16px;
  text-align: left;
  cursor: pointer;
}

.erp-quick-tile__title {
  color: var(--omni-text-primary);
  font-size: 14px;
  font-weight: 500;
}

.erp-quick-tile__metric {
  color: var(--omni-brand-primary);
  font-size: 16px;
  font-weight: 600;
}
</style>
