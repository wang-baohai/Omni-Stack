<script setup lang="ts">
/** 人力资源概览页：按当前角色权限聚合员工、考勤、休假与薪酬批次指标，并提供快捷业务入口。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { listAttendance, listEmployees, listLeaves, listPayrollBatches } from '@/api/hr'
import { usePermissionStore } from '@/stores/permission'

const router = useRouter()
const { t } = useI18n()
const permissionStore = usePermissionStore()

const loading = ref(false)
const canManagePayroll = computed(() => permissionStore.hasPermission('hr:payroll:manage'))
const metrics = reactive<{
  employeeCount: number | null
  attendanceCount: number | null
  leaveCount: number | null
  payrollBatchCount: number | null
}>({
  employeeCount: null,
  attendanceCount: null,
  leaveCount: null,
  payrollBatchCount: null,
})

const entries = computed(() => {
  const base: Array<{
    key: string
    titleKey: string
    path: string
    metricKey: keyof typeof metrics
  }> = [
    { key: 'employee', titleKey: 'common.hrEmployee', path: '/admin/hr/employee', metricKey: 'employeeCount' },
    { key: 'attendance', titleKey: 'common.hrAttendance', path: '/admin/hr/attendance', metricKey: 'attendanceCount' },
    { key: 'leave', titleKey: 'common.hrLeave', path: '/admin/hr/leave', metricKey: 'leaveCount' },
  ]
  if (canManagePayroll.value) {
    base.push({
      key: 'payroll',
      titleKey: 'common.hrPayroll',
      path: '/admin/hr/payroll',
      metricKey: 'payrollBatchCount',
    })
  }
  return base
})

/** 按权限并发加载人力资源核心统计。 */
async function loadOverview() {
  loading.value = true
  try {
    const tasks: Array<Promise<void>> = [
      listEmployees().then(async (res) => {
        const list = res.data.data
        metrics.employeeCount = list.length
        if (list.length > 0) {
          const firstId = list[0].id
          await Promise.allSettled([
            listAttendance(firstId).then((aRes) => {
              metrics.attendanceCount = aRes.data.data.length
            }),
            listLeaves(firstId).then((lRes) => {
              metrics.leaveCount = lRes.data.data.length
            }),
          ])
        } else {
          metrics.attendanceCount = 0
          metrics.leaveCount = 0
        }
      }),
    ]
    if (canManagePayroll.value) {
      tasks.push(
        listPayrollBatches().then((res) => {
          metrics.payrollBatchCount = res.data.data.length
        }),
      )
    }
    await Promise.allSettled(tasks)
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
        <h1 class="omni-page-header__title">{{ t('hrPage.management') }}</h1>
        <p class="omni-page-header__desc">{{ t('hrPage.overviewDesc') }}</p>
      </div>
      <el-button @click="loadOverview">{{ t('common.refresh') }}</el-button>
    </header>

    <section class="erp-kpi-grid">
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('hrPage.employeeCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.employeeCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('hrPage.attendanceCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.attendanceCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('hrPage.leaveCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.leaveCount ?? '—' }}</strong>
      </div>
      <div v-if="canManagePayroll" class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('hrPage.payrollBatchCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.payrollBatchCount ?? '—' }}</strong>
      </div>
    </section>

    <section class="omni-bento-card erp-quick-section">
      <div class="erp-section-header">
        <h2>{{ t('hrPage.quickEntries') }}</h2>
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
