<script setup lang="ts">
/** 整板累计阶梯定价编辑器（ZBLJ）。 */
import { useI18n } from 'vue-i18n'
import type { AgreementPriceInput } from '@/api/pricing-agreement'
import { zbljPreset } from '@/utils/agreement-matrix'

const props = defineProps<{
  modelValue: AgreementPriceInput[]
  readonly?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: AgreementPriceInput[]]
}>()

const { t } = useI18n()

function applyZbljPreset() {
  emit('update:modelValue', zbljPreset())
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
      breakCode: `TIER${props.modelValue.length + 1}`,
      weightBreak: String(props.modelValue.length + 1),
      uldType: 'PMC',
      priceType: 'FLAT',
      unitPrice: '45000.00',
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
      <el-button size="small" type="primary" plain @click="applyZbljPreset">
        {{ t('cargo.pricing.agmApplyZbljPreset') }}
      </el-button>
      <el-button size="small" @click="addRow">{{ t('cargo.pricing.agmAddPriceCell') }}</el-button>
    </div>
    <el-table :data="modelValue" border size="small">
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
      <el-table-column :label="t('cargo.pricing.uldType')" min-width="100">
        <template #default="{ row, $index }">
          <el-input
            :model-value="row.uldType ?? ''"
            :disabled="readonly"
            size="small"
            @update:model-value="(val: unknown) => updateRow($index, { uldType: String(val) })"
          />
        </template>
      </el-table-column>
      <el-table-column :label="t('cargo.pricing.agmTierBoardCount')" min-width="110">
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
