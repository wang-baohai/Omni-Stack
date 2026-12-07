<script setup lang="ts">
/** 薪酬与计薪输入独立页：支持计薪输入批次冻结、薪酬导入、批准、交接财务及付款状态追溯。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  approvePayroll,
  getPayrollPaymentStatus,
  handoffPayroll,
  importPayroll,
  listEmployees,
  listPayrollBatches,
  type EmployeeView,
  type PayrollBatchView,
  type PayrollInputBatch,
  type PayrollPaymentStatus,
} from '@/api/hr'
import PayrollInputs from './PayrollInputs.vue'

const { t } = useI18n()

const loading = ref(false)
const employees = ref<EmployeeView[]>([])
const payroll = ref<PayrollBatchView[]>([])
const handingOffBatch = ref<PayrollBatchView['id'] | null>(null)
const readingPaymentBatch = ref<PayrollBatchView['id'] | null>(null)
const paymentStatus = ref<PayrollPaymentStatus>()
const paymentStatusDialog = ref(false)

const payrollDialog = ref(false)
const payrollInput = ref<PayrollInputBatch>()
const payrollForm = reactive({
  batchKey: '',
  legalEntityCode: '',
  period: '',
  approvalRef: '',
  approvedNetAmount: '',
  linesText: '',
})

/** 加载薪酬批次列表。 */
async function loadPayroll() {
  loading.value = true
  try {
    payroll.value = (await listPayrollBatches()).data.data
  } finally {
    loading.value = false
  }
}

function openPayrollDialog(input?: PayrollInputBatch) {
  payrollInput.value = input
  payrollForm.batchKey = `PAY-${Date.now()}`
  payrollForm.legalEntityCode = input?.summary.legalEntityCode ?? employees.value[0]?.legalEntityCode ?? ''
  payrollForm.period = input?.summary.period ?? ''
  payrollForm.approvalRef = ''
  payrollForm.approvedNetAmount = ''
  payrollForm.linesText = ''
  payrollDialog.value = true
}

async function submitPayroll() {
  const lines = payrollForm.linesText
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.includes(':'))
    .map((line) => {
      const [employeeNo, amount] = line.split(':')
      return { employeeNo: employeeNo.trim(), amount: amount.trim() }
    })
  await importPayroll({
    batchKey: payrollForm.batchKey,
    legalEntityCode: payrollForm.legalEntityCode.trim(),
    period: payrollForm.period,
    approvalRef: payrollForm.approvalRef.trim(),
    approvedNetAmount: payrollForm.approvedNetAmount.trim() || undefined,
    inputBatchKey: payrollInput.value?.batchKey,
    inputSourceSha256: payrollInput.value?.summary.sourceSha256,
    lines,
  })
  ElMessage.success(t('common.success'))
  payrollDialog.value = false
  await loadPayroll()
}

async function approve(batch: PayrollBatchView) {
  await approvePayroll(batch.id)
  ElMessage.success(t('common.success'))
  await loadPayroll()
}

async function handoff(batch: PayrollBatchView) {
  if (handingOffBatch.value !== null) return
  handingOffBatch.value = batch.id
  try {
    await handoffPayroll(batch.id, batch.handoffActionId ?? `UI-HO-${batch.id}`)
    ElMessage.success(t('common.success'))
  } finally {
    await loadPayroll().catch(() => undefined)
    handingOffBatch.value = null
  }
}

async function viewPaymentStatus(batch: PayrollBatchView) {
  if (readingPaymentBatch.value !== null) return
  readingPaymentBatch.value = batch.id
  try {
    paymentStatus.value = (await getPayrollPaymentStatus(batch.id)).data.data
    paymentStatusDialog.value = true
  } finally {
    readingPaymentBatch.value = null
  }
}

onMounted(async () => {
  await Promise.allSettled([
    listEmployees().then((res) => {
      employees.value = res.data.data
    }),
    loadPayroll(),
  ])
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="hr-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.hrPayroll') }}</h1>
      </div>
      <div class="header-actions">
        <el-button :loading="loading" @click="loadPayroll">{{ t('common.refresh') }}</el-button>
        <el-button v-permission="'hr:payroll:manage'" type="primary" @click="openPayrollDialog()">
          {{ t('hrPage.importPayroll') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <PayrollInputs @receive="openPayrollDialog" />
    </el-card>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <el-table :data="payroll" border>
        <el-table-column prop="batchKey" :label="t('hrPage.batchKey')" width="160" />
        <el-table-column prop="inputBatchKey" :label="t('payrollInputs.title')" min-width="160" show-overflow-tooltip />
        <el-table-column prop="period" :label="t('manufacturingPage.period')" width="110" />
        <el-table-column prop="totalAmount" :label="t('financePayroll.accrued')" width="120" />
        <el-table-column prop="approvedNetAmount" :label="t('financePayroll.net')" width="120" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="160">
          <template #default="{ row }">
            {{ row.status === 'APPROVED' && row.handoffActionId ? t('hrPage.handoffPending') : row.status }}
          </template>
        </el-table-column>
        <el-table-column prop="voucherId" :label="t('manufacturingPage.voucher')" width="130" />
        <el-table-column prop="failureMessage" :label="t('hrPage.handoffFailure')" min-width="220" />
        <el-table-column :label="t('common.actions')" min-width="220" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'IMPORTED'" v-permission="'hr:payroll:manage'" size="small" @click="approve(row)">
              {{ t('hrPage.approve') }}
            </el-button>
            <el-button
              v-if="row.status === 'APPROVED'"
              v-permission="'hr:payroll:manage'"
              size="small"
              type="success"
              :loading="handingOffBatch === row.id"
              :disabled="handingOffBatch !== null && handingOffBatch !== row.id"
              @click="handoff(row)"
            >
              {{ t(row.handoffActionId ? 'hrPage.retryHandoff' : 'hrPage.handoff') }}
            </el-button>
            <el-button
              v-if="row.status === 'HANDED_OFF'"
              v-permission="'hr:payroll:manage'"
              size="small"
              :loading="readingPaymentBatch === row.id"
              @click="viewPaymentStatus(row)"
            >
              {{ t('financePayroll.paymentStatus') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="payrollDialog" :title="t('hrPage.importPayroll')" width="520px">
      <el-form label-width="120px">
        <el-form-item v-if="payrollInput" :label="t('payrollInputs.title')">
          <el-input :model-value="payrollInput.batchKey" readonly />
        </el-form-item>
        <el-form-item :label="t('hrPage.batchKey')">
          <el-input v-model="payrollForm.batchKey" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.legalEntity')">
          <el-input v-model="payrollForm.legalEntityCode" maxlength="64" :disabled="!!payrollInput" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.period')">
          <el-date-picker v-model="payrollForm.period" type="month" value-format="YYYY-MM" :disabled="!!payrollInput" />
        </el-form-item>
        <el-form-item :label="t('financePayroll.approvalRef')">
          <el-input v-model="payrollForm.approvalRef" maxlength="128" />
        </el-form-item>
        <el-form-item :label="t('financePayroll.net')">
          <el-input v-model="payrollForm.approvedNetAmount" maxlength="20" inputmode="decimal" />
        </el-form-item>
        <el-form-item :label="t('hrPage.lines')">
          <el-input v-model="payrollForm.linesText" type="textarea" :rows="6" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="payrollDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button
          v-permission="'hr:payroll:manage'"
          type="primary"
          :disabled="!payrollForm.legalEntityCode.trim() || !payrollForm.period || !payrollForm.approvalRef.trim()"
          @click="submitPayroll"
        >
          {{ t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="paymentStatusDialog" :title="t('financePayroll.paymentStatus')" width="520px">
      <el-descriptions v-if="paymentStatus" :column="1" border>
        <el-descriptions-item :label="t('hrPage.batchKey')">{{ paymentStatus.batchKey }}</el-descriptions-item>
        <el-descriptions-item :label="t('manufacturingPage.status')">
          {{ t(`financePayroll.states.${paymentStatus.status}`) }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('financePayroll.net')">{{ paymentStatus.approvedNetAmount || '—' }}</el-descriptions-item>
        <el-descriptions-item :label="t('financePayroll.accrualVoucher')">{{ paymentStatus.accrualVoucherId || '—' }}</el-descriptions-item>
        <el-descriptions-item :label="t('financePayroll.paymentVoucher')">{{ paymentStatus.paymentVoucherId || '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.hr-page {
  display: grid;
  gap: 16px;
}

.header-actions {
  display: flex;
  gap: 8px;
}
</style>
