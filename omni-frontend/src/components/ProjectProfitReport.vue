<script setup lang="ts">
import { ref } from 'vue'
import { getVoucherDetail, type ProjectProfitView, type VoucherDetail } from '@/api/finance'

defineProps<{ report: ProjectProfitView }>()

const voucher = ref<VoucherDetail>()
const voucherDialog = ref(false)

async function openVoucher(id: string | number) {
  voucher.value = (await getVoucherDetail(String(id))).data.data
  voucherDialog.value = true
}
</script>

<template>
  <div class="project-profit-report">
    <el-descriptions :column="3" border>
      <el-descriptions-item :label="$t('projectPage.revenue')">
        {{ report.revenue }}
      </el-descriptions-item>
      <el-descriptions-item :label="$t('projectPage.timesheetCost')">
        {{ report.timesheetCost ?? '—' }}
      </el-descriptions-item>
      <el-descriptions-item :label="$t('projectPage.expenseCost')">
        {{ report.expenseCost ?? '—' }}
      </el-descriptions-item>
      <el-descriptions-item :label="$t('projectPage.procurementCost')">
        {{ report.procurementCost ?? '—' }}
      </el-descriptions-item>
      <el-descriptions-item v-if="report.accountingVersion" :label="$t('projectPage.inventoryCost')">
        {{ report.inventoryCost ?? '—' }}
      </el-descriptions-item>
      <el-descriptions-item :label="$t('projectPage.totalCost')">
        {{ report.totalCost ?? '—' }}
      </el-descriptions-item>
      <el-descriptions-item :label="$t('projectPage.profitValue')">
        {{ report.profit ?? '—' }}
      </el-descriptions-item>
      <el-descriptions-item v-if="report.accountingVersion" :label="$t('financeTax.ruleVersion')">
        {{ report.accountingVersion }}
      </el-descriptions-item>
    </el-descriptions>
    <el-alert
      v-if="report.profit == null && report.reconciliationStatus !== 'REVIEW'"
      :title="$t('projectPage.profitLimited')"
      type="info"
      :closable="false"
    />
    <el-alert :title="report.disclosure" :type="report.reconciliationStatus === 'REVIEW' ? 'warning' : 'info'" :closable="false" />
    <el-table v-if="report.lines != null" :data="report.lines" border>
      <el-table-column prop="sourceType" :label="$t('manufacturingPage.type')" width="140" />
      <el-table-column prop="sourceActionId" :label="$t('manufacturingPage.source')" min-width="220" />
      <el-table-column v-if="report.accountingVersion" prop="sourceLineId" :label="$t('financeTax.sourceLine')" min-width="170" />
      <el-table-column prop="amount" :label="$t('manufacturingPage.amount')" width="120" />
      <el-table-column :label="$t('manufacturingPage.voucher')" min-width="170">
        <template #default="{ row }">
          <el-button
            v-if="row.voucherId" v-permission="'finance:voucher:list'"
            link type="primary" @click="openVoucher(row.voucherId)"
          >
            {{ row.voucherId }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-model="voucherDialog" :title="voucher?.voucherNo" width="min(680px, 96vw)">
      <el-table v-if="voucher" :data="voucher.lines" row-key="lineNo" border>
        <el-table-column prop="accountCode" :label="$t('financeTax.accountCode')" width="120" />
        <el-table-column prop="accountName" :label="$t('financeTax.accountName')" min-width="140" />
        <el-table-column prop="debit" :label="$t('financePage.debit')" width="110" />
        <el-table-column prop="credit" :label="$t('financePage.credit')" width="110" />
      </el-table>
    </el-dialog>
  </div>
</template>

<style scoped>
.project-profit-report {
  display: grid;
  gap: 12px;
}
</style>
