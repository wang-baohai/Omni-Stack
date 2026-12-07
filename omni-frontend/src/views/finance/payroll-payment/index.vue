<script setup lang="ts">
/** 薪酬付款独立页：核对计提与实发净额，提交付款审批并确认银行出款。 */
import { useI18n } from 'vue-i18n'
import PayrollPayments from './PayrollPayments.vue'

const { t } = useI18n()
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financePayrollPayment') }}</h1>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <PayrollPayments />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
