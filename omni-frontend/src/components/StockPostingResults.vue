<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { StockPostingResult } from '@/types/stock-posting'

defineProps<{ results?: StockPostingResult[] | null }>()

const { t } = useI18n()
</script>

<template>
  <ul v-if="results?.length" class="stock-posting-results">
    <li v-for="result in results" :key="result.sourceActionId + ':' + result.postingType">
      <el-tag
        size="small"
        :type="result.financeStatus === 'POSTED' ? 'success' : result.financeStatus === 'FAILED' ? 'danger' : 'info'"
      >
        {{ t('stockPosting.states.' + result.financeStatus) }}
      </el-tag>
      <div v-if="result.movementId">{{ t('stockPosting.movement', { id: result.movementId }) }}</div>
      <div v-if="result.voucherId">{{ t('stockPosting.voucher', { id: result.voucherId }) }}</div>
      <div v-if="result.periodCode">{{ t('stockPosting.period', { period: result.periodCode }) }}</div>
      <div v-if="result.failureCode" class="stock-posting-error">{{ result.failureCode }}</div>
    </li>
  </ul>
  <span v-else>—</span>
</template>

<style scoped>
.stock-posting-results {
  margin: 0;
  padding: 0;
  list-style: none;
}

.stock-posting-results li + li {
  margin-top: 8px;
}

.stock-posting-error {
  color: var(--el-color-danger);
  overflow-wrap: anywhere;
}
</style>
