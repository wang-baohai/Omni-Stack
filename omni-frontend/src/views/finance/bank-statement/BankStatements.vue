<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useI18n } from 'vue-i18n'
import {
  bindBankStatementAccount, discardBankStatementDifference, getBankCashCandidates, getBankStatementAccount,
  getBankStatementBlockers, importBankStatement, listBankStatementBatches, matchBankStatementLine,
  unmatchBankStatementLine, type BankCashCandidate, type BankStatementAccount, type BankStatementBatch,
  type BankStatementLine,
} from '@/api/finance'

const { t } = useI18n()
const account = ref<BankStatementAccount>()
const batches = ref<BankStatementBatch[]>([])
const selectedBatchId = ref('')
const selectedBatch = computed(() => batches.value.find(batch => batch.id === selectedBatchId.value))
const period = ref('')
const blockers = ref({ unmatched: 0, differences: 0 })
const busy = ref(false)
const configuring = ref(false)
const uploading = ref(false)
const matching = ref(false)
const dismissing = ref(false)
const accountForm = reactive({ accountCode: '', accountReference: '', approvalReference: '' })
const uploadForm = reactive({ key: '', openingBalance: '', closingBalance: '' })
const file = ref<File>()
const activeLine = ref<BankStatementLine>()
const candidates = ref<BankCashCandidate[]>([])
const candidateId = ref('')
const matchAction = ref('')
const resolution = ref('')

function key() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return 'BANK-' + Array.from(bytes, part => part.toString(16).padStart(2, '0')).join('')
}

async function refreshBlockers() {
  blockers.value = (await getBankStatementBlockers(period.value || undefined)).data.data
}

async function refresh() {
  const [accountResult, batchResult] = await Promise.all([getBankStatementAccount(), listBankStatementBatches(), refreshBlockers()])
  account.value = accountResult.data.data
  batches.value = batchResult.data.data
  if (!selectedBatch.value) selectedBatchId.value = batches.value[0]?.id ?? ''
}

async function bind() {
  busy.value = true
  try {
    account.value = (await bindBankStatementAccount(accountForm)).data.data
    configuring.value = false
  } finally {
    busy.value = false
  }
}

function openUpload() {
  uploadForm.key = key()
  uploadForm.openingBalance = ''
  uploadForm.closingBalance = ''
  file.value = undefined
  uploading.value = true
}

function pickFile(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0]
}

async function upload() {
  if (!file.value || !account.value?.accountCode) return
  busy.value = true
  try {
    let csv: string
    try {
      csv = new TextDecoder('utf-8', { fatal: true, ignoreBOM: true }).decode(await file.value.arrayBuffer())
    } catch {
      ElMessage.error(t('financeBank.invalidEncoding'))
      return
    }
    const response = await importBankStatement({
      batchKey: uploadForm.key, accountCode: account.value.accountCode,
      legalEntityCode: account.value.legalEntityCode, fileName: file.value.name, csv,
      openingBalance: uploadForm.openingBalance, closingBalance: uploadForm.closingBalance,
    })
    selectedBatchId.value = response.data.data.id
    uploading.value = false
    await refresh()
  } finally {
    busy.value = false
  }
}

async function openMatch(line: BankStatementLine) {
  activeLine.value = line
  candidates.value = (await getBankCashCandidates(line.id)).data.data
  candidateId.value = candidates.value[0]?.matchedId ?? ''
  matchAction.value = key()
  matching.value = true
}

async function match() {
  const candidate = candidates.value.find(item => item.matchedId === candidateId.value)
  if (!activeLine.value || !candidate) return
  busy.value = true
  try {
    await matchBankStatementLine(activeLine.value.id,
      { actionId: matchAction.value, matchType: candidate.matchType, matchedId: candidate.matchedId })
    matching.value = false
    await refresh()
  } finally {
    busy.value = false
  }
}

async function unmatch(line: BankStatementLine) {
  const confirmed = await ElMessageBox.confirm(t('financeBank.unmatchConfirm'), t('financeBank.unmatch'))
    .then(() => true, () => false)
  if (!confirmed) return
  await unmatchBankStatementLine(line.id)
  await refresh()
}

async function discard() {
  if (!selectedBatch.value) return
  busy.value = true
  try {
    await discardBankStatementDifference(selectedBatch.value.id, resolution.value.trim())
    dismissing.value = false
    await refresh()
  } finally {
    busy.value = false
  }
}

onMounted(refresh)
</script>

<template>
  <div class="bank-statements">
    <el-space wrap>
      <el-button
        v-if="account && !account.accountCode"
        v-permission="'finance:bank:configure'"
        type="primary"
        @click="configuring = true"
      >
        {{ $t('financeBank.bind') }}
      </el-button>
      <el-button
        v-if="account?.accountCode"
        v-permission="'finance:bank:import'"
        type="primary"
        @click="openUpload"
      >
        {{ $t('financeBank.upload') }}
      </el-button>
      <el-button @click="refresh">{{ $t('common.refresh') }}</el-button>
      <el-tag v-if="account?.accountCode">{{ account.accountCode }} · {{ account.accountReference }} · {{ account.currencyCode }}</el-tag>
      <el-date-picker
        v-model="period" type="month" value-format="YYYY-MM" :placeholder="$t('financeBank.cutoff')"
        @change="refreshBlockers"
      />
      <el-tag type="warning">{{ $t('financeBank.unmatched', { count: blockers.unmatched }) }}</el-tag>
      <el-tag type="danger">{{ $t('financeBank.differences', { count: blockers.differences }) }}</el-tag>
    </el-space>

    <el-table :data="batches" row-key="id" border>
      <el-table-column prop="batchKey" :label="$t('financeBank.batch')" min-width="170" />
      <el-table-column :label="$t('financeBank.status')" min-width="95">
        <template #default="{ row }">{{ $t(`financeBank.states.${row.status}`) }}</template>
      </el-table-column>
      <el-table-column prop="openingBalance" :label="$t('financeBank.opening')" min-width="110" />
      <el-table-column prop="closingBalance" :label="$t('financeBank.closing')" min-width="110" />
      <el-table-column prop="rowCount" :label="$t('financeBank.rows')" min-width="88" />
      <el-table-column prop="duplicateCount" :label="$t('financeBank.duplicates')" min-width="88" />
      <el-table-column :label="$t('common.actions')" width="105">
        <template #default="{ row }">
          <el-button link type="primary" @click="selectedBatchId = row.id">{{ $t('financeBank.details') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <template v-if="selectedBatch">
      <el-space wrap>
        <strong>{{ selectedBatch.batchKey }}</strong>
        <span v-if="selectedBatch.fromDate">{{ selectedBatch.fromDate }} – {{ selectedBatch.throughDate }}</span>
        <span v-if="selectedBatch.differenceReason">{{ selectedBatch.differenceReason }}</span>
        <span v-if="selectedBatch.resolutionReference">{{ selectedBatch.resolutionReference }}</span>
        <el-button
          v-if="selectedBatch.status === 'DIFFERENCE'" v-permission="'finance:bank:match'" size="small"
          @click="resolution = ''; dismissing = true"
        >
          {{ $t('financeBank.discard') }}
        </el-button>
      </el-space>
      <el-table :data="selectedBatch.lines" row-key="id" border>
        <el-table-column prop="externalKey" :label="$t('financeBank.reference')" min-width="165" />
        <el-table-column prop="txnDate" :label="$t('financeBank.date')" min-width="110" />
        <el-table-column :label="$t('financeBank.direction')" min-width="70">
          <template #default="{ row }">{{ $t(`financeBank.states.${row.direction}`) }}</template>
        </el-table-column>
        <el-table-column prop="amount" :label="$t('financeBank.amount')" min-width="85" />
        <el-table-column :label="$t('financeBank.status')" min-width="102">
          <template #default="{ row }">{{ $t(`financeBank.states.${row.status}`) }}</template>
        </el-table-column>
        <el-table-column prop="matchedId" :label="$t('financeBank.cashAction')" min-width="172" />
        <el-table-column :label="$t('common.actions')" min-width="122">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'UNMATCHED'" v-permission="'finance:bank:match'" link type="primary"
              @click="openMatch(row)"
            >
              {{ $t('financeBank.match') }}
            </el-button>
            <el-button
              v-if="row.status === 'MATCHED'" v-permission="'finance:bank:match'" link
              @click="unmatch(row)"
            >
              {{ $t('financeBank.unmatch') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </template>

    <el-dialog v-model="configuring" :title="$t('financeBank.bind')" width="540px">
      <el-form label-position="top" @submit.prevent="bind">
        <el-form-item :label="$t('financeBank.accountCode')">
          <el-input v-model.trim="accountForm.accountCode" maxlength="32" />
        </el-form-item>
        <el-form-item :label="$t('financeBank.accountReference')">
          <el-input v-model.trim="accountForm.accountReference" maxlength="64" />
        </el-form-item>
        <el-form-item :label="$t('financeBank.approvalReference')">
          <el-input v-model.trim="accountForm.approvalReference" maxlength="128" />
        </el-form-item>
        <el-button
          v-permission="'finance:bank:configure'" native-type="submit" type="primary" :loading="busy"
          :disabled="!accountForm.accountCode || !accountForm.accountReference || !accountForm.approvalReference"
        >
          {{ $t('common.confirm') }}
        </el-button>
      </el-form>
    </el-dialog>

    <el-dialog v-model="uploading" :title="$t('financeBank.upload')" width="540px" destroy-on-close>
      <el-form label-position="top" @submit.prevent="upload">
        <el-form-item :label="$t('financeBank.csv')">
          <input type="file" accept=".csv,text/csv" :aria-label="$t('financeBank.csv')" @change="pickFile" />
        </el-form-item>
        <el-form-item :label="$t('financeBank.opening')">
          <el-input v-model.trim="uploadForm.openingBalance" inputmode="decimal" maxlength="21" />
        </el-form-item>
        <el-form-item :label="$t('financeBank.closing')">
          <el-input v-model.trim="uploadForm.closingBalance" inputmode="decimal" maxlength="21" />
        </el-form-item>
        <el-button
          v-permission="'finance:bank:import'" native-type="submit" type="primary" :loading="busy"
          :disabled="!file || !uploadForm.openingBalance || !uploadForm.closingBalance"
        >
          {{ $t('common.confirm') }}
        </el-button>
      </el-form>
    </el-dialog>

    <el-dialog v-model="matching" :title="$t('financeBank.match')" width="540px">
      <el-form label-position="top" @submit.prevent="match">
        <el-form-item :label="$t('financeBank.cashAction')">
          <el-select v-model="candidateId" style="width: 100%">
            <el-option
              v-for="item in candidates" :key="item.matchedId" :value="item.matchedId"
              :label="`${item.referenceNo} · ${item.businessDate} · ${item.voucherId}`"
            />
          </el-select>
        </el-form-item>
        <el-button v-permission="'finance:bank:match'" native-type="submit" type="primary" :loading="busy" :disabled="!candidateId">
          {{ $t('common.confirm') }}
        </el-button>
      </el-form>
    </el-dialog>

    <el-dialog v-model="dismissing" :title="$t('financeBank.discard')" width="540px">
      <el-form label-position="top" @submit.prevent="discard">
        <el-form-item :label="$t('financeBank.approvalReference')">
          <el-input v-model.trim="resolution" maxlength="128" />
        </el-form-item>
        <el-button v-permission="'finance:bank:match'" native-type="submit" type="primary" :disabled="!resolution" :loading="busy">
          {{ $t('common.confirm') }}
        </el-button>
      </el-form>
    </el-dialog>
  </div>
</template>

<style scoped>
.bank-statements {
  display: grid;
  gap: 16px;
}
</style>
