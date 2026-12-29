<script setup lang="ts">
/** 无转有分配作业页：支持 112 运单号预校验与批量无转有拆分（120% 容忍阈值）。 */
import { reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  executeBatchAllocate,
  preCheckAllocate,
  type AllocateItemInput,
  type AllocateRowResultVO,
} from '@/api/booking-allocate'
import { isValidAwbMod7 } from '@/composables/useCargoValidation'

const { t } = useI18n()

const parentResId = ref<number>(0)
const items = ref<AllocateItemInput[]>([
  {
    awbPrefix: '112',
    awbNo: '10000012',
    pieces: 5,
    weight: '50.000',
    chargeWeight: '50.000',
    volume: '0.300',
    cargoDesc: 'ALLOCATED CARGO',
  },
])
const results = ref<AllocateRowResultVO[]>([])
const loading = reactive({ preCheck: false, execute: false })

function addRow() {
  items.value.push({
    awbPrefix: '112',
    awbNo: '',
    pieces: 1,
    weight: '10.000',
    chargeWeight: '10.000',
    volume: '0.100',
    cargoDesc: 'ALLOCATED CARGO',
  })
}

async function runPreCheck() {
  if (!parentResId.value) return
  loading.preCheck = true
  try {
    const res = await preCheckAllocate(parentResId.value, items.value)
    results.value = res.data.data
    ElMessage.success(t('cargo.common.operationSuccess'))
  } finally {
    loading.preCheck = false
  }
}

async function runExecute() {
  if (!parentResId.value) return
  const invalid = items.value.find((i) => !isValidAwbMod7(i.awbNo))
  if (invalid) {
    ElMessage.warning(t('cargo.common.mod7Invalid'))
    return
  }
  loading.execute = true
  try {
    const res = await executeBatchAllocate(parentResId.value, items.value)
    results.value = [...res.data.data.successAllocates, ...res.data.data.errorAllocates]
    ElMessage.success(t('cargo.common.submitSuccess'))
  } finally {
    loading.execute = false
  }
}
</script>

<template>
  <div class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.allocateTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.allocateDesc') }}</p>
      </div>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" class="cargo-filter-bar">
        <el-form-item :label="t('cargo.booking.parentResId')">
          <el-input-number v-model="parentResId" :min="1" />
        </el-form-item>
        <el-form-item>
          <el-button @click="addRow">{{ t('cargo.booking.addSubAwb') }}</el-button>
          <el-button :loading="loading.preCheck" @click="runPreCheck">
            {{ t('cargo.booking.preCheckBtn') }}
          </el-button>
          <el-button
            v-permission="'booking:allocate:execute'"
            type="primary"
            :loading="loading.execute"
            @click="runExecute"
          >
            {{ t('cargo.booking.executeAllocate') }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-table :data="items" border stripe>
        <el-table-column :label="t('cargo.common.awbPrefix')" width="110">
          <template #default="{ row }">
            <el-input v-model="row.awbPrefix" maxlength="3" />
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.awbNo')" width="150">
          <template #default="{ row }">
            <el-input v-model="row.awbNo" maxlength="8" />
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.pieces')" width="120">
          <template #default="{ row }">
            <el-input-number v-model="row.pieces" :min="1" size="small" />
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.weight')" width="140">
          <template #default="{ row }">
            <el-input v-model="row.weight" />
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.chargeWeight')" width="140">
          <template #default="{ row }">
            <el-input v-model="row.chargeWeight" />
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.volume')" width="130">
          <template #default="{ row }">
            <el-input v-model="row.volume" />
          </template>
        </el-table-column>
      </el-table>

      <el-table v-if="results.length" :data="results" size="small" border class="cargo-result-table">
        <el-table-column :label="t('cargo.common.awbNo')" prop="awbNo" width="140" />
        <el-table-column :label="t('cargo.common.status')" prop="status" width="110" />
        <el-table-column :label="t('cargo.booking.skipReason')" prop="errMsg" min-width="240" />
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-filter-bar {
  margin-bottom: 12px;
}
.cargo-result-table {
  margin-top: 14px;
}
</style>
