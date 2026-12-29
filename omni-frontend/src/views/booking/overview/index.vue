<script setup lang="ts">
/** 舱位与订舱概览驾驶舱页：展示实时订舱量、SS 确认率、待批复航段、在审变更与 CBA 发布指标。 */
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { getBookingOverview, type BookingOverviewVO } from '@/api/booking-overview'

const router = useRouter()
const { t } = useI18n()

const loading = ref(false)
const overview = ref<BookingOverviewVO>({
  totalReservations: 0,
  todayReservations: 0,
  ssSegments: 0,
  nnSegments: 0,
  uuSegments: 0,
  ssRatePct: '0.00',
  pendingChanges: 0,
  publishedCbaCount: 0,
  inStockPullCount: 0,
})

const entries = [
  { key: 'reservation', titleKey: 'common.bookingReservation', path: '/admin/booking/reservation' },
  { key: 'approve', titleKey: 'common.bookingApprove', path: '/admin/booking/approve' },
  { key: 'allocate', titleKey: 'common.bookingAllocate', path: '/admin/booking/allocate' },
  { key: 'change', titleKey: 'common.bookingChange', path: '/admin/booking/change' },
  { key: 'spacePreset', titleKey: 'common.bookingSpacePreset', path: '/admin/booking/space-preset' },
  { key: 'approveRule', titleKey: 'common.bookingApproveRule', path: '/admin/booking/approve-rule' },
  { key: 'cba', titleKey: 'common.bookingCba', path: '/admin/booking/cba' },
  { key: 'pullGoods', titleKey: 'common.bookingPullGoods', path: '/admin/booking/pull-goods' },
  { key: 'uldTransfer', titleKey: 'common.bookingUldTransfer', path: '/admin/booking/uld-transfer' },
  { key: 'availability', titleKey: 'common.bookingAvailability', path: '/admin/booking/availability' },
  { key: 'exceedGoods', titleKey: 'common.bookingExceedGoods', path: '/admin/booking/exceed-goods' },
  { key: 'truck', titleKey: 'common.bookingTruck', path: '/admin/booking/truck' },
  { key: 'marketingAuth', titleKey: 'common.bookingMarketingAuth', path: '/admin/booking/marketing-auth' },
]

async function loadData() {
  loading.value = true
  try {
    const res = await getBookingOverview()
    overview.value = res.data.data
  } finally {
    loading.value = false
  }
}

function go(path: string) {
  void router.push(path)
}

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.overviewTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.overviewDesc') }}</p>
      </div>
      <el-button @click="loadData">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <section class="cargo-kpi-grid">
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.booking.totalReservations') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.totalReservations }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.booking.todayReservations') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.todayReservations }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.booking.ssRate') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.ssRatePct }}%</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.booking.nnSegments') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.nnSegments }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.booking.pendingChanges') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.pendingChanges }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.booking.publishedCba') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.publishedCbaCount }}</strong>
      </div>
    </section>

    <section class="omni-bento-card cargo-section">
      <h2 class="cargo-section-title">{{ t('cargo.common.quickEntries') }}</h2>
      <div class="cargo-quick-grid">
        <button
          v-for="item in entries"
          :key="item.key"
          type="button"
          class="omni-bento-tile cargo-quick-tile"
          @click="go(item.path)"
        >
          <span>{{ t(item.titleKey) }}</span>
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
  gap: 14px;
}
.cargo-kpi-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px 18px;
}
.cargo-kpi-label {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.cargo-kpi-value {
  font-size: 26px;
  line-height: 1.2;
}
.cargo-section {
  padding: 16px 18px;
}
.cargo-section-title {
  margin: 0 0 12px;
  font-size: 15px;
}
.cargo-quick-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px;
}
.cargo-quick-tile {
  padding: 14px 16px;
  text-align: left;
  cursor: pointer;
}
</style>
