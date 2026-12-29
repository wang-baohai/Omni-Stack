<script setup lang="ts">
/** 协议版本原生精度安全绿红 Diff 抽屉（零 iframe 传 Token，零 ×100 精度失真）。 */
import { useI18n } from 'vue-i18n'
import type { AgreementDiffResultVO, PriceCellDiffVO } from '@/api/pricing-agreement'

defineProps<{
  visible: boolean
  loading?: boolean
  diffResult: AgreementDiffResultVO | null
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
}>()

const { t } = useI18n()

function diffRowClass(row: PriceCellDiffVO) {
  if (row.diffType === 'ADDED') return 'diff-added'
  if (row.diffType === 'REMOVED') return 'diff-removed'
  return row.delta && row.delta.startsWith('-') ? 'diff-down' : 'diff-up'
}
</script>

<template>
  <el-drawer
    :model-value="visible"
    :title="t('cargo.pricing.agmDiffTitle')"
    size="720px"
    @update:model-value="(val: unknown) => emit('update:visible', Boolean(val))"
  >
    <div v-loading="loading" class="diff-drawer-body">
      <template v-if="diffResult">
        <div class="diff-meta">
          <el-tag type="info">{{ diffResult.baseAgreementNo }} → {{ diffResult.targetAgreementNo }}</el-tag>
          <el-tag>{{ diffResult.currencyCode }} (scale={{ diffResult.decimalScale }})</el-tag>
          <el-tag type="success">+{{ diffResult.addedCount }}</el-tag>
          <el-tag type="danger">-{{ diffResult.removedCount }}</el-tag>
          <el-tag type="warning">Δ{{ diffResult.changedCount }}</el-tag>
        </div>
        <el-table :data="diffResult.diffs" border size="small">
          <el-table-column prop="routeKey" :label="t('cargo.pricing.agmRouteKey')" min-width="130" />
          <el-table-column prop="breakCode" :label="t('cargo.pricing.agmBreakCode')" width="90" />
          <el-table-column prop="densityCode" :label="t('cargo.pricing.agmDensityCode')" width="90" />
          <el-table-column prop="uldType" :label="t('cargo.pricing.uldType')" width="80" />
          <el-table-column prop="oldPrice" :label="t('cargo.pricing.agmOldPrice')" width="100" align="right" />
          <el-table-column prop="newPrice" :label="t('cargo.pricing.agmNewPrice')" width="100" align="right" />
          <el-table-column :label="t('cargo.pricing.agmDelta')" width="130" align="right">
            <template #default="{ row }">
              <span :class="['diff-badge', diffRowClass(row)]">
                {{ row.delta ?? '-' }}
                <template v-if="row.percentChange"> ({{ row.percentChange }}%)</template>
              </span>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <el-empty v-else :description="t('cargo.pricing.agmDiffEmpty')" />
    </div>
  </el-drawer>
</template>

<style scoped>
.diff-drawer-body {
  display: grid;
  gap: 14px;
}
.diff-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.diff-badge {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.diff-added,
.diff-up {
  color: #16a34a;
}
.diff-removed,
.diff-down {
  color: #dc2626;
}
</style>
