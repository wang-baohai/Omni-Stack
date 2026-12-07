<script setup lang="ts">
/** 在 Workflow 工作台显示可信的盘点处置快照。 */
import { computed, onMounted } from 'vue'

const props = defineProps<{ variables: Record<string, unknown> }>()
const emit = defineEmits<{ loaded: []; failed: [message: string] }>()

const fields = [
  { key: 'stocktakeSourceDocumentId', label: 'warehouseStocktake.source' },
  { key: 'stocktakeFirstVoucherId', label: 'warehouseStocktake.voucher' },
  { key: 'erpStocktakeLegalEntityCode', label: 'stocktakeResolution.legalEntity' },
  { key: 'stocktakePostingDate', label: 'stocktakeResolution.postingDate' },
  { key: 'stocktakePendingAccount', label: 'warehouseStocktake.pendingAccount' },
  { key: 'stocktakeOffsetAccount', label: 'stocktakeResolution.offsetAccount' },
  { key: 'stocktakeReasonCode', label: 'stocktakeResolution.reasonCode' },
  { key: 'stocktakeReason', label: 'warehouseStocktake.reason' },
  { key: 'stocktakeResponsibility', label: 'stocktakeResolution.responsibility' },
  { key: 'stocktakeEvidenceRef', label: 'stocktakeResolution.evidenceRef' },
  { key: 'stocktakeRuleVersion', label: 'warehouseStocktake.rule' },
]
const direction = computed(() => props.variables.stocktakeDirection)
const valid = computed(() => fields.every(field => typeof props.variables[field.key] === 'string'
  && String(props.variables[field.key]).length > 0)
  && (direction.value === 'GAIN' || direction.value === 'LOSS')
  && /^\d+(\.\d{1,2})?$/.test(String(props.variables.stocktakeAmount))
  && /^[A-Z]{3}$/.test(String(props.variables.stocktakeCurrency)))

onMounted(() => {
  if (valid.value) emit('loaded')
  else emit('failed', '')
})
</script>

<template>
  <el-descriptions v-if="valid" :column="2" border class="stocktake-approval">
    <el-descriptions-item :label="$t('warehouseStocktake.direction')">
      {{ $t(direction === 'GAIN' ? 'warehouseStocktake.gain' : 'warehouseStocktake.loss') }}
    </el-descriptions-item>
    <el-descriptions-item :label="$t('warehouseStocktake.pendingAmount')">
      {{ variables.stocktakeAmount }} {{ variables.stocktakeCurrency }}
    </el-descriptions-item>
    <el-descriptions-item v-for="field in fields" :key="field.key" :label="$t(field.label)">
      {{ variables[field.key] }}
    </el-descriptions-item>
  </el-descriptions>
</template>

<style scoped>
.stocktake-approval { margin: 16px 0; }
</style>
