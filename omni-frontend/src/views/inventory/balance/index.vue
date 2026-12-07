<script setup lang="ts">
/** 库存余额台账页：按仓库与 SKU 实时查询可用、待检、预留、拒收数量及成本估值。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { getInventoryBalance, type InventoryBalanceView } from '@/api/inventory'

const { t } = useI18n()

const loading = ref(false)
const query = reactive({
  warehouseCode: 'WH-PILOT-01',
  skuCode: 'SKU-PILOT-001',
})
const balance = ref<InventoryBalanceView | null>(null)

/** 查询指定仓库与 SKU 的实时余额。 */
async function loadBalance() {
  if (!query.warehouseCode.trim() || !query.skuCode.trim()) {
    ElMessage.warning(t('inventory.balanceHint'))
    return
  }
  loading.value = true
  try {
    const response = await getInventoryBalance({
      warehouseCode: query.warehouseCode.trim(),
      skuCode: query.skuCode.trim(),
    })
    balance.value = response.data.data
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadBalance()
})
</script>

<template>
  <div class="inventory-balance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('inventory.balanceTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('inventory.balanceDesc') }}</p>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="loadBalance">
        <el-form-item :label="t('inventory.warehouseCode')">
          <el-input v-model="query.warehouseCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('inventory.skuCode')">
          <el-input v-model="query.skuCode" maxlength="64" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">{{ t('common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <div v-if="balance" v-loading="loading" class="balance-kpi-grid">
        <div class="omni-bento-tile balance-metric">
          <span class="balance-metric__label">{{ t('inventory.availableQty') }}</span>
          <strong class="balance-metric__value omni-num">{{ balance.availableQty }}</strong>
        </div>
        <div class="omni-bento-tile balance-metric">
          <span class="balance-metric__label">{{ t('inventory.pendingQty') }}</span>
          <strong class="balance-metric__value omni-num">{{ balance.pendingQty }}</strong>
        </div>
        <div class="omni-bento-tile balance-metric">
          <span class="balance-metric__label">{{ t('inventory.reservedQty') }}</span>
          <strong class="balance-metric__value omni-num">{{ balance.reservedQty }}</strong>
        </div>
        <div class="omni-bento-tile balance-metric">
          <span class="balance-metric__label">{{ t('inventory.rejectedQty') }}</span>
          <strong class="balance-metric__value omni-num">{{ balance.rejectedQty }}</strong>
        </div>
        <div class="omni-bento-tile balance-metric">
          <span class="balance-metric__label">{{ t('inventory.stockValue') }}</span>
          <strong class="balance-metric__value omni-num">{{ balance.value }}</strong>
        </div>
        <div class="omni-bento-tile balance-metric">
          <span class="balance-metric__label">{{ t('inventory.avgCost') }}</span>
          <strong class="balance-metric__value omni-num">{{ balance.avgCost }}</strong>
        </div>
      </div>
      <el-empty v-else :description="t('inventory.balanceHint')" />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.inventory-balance-page {
  display: grid;
  gap: 16px;
}

.balance-kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px;
  margin-top: 8px;
}

.balance-metric {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px;
}

.balance-metric__label {
  color: var(--omni-text-secondary);
  font-size: 13px;
}

.balance-metric__value {
  color: var(--omni-text-primary);
  font-size: 24px;
  font-weight: 600;
  line-height: 1.2;
}
</style>
