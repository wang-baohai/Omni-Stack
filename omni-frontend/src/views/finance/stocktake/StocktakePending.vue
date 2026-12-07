<script setup lang="ts">
/** 财务按账簿查看盘点待处理余额及来源。 */
import { computed, reactive, ref, watch } from 'vue'
import { listStocktakePending, type StocktakePendingView } from '@/api/finance'
import { usePermissionStore } from '@/stores/permission'
import StocktakeResolutionDialog from './StocktakeResolutionDialog.vue'

const props = defineProps<{ report?: { period: string } }>()
const query = reactive({ ledgerCode: 'LEDGER-PILOT-01', periodCode: '', sourceActionId: '', asOf: false })
const rows = ref<StocktakePendingView[]>([])
const loading = ref(false)
const page = ref(1)
const size = 20
const total = ref(0)
const dialog = ref(false)
const selectedId = ref('')
const selectedRow = computed(() => rows.value.find(row => row.id === selectedId.value))
const permissionStore = usePermissionStore()
const canResolve = computed(() => permissionStore.hasPermission('finance:stocktake:resolve'))
const asOf = computed(() => query.asOf && Boolean(query.periodCode))

async function load() {
  if (!query.ledgerCode.trim()) return
  loading.value = true
  try {
    const response = await listStocktakePending({
      ledgerCode: query.ledgerCode.trim(),
      periodCode: asOf.value ? undefined : query.periodCode || undefined,
      throughPeriod: asOf.value ? query.periodCode : undefined,
      sourceActionId: query.sourceActionId.trim() || undefined,
      page: page.value,
      size,
    })
    rows.value = response.data.data.records
    total.value = response.data.data.total
  } finally {
    loading.value = false
  }
}

function search() {
  if (page.value !== 1) page.value = 1
  else void load()
}

function openResolution(row: StocktakePendingView) {
  selectedId.value = row.id
  dialog.value = true
}

watch(page, load)
watch(() => props.report, report => {
  if (report) {
    query.periodCode = report.period
    query.sourceActionId = ''
    query.asOf = true
  }
  search()
}, { immediate: true })
</script>

<template>
  <el-form inline @submit.prevent="search">
    <el-form-item :label="$t('warehouseStocktake.ledger')">
      <el-input v-model="query.ledgerCode" maxlength="64" />
    </el-form-item>
    <el-form-item :label="$t('warehouseStocktake.period')">
      <el-date-picker v-model="query.periodCode" type="month" value-format="YYYY-MM" />
    </el-form-item>
    <el-form-item :label="$t('warehouseStocktake.action')">
      <el-input v-model="query.sourceActionId" maxlength="128" clearable />
    </el-form-item>
    <el-form-item>
      <el-checkbox v-model="query.asOf" :disabled="!query.periodCode">{{ $t('stocktakeResolution.asOf') }}</el-checkbox>
    </el-form-item>
    <el-form-item>
      <el-button native-type="submit" :loading="loading">{{ $t('common.search') }}</el-button>
    </el-form-item>
  </el-form>
  <el-table v-loading="loading" :data="rows" row-key="id">
    <el-table-column prop="sourceDocumentId" :label="$t('warehouseStocktake.source')" min-width="150" />
    <el-table-column prop="warehouseCode" :label="$t('warehouseStocktake.warehouse')" min-width="130" />
    <el-table-column prop="skuCode" label="SKU" min-width="115" />
    <el-table-column :label="$t('warehouseStocktake.direction')" min-width="100">
      <template #default="{ row }">{{ $t(row.direction === 'GAIN' ? 'warehouseStocktake.gain' : 'warehouseStocktake.loss') }}</template>
    </el-table-column>
    <el-table-column :label="$t('warehouseStocktake.pendingAmount')" min-width="130">
      <template #default="{ row }">{{ row.pendingAmount }} {{ row.currencyCode }}</template>
    </el-table-column>
    <el-table-column prop="pendingAccountCode" :label="$t('warehouseStocktake.pendingAccount')" min-width="110" />
    <el-table-column prop="voucherId" :label="$t('warehouseStocktake.voucher')" min-width="185" />
    <el-table-column prop="resolutionVoucherId" :label="$t('stocktakeResolution.secondVoucher')" min-width="185" />
    <el-table-column prop="ruleVersion" :label="$t('warehouseStocktake.rule')" min-width="180" />
    <el-table-column prop="reason" :label="$t('warehouseStocktake.reason')" min-width="150" show-overflow-tooltip />
    <el-table-column :label="$t('warehouseStocktake.status')" min-width="100">
      <template #default="{ row }">{{ $t(row.status === 'PENDING' ? 'warehouseStocktake.pending' : 'warehouseStocktake.resolved') }}</template>
    </el-table-column>
    <el-table-column :label="$t('stocktakeResolution.title')" min-width="140">
      <template #default="{ row }">
        <el-button v-if="row.resolutionId || (canResolve && !asOf)" link type="primary" @click="openResolution(row)">
          {{ $t('stocktakeResolution.title') }}
        </el-button>
      </template>
    </el-table-column>
  </el-table>
  <el-pagination v-model:current-page="page" :page-size="size" :total="total" layout="prev, pager, next, total" />
  <StocktakeResolutionDialog v-if="selectedRow && dialog" v-model="dialog" :row="selectedRow" :as-of="asOf" @updated="load" />
</template>
