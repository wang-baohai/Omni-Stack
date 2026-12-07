<script setup lang="ts">
/** 仓库盘点独立工作台：按仓库与 SKU 检索盘点台账，并支持确认盘点生成库存调整移动。 */
import { reactive, ref, watch } from 'vue'
import {
  confirmInventoryStocktake,
  listInventoryStocktakes,
  type InventoryStocktakeView,
} from '@/api/inventory'

const query = reactive({ warehouseCode: 'WH-PILOT-01', skuCode: '' })
const form = reactive({
  warehouseCode: '', skuCode: '', batchNo: '', sourceDocumentId: '', actualQty: '', reason: '', businessDate: '',
})
const rows = ref<InventoryStocktakeView[]>([])
const page = ref(1)
const size = 20
const total = ref(0)
const loading = ref(false)
const submitting = ref(false)
const dialog = ref(false)

/** 加载盘点分页台账。 */
async function load() {
  if (!query.warehouseCode.trim()) return
  loading.value = true
  try {
    const response = await listInventoryStocktakes({
      warehouseCode: query.warehouseCode.trim(),
      skuCode: query.skuCode.trim() || undefined,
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

function openConfirmation() {
  Object.assign(form, {
    warehouseCode: query.warehouseCode, skuCode: query.skuCode, batchNo: '', sourceDocumentId: '',
    actualQty: '', reason: '', businessDate: '',
  })
  dialog.value = true
}

async function confirm() {
  if (submitting.value || !form.warehouseCode.trim() || !form.skuCode.trim()
    || !form.sourceDocumentId.trim() || !form.reason.trim()
    || !/^\d+(\.\d{1,6})?$/.test(form.actualQty.trim())) return
  submitting.value = true
  try {
    await confirmInventoryStocktake({
      warehouseCode: form.warehouseCode.trim(),
      skuCode: form.skuCode.trim(),
      batchNo: form.batchNo.trim() || undefined,
      sourceDocumentId: form.sourceDocumentId.trim(),
      actualQty: form.actualQty.trim(),
      reason: form.reason.trim(),
      businessDate: form.businessDate || undefined,
    })
    dialog.value = false
    query.warehouseCode = form.warehouseCode
    query.skuCode = form.skuCode
    search()
  } finally {
    submitting.value = false
  }
}

watch(page, load, { immediate: true })
</script>

<template>
  <div class="inventory-stocktake-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ $t('warehouseStocktake.title') }}</h1>
      </div>
      <el-button v-permission="'inventory:stocktake:confirm'" type="primary" @click="openConfirmation">
        {{ $t('warehouseStocktake.confirm') }}
      </el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="search">
        <el-form-item :label="$t('warehouseStocktake.warehouse')">
          <el-input v-model="query.warehouseCode" maxlength="64" />
        </el-form-item>
        <el-form-item label="SKU">
          <el-input v-model="query.skuCode" maxlength="64" clearable />
        </el-form-item>
        <el-form-item>
          <el-button native-type="submit" :loading="loading">{{ $t('common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" row-key="id" border>
        <el-table-column prop="sourceDocumentId" :label="$t('warehouseStocktake.source')" min-width="160" />
        <el-table-column prop="skuCode" label="SKU" min-width="110" />
        <el-table-column prop="batchNo" :label="$t('warehouseStocktake.batch')" min-width="110" />
        <el-table-column prop="bookQty" :label="$t('warehouseStocktake.bookQty')" min-width="100" />
        <el-table-column prop="actualQty" :label="$t('warehouseStocktake.actualQty')" min-width="100" />
        <el-table-column prop="differenceQty" :label="$t('warehouseStocktake.difference')" min-width="100" />
        <el-table-column :label="$t('warehouseStocktake.adjustment')" min-width="130">
          <template #default="{ row }">{{ row.adjustmentValue ?? '—' }} {{ row.currencyCode }}</template>
        </el-table-column>
        <el-table-column prop="reason" :label="$t('warehouseStocktake.reason')" min-width="160" show-overflow-tooltip />
        <el-table-column prop="movementId" :label="$t('warehouseStocktake.movement')" min-width="185" />
        <el-table-column prop="confirmedBy" :label="$t('warehouseStocktake.operator')" min-width="110" />
        <el-table-column prop="confirmedAt" :label="$t('warehouseStocktake.confirmedAt')" min-width="170" />
      </el-table>

      <el-pagination
        v-model:current-page="page"
        class="pager"
        :page-size="size"
        :total="total"
        layout="prev, pager, next, total"
      />
    </el-card>

    <el-dialog v-model="dialog" :title="$t('warehouseStocktake.confirm')" width="min(92vw, 560px)">
      <el-form label-position="top" @submit.prevent="confirm">
        <el-form-item :label="$t('warehouseStocktake.source')" required>
          <el-input v-model="form.sourceDocumentId" maxlength="64" />
        </el-form-item>
        <el-form-item :label="$t('warehouseStocktake.warehouse')" required>
          <el-input v-model="form.warehouseCode" maxlength="64" />
        </el-form-item>
        <el-form-item label="SKU" required>
          <el-input v-model="form.skuCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="$t('warehouseStocktake.batch')">
          <el-input v-model="form.batchNo" maxlength="64" :placeholder="$t('warehouseStocktake.unbatched')" />
        </el-form-item>
        <el-form-item :label="$t('warehouseStocktake.actualQty')" required>
          <el-input v-model="form.actualQty" inputmode="decimal" maxlength="25" />
        </el-form-item>
        <el-form-item :label="$t('warehouseStocktake.reason')" required>
          <el-input v-model="form.reason" maxlength="200" />
        </el-form-item>
        <el-form-item :label="$t('warehouseStocktake.date')">
          <el-date-picker v-model="form.businessDate" type="date" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item>
          <el-button @click="dialog = false">{{ $t('common.cancel') }}</el-button>
          <el-button type="primary" native-type="submit" :loading="submitting">{{ $t('common.confirm') }}</el-button>
        </el-form-item>
      </el-form>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.inventory-stocktake-page {
  display: grid;
  gap: 16px;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
