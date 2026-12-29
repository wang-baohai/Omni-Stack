<script setup lang="ts">
/** 密度比 × 重量阶梯二维矩阵编辑器（MDBL）。 */
import { useI18n } from 'vue-i18n'
import type { AgreementPriceInput } from '@/api/pricing-agreement'
import { densityPreset } from '@/utils/agreement-matrix'

const props = defineProps<{
  modelValue: AgreementPriceInput[]
  readonly?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: AgreementPriceInput[]]
}>()

const { t } = useI18n()

const densityCodes = ['1:167', '1:250', '1:300', '1:500']

function applyDensityPreset() {
  emit('update:modelValue', densityPreset())
}

function updateRow(index: number, patch: Partial<AgreementPriceInput>) {
  emit(
    'update:modelValue',
    props.modelValue.map((row, idx) => (idx === index ? { ...row, ...patch } : row)),
  )
}

function addRow() {
  emit('update:modelValue', [
    ...props.modelValue,
    {
      breakCode: 'Q100',
      weightBreak: '100',
      densityCode: '1:167',
      priceType: 'UNIT',
      unitPrice: '20.00',
      sortOrder: props.modelValue.length + 1,
    },
  ])
}

function removeRow(index: number) {
  emit('update:modelValue', props.modelValue.filter((_, idx) => idx !== index))
}
</script>

<template>
  <div class="matrix-editor">
    <div v-if="!readonly" class="matrix-toolbar">
      <el-button size="small" type="primary" plain @click="applyDensityPreset">
        {{ t('cargo.pricing.agmApplyDensityPreset') }}
      </el-button>
      <el-button size="small" @click="addRow">{{ t('cargo.pricing.agmAddPriceCell') }}</el-button>
    </div>
    <el-table :data="modelValue" border size="small">
      <el-table-column :label="t('cargo.pricing.agmDensityCode')" min-width="120">
        <template #default="{ row, $index }">
          <el-select
            :model-value="row.densityCode"
            :disabled="readonly"
            allow-create
            filterable
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { densityCode: String(val) })"
          >
            <el-option v-for="code in densityCodes" :key="code" :label="code" :value="code" />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column :label="t('cargo.pricing.agmBreakCode')" min-width="100">
        <template #default="{ row, $index }">
          <el-input
            :model-value="row.breakCode"
            :disabled="readonly"
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { breakCode: String(val) })"
          />
        </template>
      </el-table-column>
      <el-table-column :label="t('cargo.pricing.agmWeightBreak')" min-width="110">
        <template #default="{ row, $index }">
          <el-input
            :model-value="row.weightBreak ?? ''"
            :disabled="readonly"
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { weightBreak: val === '' ? null : String(val) })"
          />
        </template>
      </el-table-column>
      <el-table-column :label="t('cargo.pricing.agmUnitPrice')" min-width="120">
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
