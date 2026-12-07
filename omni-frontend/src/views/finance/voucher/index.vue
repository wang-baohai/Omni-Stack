<script setup lang="ts">
/** 凭证管理独立页：支持按会计期间、来源域检索凭证并执行人工冲销。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { listVouchers, reverseVoucher, type VoucherView } from '@/api/finance'

const { t } = useI18n()

const loading = ref(false)
const vouchers = ref<VoucherView[]>([])
const period = ref('2026-11')
const voucherQuery = reactive({ page: 1, size: 20, sourceDomain: '', status: '' })

const reverseDialog = ref(false)
const reverseForm = reactive({ id: 0, actionId: '', reason: '' })

/** 加载凭证列表。 */
async function loadVouchers() {
  loading.value = true
  try {
    const response = await listVouchers({
      page: voucherQuery.page,
      size: voucherQuery.size,
      periodCode: period.value || undefined,
      sourceDomain: voucherQuery.sourceDomain || undefined,
      status: voucherQuery.status || undefined,
    })
    vouchers.value = response.data.data.records
  } finally {
    loading.value = false
  }
}

function openReverse(row: VoucherView) {
  reverseForm.id = row.id
  reverseForm.actionId = `UI-REV-${row.id}-${Date.now()}`
  reverseForm.reason = 'manual reversal'
  reverseDialog.value = true
}

async function submitReverse() {
  await reverseVoucher(reverseForm.id, reverseForm.actionId, reverseForm.reason)
  ElMessage.success(t('common.success'))
  reverseDialog.value = false
  await loadVouchers()
}

onMounted(() => {
  void loadVouchers()
})
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeVoucher') }}</h1>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-input v-model="period" style="width: 120px" :placeholder="t('financePage.period')" />
        <el-input
          v-model="voucherQuery.sourceDomain"
          style="width: 180px"
          clearable
          :placeholder="t('financePage.sourceDomain')"
        />
        <el-button type="primary" :loading="loading" @click="loadVouchers">{{ t('common.search') }}</el-button>
      </div>

      <el-table v-loading="loading" :data="vouchers" row-key="id" border>
        <el-table-column prop="voucherNo" :label="t('financePage.voucherNo')" width="170" />
        <el-table-column prop="periodCode" :label="t('financePage.period')" width="110" />
        <el-table-column prop="sourceDomain" :label="t('financePage.sourceDomain')" width="160" />
        <el-table-column prop="postingType" :label="t('financePage.postingType')" width="180" />
        <el-table-column prop="totalDebit" :label="t('financePage.debit')" width="120" />
        <el-table-column prop="totalCredit" :label="t('financePage.credit')" width="120" />
        <el-table-column prop="status" :label="t('financePage.status')" width="110" />
        <el-table-column :label="t('common.actions')" width="120" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'finance:voucher:reverse'" size="small" type="warning" @click="openReverse(row)">
              {{ t('financePage.reverse') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="reverseDialog" :title="t('financePage.reverse')" width="440px">
      <el-form label-width="100px">
        <el-form-item :label="t('financePage.reason')">
          <el-input v-model="reverseForm.reason" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reverseDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitReverse">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
</style>
