<script setup lang="ts">
/** 税务回执与对账独立页：税码配置、规则发布、票据导入核对及红字冲回结算。 */
import { useI18n } from 'vue-i18n'
import TaxReceipts from './TaxReceipts.vue'

const { t } = useI18n()
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeTaxReceipt') }}</h1>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <TaxReceipts />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
