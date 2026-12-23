<script setup lang="ts">
/**
 * 客商字段级 Diff 结构化比对组件：高亮展示字段变更前后值。
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

/** 单条字段差异。 */
export interface PartnerFieldDiff {
  /** 字段名。 */
  field: string
  /** 变更前值。 */
  oldValue?: unknown
  /** 变更后值。 */
  newValue?: unknown
}

const props = defineProps<{
  /** 后端 diff_json 字符串。 */
  diffJson?: string | null
  /** 已解析的差异数组（优先级高于 diffJson）。 */
  diffs?: PartnerFieldDiff[] | null
}>()

const { t } = useI18n()

/** 解析后的差异行。 */
const rows = computed<PartnerFieldDiff[]>(() => {
  if (props.diffs) return props.diffs
  if (!props.diffJson) return []
  try {
    const parsed: unknown = JSON.parse(props.diffJson)
    return Array.isArray(parsed) ? (parsed as PartnerFieldDiff[]) : []
  } catch {
    return []
  }
})

/** 将空值统一展示为短横线。 */
function display(value: unknown): string {
  if (value === null || value === undefined || value === '') return '—'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}
</script>

<template>
  <div class="partner-field-diff">
    <el-empty v-if="rows.length === 0" :description="t('partnerMdm.noFieldDiff')" :image-size="48" />
    <el-table v-else :data="rows" size="small" border>
      <el-table-column prop="field" :label="t('partnerMdm.diffField')" width="180" />
      <el-table-column :label="t('partnerMdm.diffOld')">
        <template #default="{ row }">
          <span class="diff-old">{{ display(row.oldValue) }}</span>
        </template>
      </el-table-column>
      <el-table-column :label="t('partnerMdm.diffNew')">
        <template #default="{ row }">
          <span class="diff-new">{{ display(row.newValue) }}</span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<style scoped lang="scss">
.partner-field-diff {
  width: 100%;
}

.diff-old {
  color: var(--el-color-danger);
  text-decoration: line-through;
}

.diff-new {
  color: var(--el-color-success);
  font-weight: 600;
}
</style>
