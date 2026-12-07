<script setup lang="ts">
/** 应付发票匹配独立页：处理采购三单匹配差异、账单更正与重新入账。 */
import { useI18n } from 'vue-i18n'
import SupplierInvoiceExceptions from './SupplierInvoiceExceptions.vue'

const { t } = useI18n()
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeInvoiceMatch') }}</h1>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <SupplierInvoiceExceptions />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
