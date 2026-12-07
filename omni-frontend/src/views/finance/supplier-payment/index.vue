<script setup lang="ts">
/** 供应商付款独立页：草稿创建、审批提交、续接审批与出纳确认付款。 */
import { useI18n } from 'vue-i18n'
import SupplierPayments from './SupplierPayments.vue'

const { t } = useI18n()
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeSupplierPayment') }}</h1>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <SupplierPayments />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
