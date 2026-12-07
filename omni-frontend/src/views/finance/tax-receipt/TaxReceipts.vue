<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  getBankStatementAccount, getSupplierInvoice, getVoucherDetail, listSupplierApBalances, listUnmatchedBankStatementLines,
  type BankStatementLine, type SupplierApBalance, type SupplierInvoiceView, type VoucherDetail,
} from '@/api/finance'
import {
  confirmSupplierCreditOffset,
  confirmSupplierCreditRefund,
  listTaxConfigurations,
  listTaxPostingRules,
  listTaxReceiptConflicts,
  listTaxReceipts,
  postTaxReceipt,
  publishTaxConfiguration,
  publishTaxPostingRule,
  receiveTaxReceipt,
  type CreditRecoveryInput,
  type TaxConfigurationInput,
  type TaxReceipt,
  type TaxReceiptView,
} from '@/api/tax'
import { usePermissionStore } from '@/stores/permission'
import TaxReceiptReconciliation from './TaxReceiptReconciliation.vue'

const { t } = useI18n()
const permission = usePermissionStore()
const configs = ref<Awaited<ReturnType<typeof listTaxConfigurations>>['data']['data']>([])
const rules = ref<Awaited<ReturnType<typeof listTaxPostingRules>>['data']['data']>([])
const receipts = ref<TaxReceiptView[]>([])
const currentPage = ref(1)
const total = ref(0)
const selected = ref<TaxReceiptView>()
const conflicts = ref<TaxReceiptView[]>([])
const publishing = ref(false)
const publishDialog = ref(false)
const receiptDialog = ref(false)
const receiving = ref(false)
const selectedFile = ref<File>()
const lastReceipt = ref<TaxReceiptView>()
const ruleDialog = ref(false)
const publishingRule = ref(false)
const postDialog = ref(false)
const posting = ref(false)
const postTarget = ref<TaxReceiptView>()
const evidenceRef = ref('')
const creditTaxConfirmed = ref(false)
const recoveryMethod = ref<CreditRecoveryInput['method']>()
const recoveryAccount = ref('')
const recoveryApproval = ref('')
const recovery = computed(() => selected.value?.supplierCredit?.recovery)
const settlementDialog = ref(false)
const settlementTarget = ref<TaxReceiptView>()
const settlementMethod = computed(() => settlementTarget.value?.supplierCredit?.recovery?.method)
const settling = ref(false)
const loadingSettlementSources = ref(false)
const refundLines = ref<BankStatementLine[]>([])
const offsetBalances = ref<SupplierApBalance[]>([])
const settlementForm = reactive({ bankLineId: '', invoiceId: '', amount: '', businessDate: '', actionId: '', evidenceRef: '' })
const invoiceDialog = ref(false)
const originalInvoice = ref<SupplierInvoiceView>()
const voucherDialog = ref(false)
const voucher = ref<VoucherDetail>()
const ruleForm = reactive({
  versionNo: 1, providerCode: '', effectiveFrom: '', inputAccountCode: '', outputAccountCode: '', approvalRef: '',
})
const form = reactive<TaxConfigurationInput>({
  legalEntityCode: 'LE-PILOT-01', currencyCode: 'CNY', direction: 'PURCHASE',
  providerCode: '', externalConfigCode: '', externalVersion: '', invoiceType: '', taxCode: '',
  rate: '', effectiveFrom: '', effectiveThrough: '', approvalRef: '',
})
const fields = [
  { key: 'providerCode', label: 'financeTax.provider', max: 64 },
  { key: 'externalConfigCode', label: 'financeTax.configCode', max: 64 },
  { key: 'externalVersion', label: 'financeTax.version', max: 64 },
  { key: 'invoiceType', label: 'financeTax.invoiceType', max: 64 },
  { key: 'taxCode', label: 'financeTax.taxCode', max: 64 },
  { key: 'rate', label: 'financeTax.rate', max: 8 },
  { key: 'approvalRef', label: 'financeTax.approvalRef', max: 128 },
] as const
const canPublish = computed(() => !!form.legalEntityCode.trim() && /^[A-Z]{3}$/.test(form.currencyCode)
  && !!form.effectiveFrom && !!form.effectiveThrough && form.effectiveFrom <= form.effectiveThrough
  && fields.every(({ key }) => !!form[key].trim()))
const canPublishRule = computed(() => ruleForm.versionNo > 0 && !!ruleForm.effectiveFrom
  && !!ruleForm.providerCode && !!ruleForm.approvalRef && !!(ruleForm.inputAccountCode || ruleForm.outputAccountCode))
const postingCredit = computed(() => postTarget.value?.receipt.kind === 'CREDIT')
const canPost = computed(() => !!evidenceRef.value && (!postingCredit.value || (creditTaxConfirmed.value
  && (!recoveryMethod.value || (!!recoveryAccount.value && !!recoveryApproval.value)))))
const canOpenSettlement = computed(() => recovery.value && recovery.value.status !== 'SETTLED'
  && (recovery.value.method === 'REFUND'
    ? permission.hasPermission('finance:bank:match') && permission.hasPermission('finance:bank:list')
    : permission.hasPermission('finance:invoice:list')))
const canSettle = computed(() => !!settlementForm.evidenceRef && (settlementMethod.value === 'REFUND'
  ? !!settlementForm.bankLineId
  : !!settlementForm.invoiceId && !!settlementForm.businessDate
    && /^[A-Za-z0-9][A-Za-z0-9._:-]{0,95}$/.test(settlementForm.actionId)
    && /^[0-9]{1,16}(?:\.[0-9]{1,2})?$/.test(settlementForm.amount) && /[1-9]/.test(settlementForm.amount)))

function isPostable(row: TaxReceiptView) {
  return !row.posting && (row.status === 'MATCHED'
    || (row.status === 'PENDING_CREDIT' && row.receipt.direction === 'PURCHASE'))
}

async function loadReceipts(page = currentPage.value) {
  const result = (await listTaxReceipts(page)).data.data
  currentPage.value = page
  receipts.value = result.records
  total.value = Number(result.total)
  const refreshed = receipts.value.find(row => row.id === selected.value?.id)
  if (refreshed) selected.value = refreshed
}

async function loadConfigurations() {
  configs.value = (await listTaxConfigurations()).data.data
}

async function publish() {
  if (!canPublish.value) return
  publishing.value = true
  try {
    await publishTaxConfiguration(form)
    publishDialog.value = false
    await loadConfigurations()
  } finally {
    publishing.value = false
  }
}

function pickFile(event: Event) {
  selectedFile.value = (event.target as HTMLInputElement).files?.[0]
}

function openImport() {
  selectedFile.value = undefined
  receiptDialog.value = true
}

async function importReceipt() {
  if (!selectedFile.value) return
  receiving.value = true
  try {
    let receipt: TaxReceipt
    try {
      const value: unknown = JSON.parse(await selectedFile.value.text())
      if (!value || typeof value !== 'object' || Array.isArray(value)) {
        ElMessage.warning(t('financeTax.invalidFile'))
        return
      }
      receipt = value as TaxReceipt
    } catch {
      ElMessage.warning(t('financeTax.invalidFile'))
      return
    }
    lastReceipt.value = (await receiveTaxReceipt(receipt)).data.data
    receiptDialog.value = false
    await loadReceipts(1)
  } finally {
    receiving.value = false
  }
}

async function openDetails(row: TaxReceiptView) {
  conflicts.value = []
  selected.value = row
  const result = (await listTaxReceiptConflicts(row.id)).data.data
  if (selected.value?.id === row.id) conflicts.value = result
}

async function loadRules() {
  rules.value = (await listTaxPostingRules()).data.data
}

function openRule() {
  const latest = rules.value[0]
  Object.assign(ruleForm, {
    versionNo: (latest?.versionNo ?? 0) + 1,
    providerCode: latest?.providerCode ?? configs.value[0]?.configuration.providerCode ?? '',
    effectiveFrom: '',
    inputAccountCode: latest?.inputAccountCode ?? '',
    outputAccountCode: latest?.outputAccountCode ?? '',
    approvalRef: '',
  })
  ruleDialog.value = true
}

async function publishRule() {
  if (!canPublishRule.value) return
  publishingRule.value = true
  try {
    await publishTaxPostingRule({
      ...ruleForm, inputAccountCode: ruleForm.inputAccountCode || null, outputAccountCode: ruleForm.outputAccountCode || null,
    })
    ruleDialog.value = false
    await loadRules()
  } finally {
    publishingRule.value = false
  }
}

function openPost(row: TaxReceiptView) {
  postTarget.value = row
  evidenceRef.value = ''
  creditTaxConfirmed.value = false
  recoveryMethod.value = undefined
  recoveryAccount.value = ''
  recoveryApproval.value = ''
  postDialog.value = true
}

async function confirmPosting() {
  const row = postTarget.value
  if (!row || !canPost.value) return
  posting.value = true
  try {
    const recovery = postingCredit.value && recoveryMethod.value ? {
      method: recoveryMethod.value,
      accountCode: recoveryAccount.value,
      approvalRef: recoveryApproval.value,
    } : undefined
    const result = await postTaxReceipt(row.id, row.contentSha256, evidenceRef.value,
      postingCredit.value ? 'UNCLAIMED_INPUT_VAT' : undefined, recovery)
    if (selected.value?.id !== row.id) conflicts.value = []
    selected.value = { ...row, posting: result.data.data, postingFailure: null }
    postDialog.value = false
  } finally {
    posting.value = false
    await loadReceipts()
  }
}

async function openSettlement(row: TaxReceiptView) {
  const credit = row.supplierCredit
  if (!credit?.recovery) return
  settlementTarget.value = row
  Object.assign(settlementForm, {
    bankLineId: '', invoiceId: '', actionId: '', businessDate: '', evidenceRef: '', amount: credit.recovery.outstandingAmount,
  })
  refundLines.value = []
  offsetBalances.value = []
  settlementDialog.value = true
  loadingSettlementSources.value = true
  try {
    if (credit.recovery.method === 'REFUND') {
      const [account, lines] = await Promise.all([getBankStatementAccount(), listUnmatchedBankStatementLines()])
      refundLines.value = lines.data.data.filter(line => line.direction === 'IN'
        && line.accountCode === account.data.data.accountCode && line.currencyCode === row.receipt.currencyCode
        && line.txnDate >= row.receipt.invoiceDate)
    } else {
      const balances = await listSupplierApBalances(row.receipt.partnerId)
      offsetBalances.value = balances.data.data.filter(balance => balance.status === 'OPEN'
        && balance.invoiceId !== credit.invoiceId && balance.currencyCode === row.receipt.currencyCode)
    }
  } finally {
    loadingSettlementSources.value = false
  }
}

async function confirmSettlement() {
  const row = settlementTarget.value
  if (!row || !canSettle.value || settling.value) return
  settling.value = true
  const { bankLineId, invoiceId, amount, businessDate, actionId, evidenceRef } = settlementForm
  try {
    if (settlementMethod.value === 'REFUND') {
      await confirmSupplierCreditRefund(row.id, { bankLineId, evidenceRef, actionId: `SUPPLIER-REFUND:${bankLineId}` })
    } else {
      await confirmSupplierCreditOffset(row.id, { invoiceId, amount, businessDate, actionId, evidenceRef })
    }
    settlementDialog.value = false
    await loadReceipts()
  } finally {
    settling.value = false
  }
}

async function openSelectedVoucher() {
  const id = selected.value?.posting?.voucherId
  if (id) await openVoucher(id)
}

async function openVoucher(id: string) {
  voucher.value = (await getVoucherDetail(id)).data.data
  voucherDialog.value = true
}

async function openOriginalInvoice(id: string) {
  originalInvoice.value = (await getSupplierInvoice(id)).data.data
  invoiceDialog.value = true
}

onMounted(() => Promise.all([loadConfigurations(), loadReceipts(), loadRules()]))
</script>

<template>
  <el-tabs>
    <el-tab-pane :label="$t('financeTax.receipts')">
      <div class="tax-toolbar">
        <el-button
          v-permission="'finance:tax:import'" type="primary"
          @click="openImport"
        >
          {{ $t('financeTax.receive') }}
        </el-button>
        <TaxReceiptReconciliation @open-voucher="openVoucher" />
        <el-button @click="loadReceipts()">{{ $t('common.refresh') }}</el-button>
      </div>
      <el-alert
        v-if="lastReceipt" :title="`${lastReceipt.receipt.externalReceiptNo} · ${$t('financeTax.status.' + lastReceipt.status)}`"
        :description="lastReceipt.reason ?? undefined"
        :type="['MATCHED', 'CREDIT_POSTED'].includes(lastReceipt.status) ? 'success' : 'warning'"
        :closable="false"
      />
      <el-table :data="receipts" row-key="id" border>
        <el-table-column prop="receipt.externalReceiptNo" :label="$t('financeTax.receiptNo')" min-width="180" />
        <el-table-column prop="receipt.receiptVersion" :label="$t('financeTax.version')" width="100" />
        <el-table-column prop="receipt.netAmount" :label="$t('financeTax.net')" width="100" />
        <el-table-column prop="receipt.taxAmount" :label="$t('financeTax.tax')" width="100" />
        <el-table-column prop="receipt.grossAmount" :label="$t('financeTax.gross')" width="120" />
        <el-table-column :label="$t('financePage.status')" min-width="140">
          <template #default="{ row }">
            {{ row.posting ? $t('financeTax.posted') : $t('financeTax.status.' + row.status) }}
          </template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" min-width="180">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetails(row)">{{ $t('financeTax.details') }}</el-button>
            <el-button
              v-if="isPostable(row)" v-permission="'finance:tax:post'" link type="primary"
              @click="openPost(row)"
            >
              {{ $t('financeTax.post') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        layout="prev, pager, next" :current-page="currentPage" :page-size="20"
        :total="total" @current-change="loadReceipts"
      />
      <template v-if="selected">
        <el-descriptions :title="selected.receipt.externalReceiptNo" :column="2" border>
          <el-descriptions-item :label="$t('financeTax.version')">{{ selected.receipt.receiptVersion }}</el-descriptions-item>
          <el-descriptions-item :label="$t('financePage.status')">
            {{ $t('financeTax.status.' + selected.status) }} {{ selected.reason }}
          </el-descriptions-item>
          <el-descriptions-item :label="$t('financeTax.evidence')">
            {{ selected.receipt.originalEvidenceRef }}
          </el-descriptions-item>
          <el-descriptions-item v-if="selected.receipt.originalReceiptNo" :label="$t('financeTax.originalReceipt')">
            {{ selected.receipt.originalReceiptNo }} · {{ selected.receipt.returnActionId }}
          </el-descriptions-item>
          <template v-if="selected.supplierCredit">
            <el-descriptions-item :label="$t('financePage.invoiceMatch.invoiceId')">
              <el-button
                v-permission="'finance:invoice:list'" link type="primary"
                @click="openOriginalInvoice(selected.supplierCredit.invoiceId)"
              >
                {{ selected.supplierCredit.invoiceId }}
              </el-button>
            </el-descriptions-item>
            <el-descriptions-item :label="$t('financeTax.returnSource')">
              {{ $t('stockPosting.movement', { id: selected.supplierCredit.inventoryMovementId }) }}
            </el-descriptions-item>
            <el-descriptions-item v-if="selected.supplierCredit.apAppliedAmount" :label="$t('financeTax.apAppliedAmount')">
              {{ selected.supplierCredit.apAppliedAmount }} {{ selected.receipt.currencyCode }}
            </el-descriptions-item>
            <template v-if="recovery">
              <el-descriptions-item :label="$t('financeTax.recoveryOutstanding')">
                {{ recovery.outstandingAmount ?? recovery.amount }} {{ selected.receipt.currencyCode }}
                · {{ $t('financeTax.recoveryStatus.' + recovery.status) }}
                <el-button
                  v-if="canOpenSettlement" v-permission="'finance:tax:recover'" link type="primary"
                  @click="openSettlement(selected)"
                >
                  {{ $t('financeTax.settleCredit') }}
                </el-button>
              </el-descriptions-item>
              <el-descriptions-item :label="$t('financeTax.recoveryAccount')">
                {{ recovery.accountCode }}
              </el-descriptions-item>
              <el-descriptions-item :label="$t('financeTax.recoveryApproval')">
                {{ recovery.approvalRef }}
              </el-descriptions-item>
              <el-descriptions-item :label="$t('financeTax.originalPayments')">
                <div v-for="payment in recovery.originalPayments" :key="payment.paymentId">
                  {{ payment.paymentId }} · {{ payment.amount }} {{ selected.receipt.currencyCode }}
                  <el-button v-permission="'finance:voucher:list'" link type="primary" @click="openVoucher(payment.voucherId)">
                    {{ $t('financePage.vouchers') }} {{ payment.voucherId }}
                  </el-button>
                </div>
              </el-descriptions-item>
              <el-descriptions-item v-if="recovery.settlements?.length" :label="$t('financeTax.settlementHistory')">
                <div v-for="entry in recovery.settlements" :key="entry.id">
                  {{ entry.businessDate }} · {{ entry.amount }} {{ selected.receipt.currencyCode }} · {{ entry.evidenceRef }}
                  <span v-if="entry.bankLineId"> · {{ $t('financeTax.refundBankLine') }} {{ entry.bankLineId }}</span>
                  <el-button
                    v-if="entry.offsetInvoiceId" v-permission="'finance:invoice:list'" link type="primary"
                    @click="openOriginalInvoice(entry.offsetInvoiceId)"
                  >
                    {{ $t('financeTax.offsetInvoice') }} {{ entry.offsetInvoiceId }}
                  </el-button>
                  <el-button v-permission="'finance:voucher:list'" link type="primary" @click="openVoucher(entry.voucherId)">
                    {{ $t('financePage.vouchers') }} {{ entry.voucherId }}
                  </el-button>
                </div>
              </el-descriptions-item>
            </template>
          </template>
          <template v-if="selected.posting">
            <el-descriptions-item :label="$t('financeTax.ruleVersion')">{{ selected.posting.ruleVersion }}</el-descriptions-item>
            <el-descriptions-item :label="$t('financeTax.approvalRef')">{{ selected.posting.approvalRef }}</el-descriptions-item>
            <el-descriptions-item :label="$t('financeTax.postingEvidence')">{{ selected.posting.evidenceRef }}</el-descriptions-item>
            <el-descriptions-item :label="$t('financeTax.postedAt')">{{ selected.posting.postedAt }}</el-descriptions-item>
            <el-descriptions-item :label="$t('financePage.vouchers')">
              <el-button
                v-permission="'finance:voucher:list'" link type="primary" @click="openSelectedVoucher"
              >
                {{ selected.posting.voucherId }}
              </el-button>
            </el-descriptions-item>
          </template>
          <el-descriptions-item v-if="selected.postingFailure" :label="$t('financePage.failure')">
            {{ selected.postingFailure }}
          </el-descriptions-item>
        </el-descriptions>
        <el-table :data="selected.receipt.lines" row-key="sourceLineId" border>
          <el-table-column prop="sourceOrderId" :label="$t('financeTax.sourceOrder')" min-width="160" />
          <el-table-column prop="sourceLineId" :label="$t('financeTax.sourceLine')" min-width="160" />
          <el-table-column prop="quantity" :label="$t('manufacturingPage.quantity')" width="100" />
          <el-table-column prop="netAmount" :label="$t('financeTax.net')" width="100" />
          <el-table-column prop="taxAmount" :label="$t('financeTax.tax')" width="100" />
          <el-table-column prop="grossAmount" :label="$t('financeTax.gross')" width="120" />
        </el-table>
        <div v-if="conflicts.length" class="tax-conflicts">
          <h4>{{ $t('financeTax.conflicts') }}</h4>
          <el-table :data="conflicts" row-key="conflictId" border>
            <el-table-column prop="contentSha256" :label="$t('financeTax.digest')" min-width="160" show-overflow-tooltip />
            <el-table-column prop="receipt.grossAmount" :label="$t('financeTax.gross')" width="120" />
            <el-table-column prop="receipt.originalEvidenceRef" :label="$t('financeTax.evidence')" min-width="140" />
            <el-table-column prop="reason" :label="$t('financePage.reason')" min-width="220" />
          </el-table>
        </div>
      </template>
    </el-tab-pane>

    <el-tab-pane :label="$t('financeTax.postingRules')">
      <div class="tax-toolbar">
        <el-button v-permission="'finance:tax:configure'" type="primary" @click="openRule">
          {{ $t('financeTax.publishRule') }}
        </el-button>
        <el-button @click="loadRules">{{ $t('common.refresh') }}</el-button>
      </div>
      <el-table :data="rules" row-key="ruleVersion" border>
        <el-table-column prop="ruleVersion" :label="$t('financeTax.ruleVersion')" min-width="190" />
        <el-table-column prop="providerCode" :label="$t('financeTax.provider')" min-width="150" />
        <el-table-column prop="effectiveFrom" :label="$t('financeTax.from')" min-width="120" />
        <el-table-column prop="inputAccountCode" :label="$t('financeTax.inputAccount')" min-width="130" />
        <el-table-column prop="outputAccountCode" :label="$t('financeTax.outputAccount')" min-width="130" />
        <el-table-column prop="approvalRef" :label="$t('financeTax.approvalRef')" min-width="150" show-overflow-tooltip />
      </el-table>
    </el-tab-pane>

    <el-tab-pane :label="$t('financeTax.configuration')">
      <div class="tax-toolbar">
        <el-button v-permission="'finance:tax:configure'" type="primary" @click="publishDialog = true">
          {{ $t('financeTax.publish') }}
        </el-button>
        <el-button @click="loadConfigurations">{{ $t('common.refresh') }}</el-button>
      </div>
      <el-table :data="configs" border>
        <el-table-column prop="configuration.externalConfigCode" :label="$t('financeTax.configCode')" min-width="130" />
        <el-table-column prop="configuration.externalVersion" :label="$t('financeTax.version')" min-width="100" />
        <el-table-column prop="configuration.invoiceType" :label="$t('financeTax.invoiceType')" min-width="120" />
        <el-table-column prop="configuration.taxCode" :label="$t('financeTax.taxCode')" min-width="130" />
        <el-table-column prop="configuration.rate" :label="$t('financeTax.rate')" min-width="100" />
        <el-table-column prop="configuration.effectiveFrom" :label="$t('financeTax.from')" width="125" />
        <el-table-column prop="configuration.effectiveThrough" :label="$t('financeTax.through')" width="125" />
        <el-table-column prop="approvalRef" :label="$t('financeTax.approvalRef')" min-width="150" show-overflow-tooltip />
      </el-table>
    </el-tab-pane>
  </el-tabs>

  <el-dialog v-model="publishDialog" :title="$t('financeTax.publish')" width="min(720px, 96vw)">
    <el-form label-position="top" class="tax-form" @submit.prevent="publish">
      <el-form-item :label="$t('manufacturingPage.legalEntity')"><el-input v-model.trim="form.legalEntityCode" /></el-form-item>
      <el-form-item :label="$t('financePage.currency')"><el-input v-model.trim="form.currencyCode" maxlength="3" /></el-form-item>
      <el-form-item :label="$t('financeTax.direction')">
        <el-select v-model="form.direction">
          <el-option value="PURCHASE" :label="$t('financeTax.purchase')" />
          <el-option value="SALE" :label="$t('financeTax.sale')" />
        </el-select>
      </el-form-item>
      <el-form-item v-for="field in fields" :key="field.key" :label="$t(field.label)">
        <el-input v-model.trim="form[field.key]" :maxlength="field.max" />
      </el-form-item>
      <el-form-item :label="$t('financeTax.from')">
        <el-date-picker v-model="form.effectiveFrom" type="date" value-format="YYYY-MM-DD" />
      </el-form-item>
      <el-form-item :label="$t('financeTax.through')">
        <el-date-picker v-model="form.effectiveThrough" type="date" value-format="YYYY-MM-DD" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="publishDialog = false">{{ $t('common.cancel') }}</el-button>
      <el-button
        v-permission="'finance:tax:configure'" type="primary" :disabled="!canPublish" :loading="publishing" @click="publish"
      >
        {{ $t('common.confirm') }}
      </el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="receiptDialog" :title="$t('financeTax.receive')" width="460px" destroy-on-close>
    <el-form-item :label="$t('financeTax.normalizedFile')">
      <input type="file" accept=".json,application/json" @change="pickFile">
    </el-form-item>
    <template #footer>
      <el-button @click="receiptDialog = false">{{ $t('common.cancel') }}</el-button>
      <el-button
        v-permission="'finance:tax:import'" type="primary" :disabled="!selectedFile" :loading="receiving" @click="importReceipt"
      >
        {{ $t('common.confirm') }}
      </el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="ruleDialog" :title="$t('financeTax.publishRule')" width="min(650px, 96vw)">
    <el-form label-position="top" class="tax-form" @submit.prevent="publishRule">
      <el-form-item :label="$t('financeTax.version')"><el-input-number v-model="ruleForm.versionNo" :min="1" /></el-form-item>
      <el-form-item :label="$t('financeTax.from')">
        <el-date-picker v-model="ruleForm.effectiveFrom" type="date" value-format="YYYY-MM-DD" />
      </el-form-item>
      <el-form-item :label="$t('financeTax.provider')"><el-input v-model.trim="ruleForm.providerCode" maxlength="64" /></el-form-item>
      <el-form-item :label="$t('financeTax.approvalRef')"><el-input v-model.trim="ruleForm.approvalRef" maxlength="128" /></el-form-item>
      <el-form-item :label="$t('financeTax.inputAccount')"><el-input v-model.trim="ruleForm.inputAccountCode" maxlength="32" /></el-form-item>
      <el-form-item :label="$t('financeTax.outputAccount')"><el-input v-model.trim="ruleForm.outputAccountCode" maxlength="32" /></el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="ruleDialog = false">{{ $t('common.cancel') }}</el-button>
      <el-button
        v-permission="'finance:tax:configure'" type="primary" :disabled="!canPublishRule" :loading="publishingRule"
        @click="publishRule"
      >
        {{ $t('common.confirm') }}
      </el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="postDialog" :title="$t('financeTax.post')" width="460px" destroy-on-close>
    <el-descriptions v-if="postTarget" :column="1">
      <el-descriptions-item :label="$t('financeTax.receiptNo')">{{ postTarget.receipt.externalReceiptNo }}</el-descriptions-item>
      <el-descriptions-item :label="$t('financeTax.gross')">
        {{ postTarget.receipt.grossAmount }} {{ postTarget.receipt.currencyCode }}
      </el-descriptions-item>
    </el-descriptions>
    <el-form label-position="top" @submit.prevent="confirmPosting">
      <el-form-item
        :label="$t(postingCredit ? 'financeTax.creditEvidence'
          : postTarget?.receipt.direction === 'PURCHASE' ? 'financeTax.inputEvidence' : 'financeTax.outputEvidence')"
      >
        <el-input v-model.trim="evidenceRef" maxlength="128" />
      </el-form-item>
      <el-checkbox v-if="postingCredit" v-model="creditTaxConfirmed">
        {{ $t('financeTax.creditTaxConfirmed') }}
      </el-checkbox>
      <el-form-item v-if="postingCredit" :label="$t('financeTax.recoveryMethod')">
        <el-select v-model="recoveryMethod" clearable :placeholder="$t('financeTax.apOnly')">
          <el-option value="REFUND" :label="$t('financeTax.recoveryMethods.REFUND')" />
          <el-option value="OFFSET" :label="$t('financeTax.recoveryMethods.OFFSET')" />
        </el-select>
      </el-form-item>
      <template v-if="postingCredit && recoveryMethod">
        <el-form-item :label="$t('financeTax.recoveryAccount')">
          <el-input v-model.trim="recoveryAccount" maxlength="32" />
        </el-form-item>
        <el-form-item :label="$t('financeTax.recoveryApproval')">
          <el-input v-model.trim="recoveryApproval" maxlength="128" />
        </el-form-item>
      </template>
    </el-form>
    <template #footer>
      <el-button @click="postDialog = false">{{ $t('common.cancel') }}</el-button>
      <el-button
        v-permission="'finance:tax:post'" type="primary" :disabled="!canPost" :loading="posting"
        @click="confirmPosting"
      >
        {{ $t('common.confirm') }}
      </el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="settlementDialog" :title="$t('financeTax.settleCredit')" width="min(540px, 96vw)" destroy-on-close>
    <el-form v-loading="loadingSettlementSources" label-position="top" @submit.prevent="confirmSettlement">
      <el-form-item v-if="settlementMethod === 'REFUND'" :label="$t('financeTax.refundBankLine')">
        <el-select v-model="settlementForm.bankLineId" filterable :no-data-text="$t('financeTax.noRefundLine')">
          <el-option
            v-for="line in refundLines" :key="line.id" :value="line.id"
            :label="`${line.externalKey} · ${line.txnDate} · ${line.amount} ${line.currencyCode} · ${line.counterparty ?? ''}`"
          />
        </el-select>
      </el-form-item>
      <template v-else>
        <el-form-item :label="$t('financeTax.offsetInvoice')">
          <el-select v-model="settlementForm.invoiceId" filterable :no-data-text="$t('financeTax.noOffsetInvoice')">
            <el-option
              v-for="balance in offsetBalances" :key="balance.id" :value="balance.invoiceId"
              :label="`${balance.invoiceId} · ${balance.outstandingAmount} ${balance.currencyCode}`"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('financeBank.amount')">
          <el-input v-model.trim="settlementForm.amount" maxlength="19" inputmode="decimal" />
        </el-form-item>
        <el-form-item :label="$t('financeTax.settlementDate')">
          <el-date-picker v-model="settlementForm.businessDate" type="date" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="$t('financeTax.settlementAction')">
          <el-input v-model.trim="settlementForm.actionId" maxlength="96" />
        </el-form-item>
      </template>
      <el-form-item :label="$t('financeTax.settlementEvidence')">
        <el-input v-model.trim="settlementForm.evidenceRef" maxlength="128" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="settling" @click="settlementDialog = false">{{ $t('common.cancel') }}</el-button>
      <el-button
        v-permission="'finance:tax:recover'" type="primary" :disabled="!canSettle || loadingSettlementSources"
        :loading="settling" @click="confirmSettlement"
      >
        {{ $t('common.confirm') }}
      </el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="invoiceDialog" :title="originalInvoice?.invoiceNo" width="min(680px, 96vw)">
    <template v-if="originalInvoice">
      <p>{{ $t('financePage.invoiceMatch.source', { invoice: originalInvoice.invoiceNo, po: originalInvoice.poId }) }}</p>
      <el-table :data="originalInvoice.lines" row-key="poLineId" border>
        <el-table-column prop="poLineId" :label="$t('financeTax.sourceLine')" min-width="150" />
        <el-table-column prop="quantity" :label="$t('financePage.invoiceMatch.quantity')" width="120" />
        <el-table-column prop="unitPrice" :label="$t('financePage.invoiceMatch.unitPrice')" width="120" />
      </el-table>
    </template>
  </el-dialog>

  <el-dialog v-model="voucherDialog" :title="voucher?.voucherNo" width="min(680px, 96vw)">
    <el-table v-if="voucher" :data="voucher.lines" row-key="lineNo" border>
      <el-table-column prop="accountCode" :label="$t('financeTax.accountCode')" width="120" />
      <el-table-column prop="accountName" :label="$t('financeTax.accountName')" min-width="140" />
      <el-table-column prop="debit" :label="$t('financePage.debit')" width="110" />
      <el-table-column prop="credit" :label="$t('financePage.credit')" width="110" />
    </el-table>
  </el-dialog>
</template>

<style scoped>
.tax-toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.tax-form {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 0 16px;
}

.tax-conflicts {
  margin-top: 12px;
}
</style>
