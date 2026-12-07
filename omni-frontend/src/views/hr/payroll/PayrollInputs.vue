<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { freezePayrollInput, listPayrollInputs, previewPayrollInput,
  type PayrollInputBatch, type PayrollInputSummary } from '@/api/hr'

const emit = defineEmits<{ receive: [batch: PayrollInputBatch] }>()
const scope = reactive({ legalEntityCode: '', period: '' })
const summary = ref<PayrollInputSummary>()
const batches = ref<PayrollInputBatch[]>([])
const approvalRef = ref('')
const batchKey = ref('')
const preparing = ref(false)
const saving = ref(false)
const saved = ref(false)
const current = computed(() => summary.value?.legalEntityCode === scope.legalEntityCode
  && summary.value?.period === scope.period ? summary.value : undefined)
const displayedBatches = computed(() => batches.value.filter(batch =>
  batch.summary.legalEntityCode === scope.legalEntityCode && batch.summary.period === scope.period))

function createBatchKey() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return 'PAY-IN-' + Array.from(bytes, value => value.toString(16).padStart(2, '0')).join('')
}

async function preview() {
  const input = { ...scope }
  summary.value = undefined
  approvalRef.value = ''
  saved.value = false
  preparing.value = true
  try {
    const [draft, prior] = await Promise.all([previewPayrollInput(input), listPayrollInputs(input)])
    summary.value = draft.data.data
    batches.value = prior.data.data
    batchKey.value = createBatchKey()
  } finally {
    preparing.value = false
  }
}

async function freeze() {
  const draft = current.value
  if (!draft || !approvalRef.value.trim()) return
  saving.value = true
  try {
    const result = (await freezePayrollInput({
      batchKey: batchKey.value, legalEntityCode: draft.legalEntityCode, period: draft.period,
      sourceSha256: draft.sourceSha256, approvalRef: approvalRef.value.trim(),
    })).data.data
    batches.value = [result, ...batches.value.filter(batch => batch.id !== result.id)]
    saved.value = true
  } finally {
    saving.value = false
  }
}

function values(items: Record<string, string | number>) {
  return Object.entries(items).map(([name, count]) => `${name} ${count}`).join(' · ')
}

function download(batch: PayrollInputBatch) {
  const data = JSON.stringify({ batchKey: batch.batchKey, ...batch.summary }, null, 2)
  const url = URL.createObjectURL(new Blob([data], { type: 'application/json;charset=UTF-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = `${batch.batchKey}.json`
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 0)
}
</script>

<template>
  <el-collapse class="payroll-inputs">
    <el-collapse-item :title="$t('payrollInputs.title')" name="source">
      <el-form inline @submit.prevent="preview">
        <el-form-item :label="$t('manufacturingPage.legalEntity')">
          <el-input v-model.trim="scope.legalEntityCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="$t('manufacturingPage.period')">
          <el-date-picker v-model="scope.period" type="month" value-format="YYYY-MM" />
        </el-form-item>
        <el-form-item>
          <el-button
            native-type="submit" :loading="preparing" :disabled="!scope.legalEntityCode || !scope.period"
          >
            {{ $t('payrollInputs.preview') }}
          </el-button>
        </el-form-item>
      </el-form>

      <template v-if="current">
        <el-descriptions border :column="3">
          <el-descriptions-item :label="$t('payrollInputs.attendanceCount')">{{ current.attendanceCount }}</el-descriptions-item>
          <el-descriptions-item :label="$t('payrollInputs.leaveCount')">{{ current.approvedLeaveCount }}</el-descriptions-item>
          <el-descriptions-item :label="$t('payrollInputs.hours')">{{ current.workedHours }}</el-descriptions-item>
        </el-descriptions>
        <el-table :data="current.employees" row-key="employeeNo" max-height="320" border>
          <el-table-column prop="employeeNo" :label="$t('hrPage.employeeNo')" min-width="150" />
          <el-table-column prop="workedHours" :label="$t('payrollInputs.hours')" width="110" />
          <el-table-column :label="$t('payrollInputs.attendanceCount')" min-width="160">
            <template #default="{ row }">{{ values(row.attendanceByStatus) || '—' }}</template>
          </el-table-column>
          <el-table-column :label="$t('payrollInputs.leaveDays')" min-width="160">
            <template #default="{ row }">{{ values(row.approvedLeaveDays) || '—' }}</template>
          </el-table-column>
        </el-table>
        <el-form v-if="!saved" inline @submit.prevent="freeze">
          <el-form-item :label="$t('payrollInputs.approvalRef')">
            <el-input v-model.trim="approvalRef" maxlength="128" />
          </el-form-item>
          <el-form-item>
            <el-button
              v-permission="'hr:payroll:manage'" native-type="submit" type="primary"
              :disabled="!approvalRef" :loading="saving"
            >
              {{ $t('payrollInputs.freeze') }}
            </el-button>
          </el-form-item>
        </el-form>
      </template>

      <el-table v-if="displayedBatches.length" :data="displayedBatches" row-key="id" border>
        <el-table-column prop="batchKey" :label="$t('hrPage.batchKey')" min-width="200" />
        <el-table-column prop="approvalRef" :label="$t('payrollInputs.approvalRef')" min-width="150" />
        <el-table-column prop="summary.sourceSha256" :label="$t('payrollInputs.digest')" min-width="180" show-overflow-tooltip />
        <el-table-column :label="$t('common.actions')" min-width="215">
          <template #default="{ row }">
            <el-button v-permission="'hr:payroll:manage'" link type="primary" @click="download(row)">
              {{ $t('payrollInputs.download') }}
            </el-button>
            <el-button v-permission="'hr:payroll:manage'" link type="primary" @click="emit('receive', row)">
              {{ $t('hrPage.importPayroll') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-collapse-item>
  </el-collapse>
</template>

<style scoped>
.payroll-inputs {
  margin-bottom: 14px;
}

.payroll-inputs .el-table {
  margin-bottom: 12px;
}
</style>
