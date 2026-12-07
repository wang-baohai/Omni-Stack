<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  getVoucherDetail,
  listStatementEntries,
  type AccountBalanceView,
  type FinancialReportView,
  type FinancialStatement,
  type StatementEntryView,
  type VoucherDetail,
} from '@/api/finance'
import { usePermissionStore } from '@/stores/permission'
import type { PageResult } from '@/types/api'

const props = defineProps<{ report: FinancialReportView }>()
const permissions = usePermissionStore()
const activeStatement = ref<FinancialStatement>('BALANCE_SHEET')
const showsIncome = computed(() => activeStatement.value === 'INCOME_STATEMENT')
const rows = computed(() => showsIncome.value ? props.report.incomeStatement : props.report.balanceSheet)

const entryPage = ref<PageResult<StatementEntryView>>()
const entrySelection = ref<{ account: AccountBalanceView; statement: FinancialStatement }>()
const entriesOpen = ref(false)
const entriesLoading = ref(false)
const voucherOpen = ref(false)
const voucher = ref<VoucherDetail>()
let entryVersion = 0

async function loadEntries(page: number) {
  const selection = entrySelection.value
  if (!selection) return
  const version = ++entryVersion
  entriesLoading.value = true
  try {
    const response = await listStatementEntries({
      periodCode: props.report.periodCode,
      accountCode: selection.account.accountCode,
      statement: selection.statement,
      page,
      size: 20,
    })
    if (version !== entryVersion) return
    const result = response.data.data
    entryPage.value = {
      records: result.records, total: Number(result.total), size: Number(result.size),
      current: Number(result.current), pages: Number(result.pages),
    }
  } finally {
    if (version === entryVersion) entriesLoading.value = false
  }
}

async function openEntries(account: AccountBalanceView) {
  entrySelection.value = { account, statement: activeStatement.value }
  entryPage.value = undefined
  entriesOpen.value = true
  await loadEntries(1)
}

async function openVoucher(id: string) {
  voucher.value = (await getVoucherDetail(id)).data.data
  voucherOpen.value = true
}
</script>

<template>
  <section class="financial-statements" aria-labelledby="financial-statements-heading">
    <header class="statement-heading">
      <h3 id="financial-statements-heading">{{ $t('financeStatements.title') }}</h3>
      <span>{{ report.ledgerCode }} / {{ report.legalEntityCode }} / {{ report.currencyCode }}</span>
      <span>{{ $t('financeStatements.asOf') }} {{ report.asOfDate }}</span>
      <el-tag :type="report.periodStatus === 'CLOSED' ? 'success' : 'info'">
        {{ $t(`financeStatements.status.${report.periodStatus}`) }}
      </el-tag>
    </header>

    <el-tabs v-model="activeStatement">
      <el-tab-pane name="BALANCE_SHEET" :label="$t('financeStatements.balanceSheet')" />
      <el-tab-pane name="INCOME_STATEMENT" :label="$t('financeStatements.incomeStatement')" />
    </el-tabs>

    <el-descriptions v-if="showsIncome" :column="3" border>
      <el-descriptions-item :label="$t('financeStatements.revenue')">{{ report.revenue }}</el-descriptions-item>
      <el-descriptions-item :label="$t('financeStatements.expense')">{{ report.expense }}</el-descriptions-item>
      <el-descriptions-item :label="$t('financeStatements.profit')">{{ report.grossProfit }}</el-descriptions-item>
    </el-descriptions>
    <el-descriptions v-else :column="3" border>
      <el-descriptions-item :label="$t('financeStatements.totalAssets')">{{ report.totalAssets }}</el-descriptions-item>
      <el-descriptions-item :label="$t('financeStatements.totalLiabilitiesEquity')">
        {{ report.totalLiabilitiesEquity }}
      </el-descriptions-item>
      <el-descriptions-item v-if="report.unclosedProfit !== '0.00'" :label="$t('financeStatements.unclosedProfit')">
        {{ report.unclosedProfit }}
      </el-descriptions-item>
    </el-descriptions>

    <el-table :data="rows" row-key="accountCode" border>
      <el-table-column prop="accountCode" :label="$t('financeTax.accountCode')" min-width="100" />
      <el-table-column :label="$t('financeTax.accountName')" min-width="150">
        <template #default="{ row }">
          <el-button v-permission="'finance:report:read'" link type="primary" @click="openEntries(row)">
            {{ row.accountName }}
          </el-button>
        </template>
      </el-table-column>
      <el-table-column :label="$t('financeStatements.accountType')" min-width="100">
        <template #default="{ row }">{{ $t(`financeStatements.accountTypes.${row.accountType}`) }}</template>
      </el-table-column>
      <el-table-column prop="balance" :label="$t('financeStatements.balance')" min-width="120" align="right" />
    </el-table>

    <el-drawer
      v-model="entriesOpen" :title="`${entrySelection?.account.accountCode ?? ''} ${entrySelection?.account.accountName ?? ''}`"
      size="min(960px, 100vw)"
    >
      <el-table v-loading="entriesLoading" :data="entryPage?.records ?? []" border>
        <el-table-column prop="voucherDate" :label="$t('financeStatements.voucherDate')" min-width="110" />
        <el-table-column :label="$t('financePage.voucherNo')" min-width="170">
          <template #default="{ row }">
            <el-button
              v-if="permissions.hasPermission('finance:voucher:list')" v-permission="'finance:voucher:list'"
              link type="primary" @click="openVoucher(row.voucherId)"
            >
              {{ row.voucherNo }}
            </el-button>
            <span v-else>{{ row.voucherNo }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('manufacturingPage.source')" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">{{ row.sourceDocumentId ?? row.sourceActionId }}</template>
        </el-table-column>
        <el-table-column prop="debit" :label="$t('financePage.debit')" min-width="90" align="right" />
        <el-table-column prop="credit" :label="$t('financePage.credit')" min-width="90" align="right" />
      </el-table>
      <el-pagination
        v-if="entryPage && entryPage.pages > 1" layout="prev, pager, next" :total="entryPage.total"
        :page-size="entryPage.size" :current-page="entryPage.current" @current-change="loadEntries"
      />
    </el-drawer>

    <el-dialog v-model="voucherOpen" :title="voucher?.voucherNo" width="min(720px, 96vw)">
      <el-table v-if="voucher" :data="voucher.lines" row-key="lineNo" border>
        <el-table-column prop="accountCode" :label="$t('financeTax.accountCode')" min-width="100" />
        <el-table-column prop="accountName" :label="$t('financeTax.accountName')" min-width="155" />
        <el-table-column prop="debit" :label="$t('financePage.debit')" min-width="90" align="right" />
        <el-table-column prop="credit" :label="$t('financePage.credit')" min-width="90" align="right" />
      </el-table>
    </el-dialog>
  </section>
</template>

<style scoped>
.financial-statements {
  display: grid;
  gap: 12px;
  min-width: 0;
}

.statement-heading {
  display: flex;
  align-items: center;
  gap: 8px 16px;
  flex-wrap: wrap;
}

.statement-heading h3 {
  margin: 0;
}

.statement-heading span {
  color: var(--el-text-color-regular);
}
</style>
