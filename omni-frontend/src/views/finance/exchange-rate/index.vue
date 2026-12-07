<script setup lang="ts">
/** 外币汇率参照数据治理页：按账簿查询并登记外币折算汇率快照。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  listExchangeRates,
  listFinanceBooks,
  saveExchangeRate,
  type ExchangeRateView,
  type FinanceBookView,
} from '@/api/finance'

const { t } = useI18n()

const loading = ref(false)
const submitting = ref(false)
const books = ref<FinanceBookView[]>([])
const rates = ref<ExchangeRateView[]>([])
const selectedLedgerCode = ref('')

const dialogVisible = ref(false)
const form = reactive({
  ledgerCode: '',
  fromCurrency: 'USD',
  toCurrency: 'CNY',
  rateDate: new Date().toISOString().slice(0, 10),
  rateValue: '7.200000',
})

/** 加载账簿与汇率列表。 */
async function loadData() {
  loading.value = true
  try {
    const [booksResp, ratesResp] = await Promise.all([
      listFinanceBooks(),
      listExchangeRates(selectedLedgerCode.value || undefined),
    ])
    books.value = booksResp.data.data ?? []
    rates.value = ratesResp.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 仅刷新汇率列表。 */
async function loadRates() {
  loading.value = true
  try {
    const response = await listExchangeRates(selectedLedgerCode.value || undefined)
    rates.value = response.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 打开登记汇率弹窗。 */
function openSaveDialog() {
  form.ledgerCode = selectedLedgerCode.value
  form.fromCurrency = 'USD'
  form.toCurrency = 'CNY'
  form.rateDate = new Date().toISOString().slice(0, 10)
  form.rateValue = ''
  dialogVisible.value = true
}

/** 提交汇率快照。 */
async function submitRate() {
  const from = form.fromCurrency.trim().toUpperCase()
  const to = form.toCurrency.trim().toUpperCase()
  const rateNum = Number(form.rateValue)
  if (!/^[A-Z]{3}$/.test(from) || !/^[A-Z]{3}$/.test(to) || !form.rateDate || !(rateNum > 0)) {
    ElMessage.warning(t('finance.exchangeRatePage.requiredFields'))
    return
  }
  submitting.value = true
  try {
    await saveExchangeRate({
      ledgerCode: form.ledgerCode.trim() || undefined,
      fromCurrency: from,
      toCurrency: to,
      rateDate: form.rateDate,
      rateValue: form.rateValue.trim(),
    })
    ElMessage.success(t('finance.exchangeRatePage.rateSaved'))
    dialogVisible.value = false
    await loadRates()
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div class="finance-exchange-rate-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('finance.exchangeRatePage.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('finance.exchangeRatePage.desc') }}</p>
      </div>
      <div class="omni-page-header__actions">
        <el-button
          v-permission="'finance:invoice:create'"
          type="primary"
          @click="openSaveDialog"
        >
          {{ t('finance.exchangeRatePage.saveRate') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="loadRates">
        <el-form-item :label="t('finance.exchangeRatePage.ledgerCode')">
          <el-select v-model="selectedLedgerCode" style="width: 220px" @change="loadRates">
            <el-option :label="t('finance.exchangeRatePage.allLedgers')" value="" />
            <el-option
              v-for="book in books"
              :key="book.ledgerCode"
              :label="`${book.ledgerCode} (${book.baseCurrency})`"
              :value="book.ledgerCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">
            {{ t('common.search') }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rates" border stripe>
        <el-table-column prop="ledgerCode" :label="t('finance.exchangeRatePage.ledgerCode')" min-width="150" />
        <el-table-column prop="fromCurrency" :label="t('finance.exchangeRatePage.fromCurrency')" width="130" />
        <el-table-column prop="toCurrency" :label="t('finance.exchangeRatePage.toCurrency')" width="130" />
        <el-table-column prop="rateDate" :label="t('finance.exchangeRatePage.rateDate')" width="150" />
        <el-table-column prop="rateValue" :label="t('finance.exchangeRatePage.rateValue')" min-width="160" />
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="t('finance.exchangeRatePage.saveRate')" width="480px">
      <el-form label-width="120px">
        <el-form-item :label="t('finance.exchangeRatePage.ledgerCode')">
          <el-select v-model="form.ledgerCode" clearable style="width: 100%">
            <el-option
              v-for="book in books"
              :key="book.ledgerCode"
              :label="`${book.ledgerCode} (${book.baseCurrency})`"
              :value="book.ledgerCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('finance.exchangeRatePage.fromCurrency')" required>
          <el-input v-model="form.fromCurrency" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('finance.exchangeRatePage.toCurrency')" required>
          <el-input v-model="form.toCurrency" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('finance.exchangeRatePage.rateDate')" required>
          <el-date-picker
            v-model="form.rateDate"
            type="date"
            value-format="YYYY-MM-DD"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('finance.exchangeRatePage.rateValue')" required>
          <el-input v-model="form.rateValue" maxlength="20" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitRate">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.finance-exchange-rate-page {
  display: grid;
  gap: 16px;
}
</style>
