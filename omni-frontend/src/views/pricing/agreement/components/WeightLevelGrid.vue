<script setup lang="ts">
/** 重量阶梯运价策略矩阵编辑器（WEIGHTLEVEL / THLD / BJMS / BCMS / KCBC）。 */
import { useI18n } from 'vue-i18n'
import type { AgreementPriceInput } from '@/api/pricing-agreement'
import { weightLevelPreset } from '@/utils/agreement-matrix'

const props = defineProps<{
  modelValue: AgreementPriceInput[]
  readonly?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: AgreementPriceInput[]]
}>()

const { t } = useI18n()

function updateRow(index: number, patch: Partial<AgreementPriceInput>) {
  const next = props.modelValue.map((row, idx) => (idx === index ? { ...row, ...patch } : row))
  emit('update:modelValue', next)
}

function addRow() {
  const nextOrder = props.modelValue.length + 1
  emit('update:modelValue', [
    ...props.modelValue,
    { breakCode: 'Q100', weightBreak: '100', priceType: 'UNIT', unitPrice: '20.00', sortOrder: nextOrder },
  ])
}

function removeRow(index: number) {
  emit('update:modelValue', props.modelValue.filter((_, idx) => idx !== index))
}

function applyPreset() {
  emit('update:modelValue', weightLevelPreset())
}
</script>

<template>
  <div class="matrix-editor">
    <div v-if="!readonly" class="matrix-toolbar">
      <el-button size="small" type="primary" plain @click="applyPreset">
        {{ t('cargo.pricing.agmApplyWeightPreset') }}
      </el-button>
      <el-button size="small" @click="addRow">{{ t('cargo.pricing.agmAddPriceCell') }}</el-button>
    </div>
    <el-table :data="modelValue" border size="small">
      <el-table-column :label="t('cargo.pricing.agmBreakCode')" min-width="110">
        <template #default="{ row, $index }">
          <el-input
            :model-value="row.breakCode"
            :disabled="readonly"
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { breakCode: String(val) })"
          />
        </template>
      </el-table-column>
      <el-table-column :label="t('cargo.pricing.agmWeightBreak')" min-width="120">
        <template #default="{ row, $index }">
          <el-input
            :model-value="row.weightBreak ?? ''"
            :disabled="readonly"
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { weightBreak: val === '' ? null : String(val) })"
          />
        </template>
      </el-table-column>
      <el-table-column :label="t('cargo.pricing.agmPriceType')" min-width="130">
        <template #default="{ row, $index }">
          <el-select
            :model-value="row.priceType"
            :disabled="readonly"
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { priceType: String(val) })"
          >
            <el-option label="FLAT" value="FLAT" />
            <el-option label="UNIT" value="UNIT" />
            <el-option label="DISCOUNT_RATE" value="DISCOUNT_RATE" />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column :label="t('cargo.pricing.agmUnitPrice')" min-width="130">
        <template #default="{ row, $index }">
          <el-input
            :model-value="row.unitPrice"
            :disabled="readonly"
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { unitPrice: String(val) })"
          />
        </template>
      </el-table-column>
      <el-table-column v-if="!readonly" width="76" align="center">
        <template #default="{ $index }">
          <el-button link type="danger" size="small" @click="removeRow($index)">
            {{ t('cargo.common.delete') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<style scoped>
.matrix-editor {
  display: grid;
  gap: 8px;
}
.matrix-toolbar {
  display: flex;
  gap: 8px;
}
</style>
