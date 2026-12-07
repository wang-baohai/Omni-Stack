<script setup lang="ts">
/** 应收往来独立页：展示客户应收原额、已收与未清余额台账。 */
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { listArBalances, type ArBalanceView } from '@/api/finance'

const { t } = useI18n()

const loading = ref(false)
const arBalances = ref<ArBalanceView[]>([])

/** 加载应收往来台账。 */
async function loadAr() {
  loading.value = true
  try {
    arBalances.value = (await listArBalances()).data.data
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadAr()
})
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeAr') }}</h1>
      </div>
      <el-button :loading="loading" @click="loadAr">{{ t('common.refresh') }}</el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-table v-loading="loading" :data="arBalances" border>
        <el-table-column prop="partnerId" :label="t('financePage.partner')" width="120" />
        <el-table-column prop="currencyCode" :label="t('financePage.currency')" width="100" />
        <el-table-column prop="originalAmount" :label="t('financePage.original')" width="140" />
        <el-table-column prop="receivedAmount" :label="t('financePage.received')" width="140" />
        <el-table-column prop="outstandingAmount" :label="t('financePage.outstanding')" width="140" />
        <el-table-column prop="status" :label="t('financePage.status')" min-width="120" />
      </el-table>
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
