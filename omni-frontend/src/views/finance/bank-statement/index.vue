<script setup lang="ts">
/** 银行对账单独立页：结算账户绑定、CSV 导入与银行流水勾兑。 */
import { useI18n } from 'vue-i18n'
import BankStatements from './BankStatements.vue'

const { t } = useI18n()
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeBankStatement') }}</h1>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <BankStatements />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
