<script setup lang="ts">
/** 货站拉货库存池与拉货补运安排页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  deletePullGoodsByBoard,
  deletePullGoodsItem,
  listPullGoodsByUld,
  pageCargoStock,
  pagePullGoods,
  savePullGoods,
  simulatePullFromBooking,
  type CargoStockUldVO,
  type PullGoodsItemVO,
  type PullGoodsUldGroupVO,
} from '@/api/booking-pull-goods'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const activeTab = ref('stock')
const loading = ref(false)
const stocks = ref<CargoStockUldVO[]>([])
const pullItems = ref<PullGoodsItemVO[]>([])
const uldGroups = ref<PullGoodsUldGroupVO[]>([])

const simDialog = ref(false)
const simForm = reactive({
  resId: 1,
  segmentId: 1,
  boardNo: '',
  uldType: 'BULK',
})

const arrangeDialog = ref(false)
const arrangeForm = reactive({
  stockUldId: 0,
  stockAwbId: 0,
  repCarrierCode: 'MU',
  repFlightNo: '587',
  repFlightDate: new Date().toISOString().slice(0, 10),
  repPieces: 1,
  repWeight: '100.000',
})

async function loadAll() {
  loading.value = true
  try {
    const [s, p, g] = await Promise.all([
      pageCargoStock({ pageNum: 1, pageSize: 50 }),
      pagePullGoods({ pageNum: 1, pageSize: 50 }),
      listPullGoodsByUld(),
    ])
    stocks.value = s.data.data.records
    pullItems.value = p.data.data.records
    uldGroups.value = g.data.data
  } finally {
    loading.value = false
  }
}

async function submitSimulatePull() {
  await simulatePullFromBooking({
    resId: simForm.resId,
    segmentId: simForm.segmentId,
    boardNo: simForm.boardNo || undefined,
    uldType: simForm.uldType,
  })
  simDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

function openArrange(row: CargoStockUldVO) {
  const firstAwb = row.awbs[0]
  if (!firstAwb) return
  arrangeForm.stockUldId = row.id
  arrangeForm.stockAwbId = firstAwb.id
  arrangeForm.repPieces = firstAwb.stockPieces
  arrangeForm.repWeight = firstAwb.stockWeight
  arrangeDialog.value = true
}

async function submitArrange() {
  await savePullGoods({
    stockUldId: arrangeForm.stockUldId,
    wholeBoardMode: false,
    items: [
      {
        stockAwbId: arrangeForm.stockAwbId,
        repCarrierCode: arrangeForm.repCarrierCode,
        repFlightNo: arrangeForm.repFlightNo,
        repFlightDate: arrangeForm.repFlightDate,
        repPieces: arrangeForm.repPieces,
        repWeight: arrangeForm.repWeight,
      },
    ],
  })
  arrangeDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function handleDeletePull(row: PullGoodsItemVO) {
  await deletePullGoodsItem(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadAll()
}

async function handleDeleteByBoard(boardNo: string) {
  await deletePullGoodsByBoard(boardNo)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadAll()
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.pullGoodsTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.pullGoodsDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'booking:pull-goods:save'" type="primary" @click="simDialog = true">
          {{ t('cargo.booking.simulatePull') }}
        </el-button>
        <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.booking.tabStock')" name="stock">
          <el-table :data="stocks" stripe border>
            <el-table-column :label="t('cargo.booking.boardNo')" prop="boardNo" width="150" />
            <el-table-column :label="t('cargo.booking.uldType')" prop="uldType" width="100" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="90" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="90" />
            <el-table-column :label="t('cargo.common.weight')" prop="boardWeight" width="115" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="105" />
            <el-table-column :label="t('cargo.common.actions')" width="140">
              <template #default="{ row }">
                <el-button
                  v-permission="'booking:pull-goods:save'"
                  link
                  type="primary"
                  @click="openArrange(row)"
                >
                  {{ t('cargo.booking.arrangePull') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabPullList')" name="pull">
          <el-table :data="pullItems" stripe border>
            <el-table-column :label="t('cargo.booking.boardNo')" prop="boardNo" width="140" />
            <el-table-column :label="t('cargo.common.awbNo')" width="140">
              <template #default="{ row }">{{ row.awbPrefix }}-{{ row.awbNo }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.booking.repFlight')" width="180">
              <template #default="{ row }">
                {{ row.repCarrierCode }}{{ row.repFlightNo }} / {{ row.repFlightDate }}
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.pieces')" prop="repPieces" width="85" />
            <el-table-column :label="t('cargo.common.weight')" prop="repWeight" width="110" />
            <el-table-column :label="t('cargo.booking.pullFee')" prop="fee" width="115" />
            <el-table-column :label="t('cargo.common.actions')" width="110">
              <template #default="{ row }">
                <el-button
                  v-permission="'booking:pull-goods:delete'"
                  link
                  type="danger"
                  @click="handleDeletePull(row)"
                >
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabUldGrouped')" name="grouped">
          <el-table :data="uldGroups" stripe border>
            <el-table-column :label="t('cargo.booking.boardNo')" prop="boardNo" width="150" />
            <el-table-column :label="t('cargo.booking.uldType')" prop="uldType" width="100" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="90" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="90" />
            <el-table-column :label="t('cargo.common.pieces')" width="110">
              <template #default="{ row }">{{ row.items.length }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.actions')" width="140">
              <template #default="{ row }">
                <el-button
                  v-permission="'booking:pull-goods:delete'"
                  link
                  type="danger"
                  @click="handleDeleteByBoard(row.boardNo)"
                >
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="simDialog" :title="t('cargo.booking.simulatePull')" width="440px">
      <el-form :model="simForm" label-width="110px">
        <el-form-item label="Res ID"><el-input-number v-model="simForm.resId" :min="1" /></el-form-item>
        <el-form-item label="Segment ID"><el-input-number v-model="simForm.segmentId" :min="1" /></el-form-item>
        <el-form-item :label="t('cargo.booking.boardNo')"><el-input v-model="simForm.boardNo" /></el-form-item>
        <el-form-item :label="t('cargo.booking.uldType')"><el-input v-model="simForm.uldType" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="simDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitSimulatePull">{{ t('cargo.common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="arrangeDialog" :title="t('cargo.booking.arrangePull')" width="440px">
      <el-form :model="arrangeForm" label-width="110px">
        <el-form-item :label="t('cargo.common.carrier')"><el-input v-model="arrangeForm.repCarrierCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')"><el-input v-model="arrangeForm.repFlightNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="arrangeForm.repFlightDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.pieces')"><el-input-number v-model="arrangeForm.repPieces" :min="1" /></el-form-item>
        <el-form-item :label="t('cargo.common.weight')"><el-input v-model="arrangeForm.repWeight" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="arrangeDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitArrange">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-actions {
  display: flex;
  gap: 8px;
}
</style>
