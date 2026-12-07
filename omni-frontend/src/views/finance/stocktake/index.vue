<script setup lang="ts">
/** 盘点差异核算独立页：支持从期末关账经由 ?period=YYYY-MM 路由参数钻取。 */
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import StocktakePending from './StocktakePending.vue'

const route = useRoute()
const { t } = useI18n()

const report = computed(() => {
  const period = route.query.period
  return typeof period === 'string' && period.trim() ? { period: period.trim() } : undefined
})
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeStocktake') }}</h1>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <StocktakePending :report="report" />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
