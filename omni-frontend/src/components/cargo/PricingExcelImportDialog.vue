<script setup lang="ts">
/** 通用运价 .xlsx 两阶段预检导入弹窗（模板下载 → 逐行预检 → 错误报告下载 → 幂等落盘）。 */
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import type { UploadRawFile } from 'element-plus'
import {
  commitPricingImport,
  downloadImportErrorReport,
  downloadImportTemplate,
  previewPricingImport,
  type ImportPreviewResultVO,
  type PricingImportBizType,
} from '@/api/pricing-import'

const props = defineProps<{
  visible: boolean
  bizType: PricingImportBizType
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  committed: []
}>()

const { t } = useI18n()
const loading = ref(false)
const committing = ref(false)
const previewResult = ref<ImportPreviewResultVO | null>(null)

async function handleDownloadTemplate() {
  await downloadImportTemplate(props.bizType)
}

async function handleBeforeUpload(file: UploadRawFile) {
  loading.value = true
  try {
    const res = await previewPricingImport(props.bizType, file)
    previewResult.value = res.data.data
  } finally {
    loading.value = false
  }
  return false
}

async function handleDownloadErrors() {
  if (!previewResult.value) return
  await downloadImportErrorReport(previewResult.value.previewToken)
}

async function handleCommit() {
  if (!previewResult.value || previewResult.value.validRows <= 0) return
  committing.value = true
  try {
    const res = await commitPricingImport(previewResult.value.previewToken)
    ElMessage.success(t('cargo.pricing.impCommitSuccess', { count: res.data.data.committedRows }))
    previewResult.value = null
    emit('update:visible', false)
    emit('committed')
  } finally {
    committing.value = false
  }
}

function handleClose() {
  previewResult.value = null
  emit('update:visible', false)
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="`${t('cargo.pricing.impDialogTitle')} (${bizType})`"
    width="820px"
    @update:model-value="handleClose"
  >
    <div v-loading="loading" class="import-body">
      <div class="import-actions">
        <el-button type="primary" plain @click="handleDownloadTemplate">
          {{ t('cargo.pricing.impDownloadTemplate') }}
        </el-button>
        <el-upload
          accept=".xlsx"
          :show-file-list="false"
          :before-upload="handleBeforeUpload"
        >
          <el-button type="primary">{{ t('cargo.pricing.impUploadPreview') }}</el-button>
        </el-upload>
        <el-button
          v-if="previewResult?.hasErrorReport"
          type="danger"
          plain
          @click="handleDownloadErrors"
        >
          {{ t('cargo.pricing.impDownloadErrorReport') }}
        </el-button>
      </div>

      <template v-if="previewResult">
        <div class="preview-summary">
          <el-tag type="info">Total: {{ previewResult.totalRows }}</el-tag>
          <el-tag type="success">Valid: {{ previewResult.validRows }}</el-tag>
          <el-tag type="danger">Errors: {{ previewResult.errorRows }}</el-tag>
        </div>
        <el-table :data="previewResult.rows" border size="small" max-height="320">
          <el-table-column prop="rowNum" label="#" width="65" align="center" />
          <el-table-column :label="t('cargo.common.status')" width="90" align="center">
            <template #default="{ row }">
              <el-tag :type="row.valid ? 'success' : 'danger'" size="small">
                {{ row.valid ? 'OK' : 'ERR' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('cargo.pricing.impRowData')" min-width="240">
            <template #default="{ row }">
              {{ Object.entries(row.values).slice(0, 6).map(([k, v]) => `${k}=${v}`).join(', ') }}
            </template>
          </el-table-column>
          <el-table-column :label="t('cargo.pricing.impErrors')" min-width="200">
            <template #default="{ row }">
              <span class="err-text">{{ row.errors.join('; ') || '-' }}</span>
            </template>
          </el-table-column>
        </el-table>
      </template>
    </div>

    <template #footer>
      <el-button @click="handleClose">{{ t('cargo.common.cancel') }}</el-button>
      <el-button
        type="success"
        :disabled="!previewResult || previewResult.validRows <= 0"
        :loading="committing"
        @click="handleCommit"
      >
        {{ t('cargo.pricing.impCommitBtn') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.import-body {
  display: grid;
  gap: 14px;
}
.import-actions,
.preview-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}
.err-text {
  color: #dc2626;
}
</style>
