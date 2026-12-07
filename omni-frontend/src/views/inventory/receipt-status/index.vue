<script setup lang="ts">
/** 收货入库过账状态查询页：按收货行 ID 追溯库存移动明细与状态。 */
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { getInventoryReceiptStatus, type InventoryReceiptStatusView } from '@/api/inventory'

const { t } = useI18n()

const loading = ref(false)
const goodsReceiptLineId = ref('')
const result = ref<InventoryReceiptStatusView | null>(null)

/** 按正整数收货行 ID 查询仓储入库过账移动流水。 */
async function search() {
  const id = Number(goodsReceiptLineId.value.trim())
  if (!Number.isInteger(id) || id <= 0) {
    ElMessage.warning(t('inventory.receiptStatusHint'))
    return
  }
  loading.value = true
  try {
    const response = await getInventoryReceiptStatus(id)
    result.value = response.data.data
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="inventory-receipt-status-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('inventory.receiptStatusTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('inventory.receiptStatusDesc') }}</p>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="search">
        <el-form-item :label="t('inventory.goodsReceiptLineId')">
          <el-input v-model="goodsReceiptLineId" inputmode="numeric" maxlength="20" clearable />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">{{ t('common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table
        v-if="result && result.movements.length > 0"
        v-loading="loading"
        :data="result.movements"
        row-key="id"
        border
      >
        <el-table-column prop="id" label="ID" width="140" />
        <el-table-column prop="movementType" :label="t('inventory.movementType')" min-width="150" />
        <el-table-column prop="skuCode" :label="t('inventory.skuCode')" min-width="140" />
        <el-table-column prop="quantity" :label="t('inventory.quantity')" width="130" />
        <el-table-column prop="status" :label="t('inventory.movementStatus')" width="130">
          <template #default="{ row }">
            <el-tag :type="row.status === 'POSTED' || row.status === 'COMPLETED' ? 'success' : 'info'">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="sourceActionId" :label="t('inventory.sourceActionId')" min-width="180" />
        <el-table-column prop="businessDate" :label="t('inventory.businessDate')" width="140" />
      </el-table>
      <el-empty v-else :description="t('inventory.receiptStatusHint')" />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.inventory-receipt-status-page {
  display: grid;
  gap: 16px;
}
</style>
