<script setup lang="ts">
/**
 * 财务客商台账：账期模板、三层继承账期规则、客商自定义汇率（单条 CRUD 与多行批量导入）与统一客商 360 抽屉入口。
 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createPartnerFxRate,
  createPaymentTerm,
  createSettlementRule,
  importPartnerFxRates,
  listPartnerFxRates,
  listPaymentTerms,
  listSettlementRules,
  updatePartnerFxRate,
  updatePaymentTerm,
  updateSettlementRule,
  type FinanceId,
  type PartnerFxRate,
  type PartnerFxRatePayload,
  type PaymentTerm,
  type SettlementRule,
} from '@/api/finance-credit'
import PartnerOverviewDrawer from '@/components/partner/PartnerOverviewDrawer.vue'

const { t } = useI18n()

const pageKey = 'finance-partner-manage'
const loading = ref(false)
const terms = ref<PaymentTerm[]>([])
const rules = ref<SettlementRule[]>([])
const rates = ref<PartnerFxRate[]>([])
const partnerIdInput = ref('')
const legalEntityFilter = ref('')
const drawerVisible = ref(false)
const drawerPartnerId = ref<FinanceId | null>(null)

const termDialog = ref(false)
const termSaving = ref(false)
const termEditingId = ref<FinanceId | null>(null)
const termForm = reactive({
  termCode: '',
  termName: '',
  settlementMode: 'CREDIT',
  calcBasis: 'INVOICE_DATE',
  netDays: 30,
  graceDays: 0,
  isDefault: 0,
  status: 1,
  version: 0,
})

const ruleDialog = ref(false)
const ruleSaving = ref(false)
const ruleEditingId = ref<FinanceId | null>(null)
const ruleForm = reactive({
  scopeLevel: 'PARTNER_ENTITY',
  legalEntityCode: 'LE-PILOT-01',
  partnerId: '',
  paymentTermCode: 'NET30',
  settlementMode: 'CREDIT',
  statementReviewerUserId: '',
  requireActiveContract: 0,
  overdueBlockEnabled: 1,
  status: 1,
  version: 0,
})

const fxDialog = ref(false)
const fxSaving = ref(false)
const fxEditingId = ref<FinanceId | null>(null)
const fxForm = reactive({
  legalEntityCode: 'LE-PILOT-01',
  partnerId: '',
  fromCurrency: 'USD',
  toCurrency: 'CNY',
  rate: '7.200000',
  effectiveFrom: '',
  effectiveTo: '',
  status: 1,
  version: 0,
})

const importDialog = ref(false)
const importSaving = ref(false)
const importRows = ref<PartnerFxRatePayload[]>([])

/** 构建默认汇率行。 */
function emptyFxRow(): PartnerFxRatePayload {
  return {
    legalEntityCode: 'LE-PILOT-01',
    partnerId: partnerIdInput.value.trim() || '0',
    fromCurrency: 'USD',
    toCurrency: 'CNY',
    rate: '7.200000',
    effectiveFrom: '',
    effectiveTo: '',
    status: 1,
  }
}

/** 加载账期、规则与汇率。 */
async function load() {
  loading.value = true
  try {
    const pid = partnerIdInput.value.trim()
    const le = legalEntityFilter.value.trim()
    const [termRes, ruleRes, rateRes] = await Promise.all([
      listPaymentTerms(),
      listSettlementRules(),
      listPartnerFxRates({
        partnerId: pid || undefined,
        legalEntityCode: le || undefined,
      }),
    ])
    terms.value = termRes.data.data ?? []
    rules.value = ruleRes.data.data ?? []
    rates.value = rateRes.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 打开统一客商 360。 */
function openPartner() {
  const pid = partnerIdInput.value.trim()
  if (!pid) {
    ElMessage.warning(t('financeCredit.partnerIdRequired'))
    return
  }
  drawerPartnerId.value = pid
  drawerVisible.value = true
}

/** 打开付款条件弹窗。 */
function openTerm(row?: PaymentTerm) {
  termEditingId.value = row?.id ?? null
  Object.assign(termForm, {
    termCode: row?.termCode ?? '',
    termName: row?.termName ?? '',
    settlementMode: row?.settlementMode ?? 'CREDIT',
    calcBasis: row?.calcBasis ?? 'INVOICE_DATE',
    netDays: row?.netDays ?? 30,
    graceDays: row?.graceDays ?? 0,
    isDefault: row?.isDefault ?? 0,
    status: row?.status ?? 1,
    version: row?.version ?? 0,
  })
  termDialog.value = true
}

/** 保存付款条件。 */
async function saveTerm() {
  termSaving.value = true
  try {
    if (termEditingId.value) {
      await updatePaymentTerm(termEditingId.value, { ...termForm })
      ElMessage.success(t('financeCredit.termUpdated'))
    } else {
      await createPaymentTerm({ ...termForm })
      ElMessage.success(t('financeCredit.termCreated'))
    }
    termDialog.value = false
    await load()
  } finally {
    termSaving.value = false
  }
}

/** 打开账期规则弹窗。 */
function openRule(row?: SettlementRule) {
  ruleEditingId.value = row?.id ?? null
  Object.assign(ruleForm, {
    scopeLevel: row?.scopeLevel ?? 'PARTNER_ENTITY',
    legalEntityCode: row?.legalEntityCode ?? 'LE-PILOT-01',
    partnerId: row?.partnerId !== undefined ? String(row.partnerId) : '0',
    paymentTermCode: row?.paymentTermCode ?? 'NET30',
    settlementMode: row?.settlementMode ?? 'CREDIT',
    statementReviewerUserId:
      row?.statementReviewerUserId !== undefined && row?.statementReviewerUserId !== null
        ? String(row.statementReviewerUserId)
        : '',
    requireActiveContract: row?.requireActiveContract ?? 0,
    overdueBlockEnabled: row?.overdueBlockEnabled ?? 1,
    status: row?.status ?? 1,
    version: row?.version ?? 0,
  })
  ruleDialog.value = true
}

/** 保存账期规则。 */
async function saveRule() {
  ruleSaving.value = true
  try {
    const payload = {
      scopeLevel: ruleForm.scopeLevel,
      legalEntityCode: ruleForm.legalEntityCode || undefined,
      partnerId: ruleForm.partnerId.trim() || '0',
      paymentTermCode: ruleForm.paymentTermCode,
      settlementMode: ruleForm.settlementMode,
      statementReviewerUserId: ruleForm.statementReviewerUserId.trim() || undefined,
      requireActiveContract: ruleForm.requireActiveContract,
      overdueBlockEnabled: ruleForm.overdueBlockEnabled,
      status: ruleForm.status,
      version: ruleForm.version,
    }
    if (ruleEditingId.value) {
      await updateSettlementRule(ruleEditingId.value, payload)
      ElMessage.success(t('financeCredit.ruleUpdated'))
    } else {
      await createSettlementRule(payload)
      ElMessage.success(t('financeCredit.ruleCreated'))
    }
    ruleDialog.value = false
    await load()
  } finally {
    ruleSaving.value = false
  }
}

/** 打开单条汇率弹窗。 */
function openFx(row?: PartnerFxRate) {
  fxEditingId.value = row?.id ?? null
  Object.assign(fxForm, {
    legalEntityCode: row?.legalEntityCode ?? 'LE-PILOT-01',
    partnerId: row?.partnerId !== undefined ? String(row.partnerId) : partnerIdInput.value.trim() || '0',
    fromCurrency: row?.fromCurrency ?? 'USD',
    toCurrency: row?.toCurrency ?? 'CNY',
    rate: row?.rate ?? '7.200000',
    effectiveFrom: row?.effectiveFrom ?? '',
    effectiveTo: row?.effectiveTo ?? '',
    status: row?.status ?? 1,
    version: row?.version ?? 0,
  })
  fxDialog.value = true
}

/** 保存单条汇率。 */
async function saveFx() {
  if (!fxForm.effectiveFrom || !fxForm.effectiveTo) {
    ElMessage.warning(t('financeCredit.effectiveRangeRequired'))
    return
  }
  fxSaving.value = true
  try {
    const payload: PartnerFxRatePayload = {
      legalEntityCode: fxForm.legalEntityCode,
      partnerId: fxForm.partnerId.trim() || '0',
      fromCurrency: fxForm.fromCurrency.trim().toUpperCase(),
      toCurrency: fxForm.toCurrency.trim().toUpperCase(),
      rate: fxForm.rate.trim(),
      effectiveFrom: fxForm.effectiveFrom,
      effectiveTo: fxForm.effectiveTo,
      status: fxForm.status,
      version: fxForm.version,
    }
    if (fxEditingId.value) {
      await updatePartnerFxRate(fxEditingId.value, payload)
    } else {
      await createPartnerFxRate(payload)
    }
    ElMessage.success(t('financeCredit.fxSaved'))
    fxDialog.value = false
    await load()
  } finally {
    fxSaving.value = false
  }
}

/** 打开多行批量导入弹窗。 */
function openImport() {
  importRows.value = [emptyFxRow()]
  importDialog.value = true
}

/** 提交多行客商自定义汇率导入。 */
async function submitImport() {
  if (importRows.value.some((row) => !row.effectiveFrom || !row.effectiveTo)) {
    ElMessage.warning(t('financeCredit.effectiveRangeRequired'))
    return
  }
  importSaving.value = true
  try {
    await importPartnerFxRates(importRows.value)
    ElMessage.success(t('financeCredit.fxImported'))
    importDialog.value = false
    await load()
  } finally {
    importSaving.value = false
  }
}

onMounted(load)
</script>

<template>
  <el-card shadow="never" :data-page-key="pageKey">
    <template #header>
      <div class="page-header">
        <span>{{ t('financeCredit.partnerFinanceTitle') }}</span>
        <div class="partner-query">
          <el-input
            v-model="partnerIdInput"
            :placeholder="t('financeCredit.partnerIdPlaceholder')"
            clearable
            style="width: 150px"
            @keyup.enter="load"
          />
          <el-input
            v-model="legalEntityFilter"
            :placeholder="t('financeCredit.legalEntity')"
            clearable
            style="width: 140px"
            @keyup.enter="load"
          />
          <el-button @click="load">{{ t('common.search') }}</el-button>
          <el-button type="primary" @click="openPartner">{{ t('financeCredit.openPartner360') }}</el-button>
        </div>
      </div>
    </template>

    <el-tabs v-loading="loading">
      <el-tab-pane :label="t('financeCredit.tabPaymentTerms')">
        <div class="toolbar">
          <el-button v-permission="'finance:payment-term:manage'" type="primary" @click="openTerm()">
            {{ t('financeCredit.createTerm') }}
          </el-button>
        </div>
        <el-table :data="terms" border>
          <el-table-column prop="termCode" :label="t('financeCredit.termCode')" width="120" />
          <el-table-column prop="termName" :label="t('financeCredit.termName')" min-width="160" />
          <el-table-column prop="settlementMode" :label="t('financeCredit.settlementMode')" width="110" />
          <el-table-column prop="calcBasis" :label="t('financeCredit.calcBasis')" width="140" />
          <el-table-column prop="netDays" :label="t('financeCredit.netDays')" width="110" />
          <el-table-column prop="graceDays" :label="t('financeCredit.graceDays')" width="96" />
          <el-table-column :label="t('partnerMdm.isDefault')" width="80">
            <template #default="{ row }">{{ row.isDefault === 1 ? t('partnerMdm.yes') : t('partnerMdm.no') }}</template>
          </el-table-column>
          <el-table-column :label="t('common.actions')" width="90" fixed="right">
            <template #default="{ row }">
              <el-button
                v-permission="'finance:payment-term:manage'"
                link
                type="primary"
                @click="openTerm(row)"
              >
                {{ t('common.edit') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane :label="t('financeCredit.tabSettlementRules')">
        <div class="toolbar">
          <el-button v-permission="'finance:payment-term:manage'" type="primary" @click="openRule()">
            {{ t('financeCredit.createRule') }}
          </el-button>
        </div>
        <el-table :data="rules" border>
          <el-table-column prop="scopeLevel" :label="t('financeCredit.scopeLevel')" width="150" />
          <el-table-column prop="legalEntityCode" :label="t('financeCredit.legalEntity')" width="130" />
          <el-table-column prop="partnerId" :label="t('partnerMdm.partnerId')" width="110" />
          <el-table-column prop="paymentTermCode" :label="t('financeCredit.paymentTerm')" width="120" />
          <el-table-column prop="settlementMode" :label="t('financeCredit.settlementMode')" width="110" />
          <el-table-column :label="t('financeCredit.overdueBlock')" width="110">
            <template #default="{ row }">
              {{ row.overdueBlockEnabled === 1 ? t('financeCredit.enabledOn') : t('financeCredit.enabledOff') }}
            </template>
          </el-table-column>
          <el-table-column :label="t('common.actions')" width="90" fixed="right">
            <template #default="{ row }">
              <el-button
                v-permission="'finance:payment-term:manage'"
                link
                type="primary"
                @click="openRule(row)"
              >
                {{ t('common.edit') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane :label="t('financeCredit.tabPartnerFx')">
        <div class="toolbar">
          <el-button v-permission="'finance:partner-fx:manage'" type="primary" @click="openFx()">
            {{ t('financeCredit.createFx') }}
          </el-button>
          <el-button v-permission="'finance:partner-fx:import'" @click="openImport">
            {{ t('financeCredit.importFx') }}
          </el-button>
        </div>
        <el-table :data="rates" border>
          <el-table-column prop="legalEntityCode" :label="t('financeCredit.legalEntity')" width="130" />
          <el-table-column prop="partnerId" :label="t('partnerMdm.partnerId')" width="110" />
          <el-table-column prop="fromCurrency" :label="t('financeCredit.fromCurrency')" width="96" />
          <el-table-column prop="toCurrency" :label="t('financeCredit.toCurrency')" width="96" />
          <el-table-column prop="rate" :label="t('financeCredit.rate')" width="120" />
          <el-table-column prop="effectiveFrom" :label="t('financeCredit.effectiveFrom')" width="120" />
          <el-table-column prop="effectiveTo" :label="t('financeCredit.effectiveTo')" width="120" />
          <el-table-column :label="t('common.actions')" width="90" fixed="right">
            <template #default="{ row }">
              <el-button
                v-permission="'finance:partner-fx:manage'"
                link
                type="primary"
                @click="openFx(row)"
              >
                {{ t('common.edit') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <PartnerOverviewDrawer v-model="drawerVisible" :partner-id="drawerPartnerId" />

    <el-dialog
      v-model="termDialog"
      :title="termEditingId ? t('financeCredit.editTerm') : t('financeCredit.createTerm')"
      width="480px"
    >
      <el-form label-width="120px">
        <el-form-item :label="t('financeCredit.termCode')">
          <el-input v-model="termForm.termCode" :disabled="Boolean(termEditingId)" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.termName')">
          <el-input v-model="termForm.termName" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.settlementMode')">
          <el-select v-model="termForm.settlementMode" style="width: 180px">
            <el-option :label="t('financeCredit.modeCredit')" value="CREDIT" />
            <el-option :label="t('financeCredit.modePrepaid')" value="PREPAID" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('financeCredit.calcBasis')">
          <el-select v-model="termForm.calcBasis" style="width: 180px">
            <el-option :label="t('financeCredit.basisInvoiceDate')" value="INVOICE_DATE" />
            <el-option :label="t('financeCredit.basisMonthEnd')" value="MONTH_END" />
            <el-option :label="t('financeCredit.basisStatementDate')" value="STATEMENT_DATE" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('financeCredit.netDays')">
          <el-input-number v-model="termForm.netDays" :min="0" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.graceDays')">
          <el-input-number v-model="termForm.graceDays" :min="0" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.defaultTemplate')">
          <el-switch v-model="termForm.isDefault" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="termDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="termSaving" @click="saveTerm">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="ruleDialog"
      :title="ruleEditingId ? t('financeCredit.editRule') : t('financeCredit.createRule')"
      width="520px"
    >
      <el-form label-width="130px">
        <el-form-item :label="t('financeCredit.scopeLevel')">
          <el-select v-model="ruleForm.scopeLevel" style="width: 220px">
            <el-option :label="t('financeCredit.scopeEntityDefault')" value="ENTITY_DEFAULT" />
            <el-option :label="t('financeCredit.scopePartnerDefault')" value="PARTNER_DEFAULT" />
            <el-option :label="t('financeCredit.scopePartnerEntity')" value="PARTNER_ENTITY" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('financeCredit.legalEntity')">
          <el-input v-model="ruleForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.partnerId')">
          <el-input v-model="ruleForm.partnerId" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.paymentTerm')">
          <el-input v-model="ruleForm.paymentTermCode" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.statementReviewer')">
          <el-input v-model="ruleForm.statementReviewerUserId" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.overdueBlock')">
          <el-switch v-model="ruleForm.overdueBlockEnabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ruleDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="ruleSaving" @click="saveRule">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="fxDialog"
      :title="fxEditingId ? t('financeCredit.editFx') : t('financeCredit.createFx')"
      width="520px"
    >
      <el-form label-width="120px">
        <el-form-item :label="t('financeCredit.legalEntity')">
          <el-input v-model="fxForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.partnerId')">
          <el-input v-model="fxForm.partnerId" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.currencyPair')">
          <el-input v-model="fxForm.fromCurrency" maxlength="3" style="width: 90px" />
          <span class="currency-sep">→</span>
          <el-input v-model="fxForm.toCurrency" maxlength="3" style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.rate')">
          <el-input v-model="fxForm.rate" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.effectiveFrom')">
          <el-date-picker
            v-model="fxForm.effectiveFrom"
            type="date"
            value-format="YYYY-MM-DD"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('financeCredit.effectiveTo')">
          <el-date-picker
            v-model="fxForm.effectiveTo"
            type="date"
            value-format="YYYY-MM-DD"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="fxDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="fxSaving" @click="saveFx">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importDialog" :title="t('financeCredit.importFxTitle')" width="840px">
      <div class="toolbar">
        <el-button size="small" @click="importRows.push(emptyFxRow())">
          {{ t('financeCredit.importAddRow') }}
        </el-button>
      </div>
      <el-table :data="importRows" border size="small">
        <el-table-column :label="t('financeCredit.legalEntity')" width="120">
          <template #default="{ row }"><el-input v-model="row.legalEntityCode" size="small" /></template>
        </el-table-column>
        <el-table-column :label="t('partnerMdm.partnerId')" width="100">
          <template #default="{ row }"><el-input v-model="row.partnerId" size="small" /></template>
        </el-table-column>
        <el-table-column :label="t('financeCredit.fromCurrency')" width="80">
          <template #default="{ row }"><el-input v-model="row.fromCurrency" maxlength="3" size="small" /></template>
        </el-table-column>
        <el-table-column :label="t('financeCredit.toCurrency')" width="80">
          <template #default="{ row }"><el-input v-model="row.toCurrency" maxlength="3" size="small" /></template>
        </el-table-column>
        <el-table-column :label="t('financeCredit.rate')" width="110">
          <template #default="{ row }"><el-input v-model="row.rate" size="small" /></template>
        </el-table-column>
        <el-table-column :label="t('financeCredit.effectiveFrom')" width="140">
          <template #default="{ row }">
            <el-date-picker
              v-model="row.effectiveFrom"
              type="date"
              size="small"
              value-format="YYYY-MM-DD"
              style="width: 120px"
            />
          </template>
        </el-table-column>
        <el-table-column :label="t('financeCredit.effectiveTo')" width="140">
          <template #default="{ row }">
            <el-date-picker
              v-model="row.effectiveTo"
              type="date"
              size="small"
              value-format="YYYY-MM-DD"
              style="width: 120px"
            />
          </template>
        </el-table-column>
        <el-table-column :label="t('common.actions')" width="68">
          <template #default="{ $index }">
            <el-button
              link
              type="danger"
              :disabled="importRows.length <= 1"
              @click="importRows.splice($index, 1)"
            >
              {{ t('common.delete') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="importDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="importSaving" @click="submitImport">
          {{ t('financeCredit.importFx') }}
        </el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<style scoped lang="scss">
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.partner-query {
  display: flex;
  gap: 8px;
}

.toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.currency-sep {
  margin: 0 8px;
}
</style>
