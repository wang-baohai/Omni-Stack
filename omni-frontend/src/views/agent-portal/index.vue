<script setup lang="ts">
/** 独立航空货运代理人门户：权威身份展示、我的订舱、实时运价试算与站内通知。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  getAgentPortalProfile,
  markPortalNotificationRead,
  pagePortalNotifications,
  pagePortalReservations,
  simulatePortalRate,
  type AgentPortalProfileVO,
  type PortalNotificationVO,
} from '@/api/booking-portal'
import type { ReservationVO } from '@/api/booking-reservation'
import type { RateCalcResultVO } from '@/api/pricing'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const activeTab = ref('bookings')
const loading = ref(false)
const profile = ref<AgentPortalProfileVO | null>(null)
const bookings = ref<ReservationVO[]>([])
const notifications = ref<PortalNotificationVO[]>([])

const rateForm = reactive({
  origin: 'PVG',
  dest: 'LAX',
  di: 'I',
  flightDate: new Date().toISOString().slice(0, 10),
  grossWeight: '150.000',
  volume: '0.900',
})
const rateResult = ref<RateCalcResultVO | null>(null)

async function loadAll() {
  loading.value = true
  try {
    const [p, b, n] = await Promise.all([
      getAgentPortalProfile(),
      pagePortalReservations({ pageNum: 1, pageSize: 30 }),
      pagePortalNotifications({ pageNum: 1, pageSize: 30 }),
    ])
    profile.value = p.data.data
    bookings.value = b.data.data.records
    notifications.value = n.data.data.records
  } finally {
    loading.value = false
  }
}

async function handleMarkRead(row: PortalNotificationVO) {
  await markPortalNotificationRead(row.id)
  row.read = true
  ElMessage.success(t('cargo.common.operationSuccess'))
}

async function runRateSim() {
  const res = await simulatePortalRate({ ...rateForm })
  rateResult.value = res.data.data
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="agent-portal-shell">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.portalTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.portalDesc') }}</p>
      </div>
      <el-tag v-if="profile" type="success" effect="light">
        {{ t('cargo.booking.agentProfile') }}: {{ profile.agentCode }} ({{ profile.accAgentCode }})
      </el-tag>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.booking.tabMyBookings')" name="bookings">
          <el-table :data="bookings" stripe border>
            <el-table-column :label="t('cargo.booking.reservationNo')" prop="reservationNo" width="150" />
            <el-table-column :label="t('cargo.common.awbNo')" width="140">
              <template #default="{ row }">
                {{ row.awbNo ? `${row.awbPrefix}-${row.awbNo}` : row.awbType }}
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.origin')" prop="origin" width="85" />
            <el-table-column :label="t('cargo.common.dest')" prop="dest" width="85" />
            <el-table-column :label="t('cargo.common.pieces')" prop="pieces" width="85" />
            <el-table-column :label="t('cargo.common.weight')" prop="weight" width="110" />
            <el-table-column :label="t('cargo.pricing.totalCharge')" prop="fee" width="120" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabNotifications')" name="notifications">
          <el-table :data="notifications" stripe border>
            <el-table-column :label="t('cargo.common.remark')" prop="title" width="200" />
            <el-table-column :label="t('cargo.common.cargoDesc')" prop="content" min-width="260" />
            <el-table-column :label="t('cargo.common.status')" width="100">
              <template #default="{ row }">
                <el-tag :type="row.read ? 'info' : 'warning'" size="small">
                  {{ row.read ? t('cargo.booking.read') : t('cargo.booking.unread') }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.actions')" width="120">
              <template #default="{ row }">
                <el-button v-if="!row.read" link type="primary" @click="handleMarkRead(row)">
                  {{ t('cargo.booking.markRead') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabRateSim')" name="rate">
          <el-form :inline="true" :model="rateForm" class="cargo-filter-bar">
            <el-form-item :label="t('cargo.common.origin')"><el-input v-model="rateForm.origin" style="width: 85px" /></el-form-item>
            <el-form-item :label="t('cargo.common.dest')"><el-input v-model="rateForm.dest" style="width: 85px" /></el-form-item>
            <el-form-item :label="t('cargo.common.flightDate')">
              <el-date-picker v-model="rateForm.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 145px" />
            </el-form-item>
            <el-form-item :label="t('cargo.common.weight')"><el-input v-model="rateForm.grossWeight" style="width: 110px" /></el-form-item>
            <el-form-item :label="t('cargo.common.volume')"><el-input v-model="rateForm.volume" style="width: 100px" /></el-form-item>
            <el-form-item>
              <el-button type="primary" @click="runRateSim">{{ t('cargo.pricing.runCalc') }}</el-button>
            </el-form-item>
          </el-form>

          <template v-if="rateResult">
            <el-descriptions :column="3" border>
              <el-descriptions-item :label="t('cargo.pricing.calcMatchedType')">
                <el-tag size="small" type="primary">{{ rateResult.matchedRateType || rateResult.tariffCode || '-' }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.billableWeight')">
                {{ rateResult.billableWeight }} kg
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.unitPrice')">
                {{ rateResult.unitPrice }} {{ rateResult.currencyCode }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.calcFreight')">
                {{ rateResult.freightCharge ?? rateResult.totalCharge }} {{ rateResult.currencyCode }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.calcExtraTotal')">
                {{ rateResult.extraTotal ?? '0.00' }} {{ rateResult.currencyCode }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.calcCommission')">
                {{ rateResult.commissionAmount ?? '0.00' }} {{ rateResult.currencyCode }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.totalCharge')">
                <strong>{{ rateResult.totalCharge }} {{ rateResult.currencyCode }}</strong>
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.calcTraceId')" :span="2">
                <code>{{ rateResult.calcTraceId || '-' }}</code>
              </el-descriptions-item>
            </el-descriptions>

            <el-table
              v-if="rateResult.extraCharges && rateResult.extraCharges.length > 0"
              :data="rateResult.extraCharges"
              border
              size="small"
              style="margin-top: 12px"
            >
              <el-table-column prop="extraCode" :label="t('cargo.pricing.specExtraCode')" width="110" />
              <el-table-column prop="extraName" :label="t('cargo.common.remark')" min-width="160" />
              <el-table-column prop="chargeUnit" :label="t('cargo.pricing.specChargeUnit')" width="100" align="center" />
              <el-table-column prop="unitPrice" :label="t('cargo.pricing.unitPrice')" width="110" align="right" />
              <el-table-column prop="amount" :label="t('cargo.pricing.totalCharge')" width="120" align="right" />
              <el-table-column prop="source" :label="t('cargo.pricing.sourceType')" width="110" align="center" />
            </el-table>
          </template>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<style scoped>
.agent-portal-shell {
  max-width: 1200px;
  margin: 0 auto;
  padding: 24px 20px;
  display: grid;
  gap: 16px;
}
.cargo-filter-bar {
  margin-bottom: 12px;
}
</style>
