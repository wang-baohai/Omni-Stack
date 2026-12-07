<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { confirmPayrollPayment, listPayrollPayments, submitPayrollPayment, type PayrollPaymentView } from '@/api/finance'

const { t, te } = useI18n()
const entity = ref('LE-PILOT-01')
const rows = ref<PayrollPaymentView[]>([])
const loading = ref(false)
const saving = ref(false)
const applying = ref(false)
const paying = ref(false)
const selected = ref<PayrollPaymentView>()
const application = reactive({ actionId: '', version: 0, bankAccountCode: '' })
const cash = reactive({ actionId: '', amount: '', bankAccountCode: '', paymentDate: '', referenceNo: '' })

async function refresh() {
  if (!entity.value.trim()) return
  loading.value = true
  try {
    rows.value = (await listPayrollPayments(entity.value.trim())).data.data
  } finally {
    loading.value = false
  }
}

function apply(row: PayrollPaymentView) {
  selected.value = row
  const retry = row.status === 'START_FAILED' || (row.status === 'PENDING_APPROVAL' && !row.processInstanceId)
  application.actionId = retry && row.applicationActionId ? row.applicationActionId : crypto.randomUUID()
  application.version = retry ? row.applicationVersion ?? row.version : row.version
  application.bankAccountCode = row.bankAccountCode || '1002'
  applying.value = true
}

async function submit() {
  if (!selected.value || !application.bankAccountCode.trim()) return
  saving.value = true
  try {
    await submitPayrollPayment(selected.value.id, application)
    applying.value = false
    await refresh()
  } finally {
    saving.value = false
  }
}

function openCash(row: PayrollPaymentView) {
  selected.value = row
  cash.actionId = crypto.randomUUID()
  cash.amount = row.approvedNetAmount || ''
  cash.bankAccountCode = row.bankAccountCode || ''
  cash.paymentDate = ''
  cash.referenceNo = ''
  paying.value = true
}

async function confirmCash() {
  if (!selected.value || !cash.paymentDate || !cash.referenceNo.trim() || !cash.amount.trim()) return
  saving.value = true
  try {
    await confirmPayrollPayment(selected.value.id, cash)
    paying.value = false
    await refresh()
  } finally {
    saving.value = false
  }
}

function statusLabel(status: string) {
  const key = `financePayroll.states.${status}`
  return te(key) ? t(key) : status
}

onMounted(refresh)
</script>

<template>
  <div>
    <el-form inline @submit.prevent="refresh">
      <el-form-item :label="$t('manufacturingPage.legalEntity')">
        <el-input v-model="entity" maxlength="64" />
      </el-form-item>
      <el-form-item>
        <el-button native-type="submit" :loading="loading">{{ $t('common.refresh') }}</el-button>
      </el-form-item>
    </el-form>
    <el-table v-loading="loading" :data="rows" row-key="id" border>
      <el-table-column prop="batchKey" :label="$t('hrPage.batchKey')" min-width="170" />
      <el-table-column prop="period" :label="$t('manufacturingPage.period')" width="108" />
      <el-table-column prop="accruedAmount" :label="$t('financePayroll.accrued')" width="120" />
      <el-table-column prop="approvedNetAmount" :label="$t('financePayroll.net')" width="120" />
      <el-table-column prop="retainedAmount" :label="$t('financePayroll.retained')" min-width="120" />
      <el-table-column :label="$t('manufacturingPage.status')" min-width="150">
        <template #default="{ row }">{{ statusLabel(row.status) }}</template>
      </el-table-column>
      <el-table-column prop="accrualVoucherId" :label="$t('financePayroll.accrualVoucher')" min-width="172" />
      <el-table-column prop="paymentVoucherId" :label="$t('financePayroll.paymentVoucher')" min-width="172" />
      <el-table-column :label="$t('common.actions')" min-width="150">
        <template #default="{ row }">
          <el-button
            v-if="['READY', 'REJECTED', 'CANCELLED', 'START_FAILED'].includes(row.status)
              || (row.status === 'PENDING_APPROVAL' && !row.processInstanceId)"
            v-permission="'finance:payroll-payment:submit'"
            size="small"
            @click="apply(row)"
          >
            {{ $t('financePayroll.submit') }}
          </el-button>
          <el-button
            v-if="row.status === 'APPROVED'"
            v-permission="'finance:payroll-payment:confirm'"
            size="small"
            type="primary"
            @click="openCash(row)"
          >
            {{ $t('financePayroll.confirmCash') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="applying" :title="$t('financePayroll.submit')" width="480px">
      <el-form label-width="135px">
        <el-form-item :label="$t('financePayroll.net')">{{ selected?.approvedNetAmount }} {{ selected?.currencyCode }}</el-form-item>
        <el-form-item :label="$t('financePayroll.bank')">
          <el-input v-model="application.bankAccountCode" maxlength="32" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="applying = false">{{ $t('common.cancel') }}</el-button>
        <el-button v-permission="'finance:payroll-payment:submit'" :loading="saving" type="primary" @click="submit">
          {{ $t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="paying" :title="$t('financePayroll.confirmCash')" width="480px">
      <el-form label-width="135px">
        <el-form-item :label="$t('financePayroll.net')">
          <el-input v-model="cash.amount" maxlength="20" />
        </el-form-item>
        <el-form-item :label="$t('financePayroll.bank')">{{ cash.bankAccountCode }}</el-form-item>
        <el-form-item :label="$t('financePayroll.paymentDate')">
          <el-date-picker v-model="cash.paymentDate" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="$t('financePayroll.reference')">
          <el-input v-model="cash.referenceNo" maxlength="128" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="paying = false">{{ $t('common.cancel') }}</el-button>
        <el-button v-permission="'finance:payroll-payment:confirm'" :loading="saving" type="primary" @click="confirmCash">
          {{ $t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>
