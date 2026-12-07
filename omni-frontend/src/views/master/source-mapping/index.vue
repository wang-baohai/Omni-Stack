<script setup lang="ts">
/** 来源映射与复核页：支持批量导入旧来源映射、处理待复核冲突记录以及按来源键解析目标主数据。 */
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  importSourceMappings,
  listSourceMappingReviews,
  resolveSourceMapping,
  resolveSourceMappingReview,
  type MasterMatchReview,
  type MasterSourceImportItem,
  type MasterSourceImportResult,
  type MasterSourceMapping,
} from '@/api/master'
import { usePermissionStore } from '@/stores/permission'

const { t } = useI18n()
const route = useRoute()
const permissionStore = usePermissionStore()

const loading = ref(false)
const reviews = ref<MasterMatchReview[]>([])
const reviewStatus = ref<string>('PENDING')

const resolveDialogVisible = ref(false)
const resolving = ref(false)
const currentReview = ref<MasterMatchReview | null>(null)
const resolveForm = reactive({
  targetId: '',
  note: '',
})

const lookupLoading = ref(false)
const lookupQuery = reactive({
  domain: 'CRM',
  type: 'CUSTOMER',
  sourceId: '',
})
const lookupResult = ref<MasterSourceMapping | null>(null)

const importDialogVisible = ref(false)
const importing = ref(false)
const importResult = ref<MasterSourceImportResult | null>(null)
const importRows = ref<MasterSourceImportItem[]>([])

/** 根据来源域推断默认来源类型与角色。 */
function defaultTypeForDomain(domain: MasterSourceImportItem['sourceDomain']): MasterSourceImportItem['sourceType'] {
  if (domain === 'PROCUREMENT') return 'MATERIAL'
  if (domain === 'SRM') return 'SUPPLIER'
  return 'CUSTOMER'
}

/** 创建一条默认来源导入行。 */
function createImportRow(overrides?: Partial<MasterSourceImportItem>): MasterSourceImportItem {
  const domain = overrides?.sourceDomain ?? 'CRM'
  const sourceType = overrides?.sourceType ?? defaultTypeForDomain(domain)
  return {
    sourceDomain: domain,
    sourceType,
    sourceId: overrides?.sourceId ?? '',
    sourceCode: overrides?.sourceCode ?? '',
    sourceName: overrides?.sourceName ?? '',
    unit: overrides?.unit ?? (sourceType === 'MATERIAL' ? 'EA' : undefined),
    partnerType: overrides?.partnerType ?? (sourceType === 'MATERIAL' ? undefined : 'COMPANY'),
    roleCode: overrides?.roleCode ?? (sourceType === 'MATERIAL' ? undefined : sourceType),
  }
}

/** 打开来源映射导入弹窗。 */
function openImportDialog(prefill?: Partial<MasterSourceImportItem>) {
  importResult.value = null
  importRows.value = [createImportRow(prefill)]
  importDialogVisible.value = true
}

/** 追加一条空白导入行。 */
function addImportRow() {
  const last = importRows.value[importRows.value.length - 1]
  importRows.value.push(createImportRow(last ? { sourceDomain: last.sourceDomain, sourceType: last.sourceType } : undefined))
}

/** 删除指定导入行（至少保留一行）。 */
function removeImportRow(index: number) {
  if (importRows.value.length <= 1) return
  importRows.value.splice(index, 1)
}

/** 切换来源域时同步默认来源类型与角色字段。 */
function handleDomainChange(row: MasterSourceImportItem) {
  row.sourceType = defaultTypeForDomain(row.sourceDomain)
  if (row.sourceType === 'MATERIAL') {
    row.unit = row.unit || 'EA'
    row.partnerType = undefined
    row.roleCode = undefined
  } else {
    row.unit = undefined
    row.partnerType = row.partnerType || 'COMPANY'
    row.roleCode = row.sourceType
  }
}

/** 提交批量导入来源映射。 */
async function submitImport() {
  const records: MasterSourceImportItem[] = []
  for (const row of importRows.value) {
    const sourceId = row.sourceId.trim()
    const sourceCode = row.sourceCode.trim()
    const sourceName = row.sourceName.trim()
    if (!sourceId || !sourceCode || !sourceName) {
      ElMessage.warning(t('master.requiredHint'))
      return
    }
    records.push({
      sourceDomain: row.sourceDomain,
      sourceType: row.sourceType,
      sourceId,
      sourceCode,
      sourceName,
      unit: row.sourceType === 'MATERIAL' ? (row.unit?.trim() || 'EA') : undefined,
      partnerType: row.sourceType === 'MATERIAL' ? undefined : (row.partnerType || 'COMPANY'),
      roleCode: row.sourceType === 'MATERIAL' ? undefined : (row.roleCode || row.sourceType),
    })
  }
  importing.value = true
  try {
    const response = await importSourceMappings({ records })
    importResult.value = response.data.data
    ElMessage.success(
      t('master.importSummaryToast', {
        created: importResult.value.created,
        mapped: importResult.value.mapped,
        reviews: importResult.value.reviews,
      }),
    )
    if (records.length === 1) {
      lookupQuery.domain = records[0]!.sourceDomain
      lookupQuery.type = records[0]!.sourceType
      lookupQuery.sourceId = records[0]!.sourceId
    }
    await loadReviews()
  } finally {
    importing.value = false
  }
}

/** 加载来源映射复核列表。 */
async function loadReviews() {
  if (!permissionStore.hasPermission('master:mapping:review')) return
  loading.value = true
  try {
    const response = await listSourceMappingReviews(reviewStatus.value || undefined)
    reviews.value = response.data.data
  } finally {
    loading.value = false
  }
}

function openResolve(row: MasterMatchReview) {
  currentReview.value = row
  resolveForm.targetId = ''
  resolveForm.note = ''
  resolveDialogVisible.value = true
}

async function submitResolve() {
  if (!currentReview.value) return
  const targetId = Number(resolveForm.targetId.trim())
  if (!Number.isInteger(targetId) || targetId <= 0) {
    ElMessage.warning(t('master.requiredHint'))
    return
  }
  resolving.value = true
  try {
    await resolveSourceMappingReview(currentReview.value.id, {
      targetId,
      note: resolveForm.note.trim() || undefined,
    })
    ElMessage.success(t('common.success'))
    resolveDialogVisible.value = false
    await loadReviews()
  } finally {
    resolving.value = false
  }
}

async function searchMapping() {
  if (!lookupQuery.domain.trim() || !lookupQuery.type.trim() || !lookupQuery.sourceId.trim()) {
    ElMessage.warning(t('master.requiredHint'))
    return
  }
  lookupLoading.value = true
  try {
    const response = await resolveSourceMapping({
      domain: lookupQuery.domain.trim(),
      type: lookupQuery.type.trim(),
      sourceId: lookupQuery.sourceId.trim(),
    })
    lookupResult.value = response.data.data
  } finally {
    lookupLoading.value = false
  }
}

/** 读取路由预填参数（如销售 409 或制造告警直达补录场景）。 */
function applyRoutePrefill() {
  const domainRaw = String(route.query.domain || '').toUpperCase()
  const typeRaw = String(route.query.type || '').toUpperCase()
  const sourceIdRaw = String(route.query.sourceId || '').trim()
  const sourceCodeRaw = String(route.query.sourceCode || '').trim()
  const sourceNameRaw = String(route.query.sourceName || '').trim()
  if (!sourceIdRaw && !domainRaw) return
  const domain = (['CRM', 'SRM', 'PROCUREMENT'].includes(domainRaw) ? domainRaw : 'CRM') as MasterSourceImportItem['sourceDomain']
  const sourceType = (['CUSTOMER', 'SUPPLIER', 'MATERIAL'].includes(typeRaw) ? typeRaw : defaultTypeForDomain(domain)) as MasterSourceImportItem['sourceType']
  lookupQuery.domain = domain
  lookupQuery.type = sourceType
  lookupQuery.sourceId = sourceIdRaw
  if (permissionStore.hasPermission('master:mapping:import') && sourceIdRaw) {
    openImportDialog({
      sourceDomain: domain,
      sourceType,
      sourceId: sourceIdRaw,
      sourceCode: sourceCodeRaw || `${domain}-${sourceIdRaw}`,
      sourceName: sourceNameRaw,
    })
  }
}

onMounted(() => {
  applyRoutePrefill()
  void loadReviews()
})
</script>

<template>
  <div class="master-source-mapping-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('master.sourceMappingTitle') }}</h1>
      </div>
      <div class="header-actions">
        <el-button v-permission="'master:mapping:import'" type="primary" @click="openImportDialog()">
          {{ t('master.importMappings') }}
        </el-button>
        <el-button @click="loadReviews">{{ t('common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="loadReviews">
        <el-form-item :label="t('master.statusLabel')">
          <el-select v-model="reviewStatus" clearable style="width: 160px" @change="loadReviews">
            <el-option label="PENDING" value="PENDING" />
            <el-option label="RESOLVED" value="RESOLVED" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">{{ t('common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="reviews" row-key="id" border style="width: 100%">
        <el-table-column prop="sourceDomain" :label="t('master.sourceDomain')" min-width="110" />
        <el-table-column prop="sourceType" :label="t('master.sourceType')" min-width="120" />
        <el-table-column prop="sourceId" :label="t('master.sourceId')" min-width="130" />
        <el-table-column prop="sourceName" :label="t('master.sourceName')" min-width="160" />
        <el-table-column prop="reason" :label="t('master.reason')" min-width="180" show-overflow-tooltip />
        <el-table-column prop="status" :label="t('master.statusLabel')" min-width="110">
          <template #default="{ row }">
            <el-tag :type="row.status === 'RESOLVED' ? 'success' : 'warning'">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('common.actions')" width="140" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'PENDING'"
              v-permission="'master:mapping:review'"
              link
              type="primary"
              @click="openResolve(row)"
            >
              {{ t('master.resolveReview') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card v-permission="'master:mapping:resolve'" shadow="never" class="omni-bento-card">
      <template #header>{{ t('master.resolveLookup') }}</template>
      <el-form inline @submit.prevent="searchMapping">
        <el-form-item :label="t('master.sourceDomain')">
          <el-select v-model="lookupQuery.domain" style="width: 150px">
            <el-option label="CRM" value="CRM" />
            <el-option label="SRM" value="SRM" />
            <el-option label="PROCUREMENT" value="PROCUREMENT" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('master.sourceType')">
          <el-select v-model="lookupQuery.type" style="width: 150px">
            <el-option label="CUSTOMER" value="CUSTOMER" />
            <el-option label="SUPPLIER" value="SUPPLIER" />
            <el-option label="MATERIAL" value="MATERIAL" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('master.sourceId')">
          <el-input v-model="lookupQuery.sourceId" maxlength="128" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="lookupLoading">{{ t('common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-descriptions v-if="lookupResult" :column="3" border>
        <el-descriptions-item :label="t('master.sourceDomain')">{{ lookupResult.sourceDomain }}</el-descriptions-item>
        <el-descriptions-item :label="t('master.sourceType')">{{ lookupResult.sourceType }}</el-descriptions-item>
        <el-descriptions-item :label="t('master.sourceId')">{{ lookupResult.sourceId }}</el-descriptions-item>
        <el-descriptions-item :label="t('master.targetType')">{{ lookupResult.targetType }}</el-descriptions-item>
        <el-descriptions-item :label="t('master.targetId')">
          <span class="omni-num">{{ lookupResult.targetId }}</span>
        </el-descriptions-item>
        <el-descriptions-item :label="t('master.statusLabel')">{{ lookupResult.status }}</el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-dialog v-model="importDialogVisible" :title="t('master.importMappings')" width="880px">
      <div class="import-toolbar">
        <span class="import-tip">{{ t('master.importHint') }}</span>
        <el-button size="small" @click="addImportRow">{{ t('master.addImportRow') }}</el-button>
      </div>
      <el-table :data="importRows" border size="small" style="width: 100%">
        <el-table-column :label="t('master.sourceDomain')" width="145">
          <template #default="{ row }">
            <el-select v-model="row.sourceDomain" size="small" @change="handleDomainChange(row)">
              <el-option label="CRM" value="CRM" />
              <el-option label="SRM" value="SRM" />
              <el-option label="PROCUREMENT" value="PROCUREMENT" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column :label="t('master.sourceType')" width="135">
          <template #default="{ row }">
            <el-select v-model="row.sourceType" size="small">
              <el-option label="CUSTOMER" value="CUSTOMER" />
              <el-option label="SUPPLIER" value="SUPPLIER" />
              <el-option label="MATERIAL" value="MATERIAL" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column :label="t('master.sourceId')" min-width="120">
          <template #default="{ row }">
            <el-input v-model="row.sourceId" size="small" maxlength="64" />
          </template>
        </el-table-column>
        <el-table-column :label="t('master.sourceCode')" min-width="130">
          <template #default="{ row }">
            <el-input v-model="row.sourceCode" size="small" maxlength="64" />
          </template>
        </el-table-column>
        <el-table-column :label="t('master.sourceName')" min-width="160">
          <template #default="{ row }">
            <el-input v-model="row.sourceName" size="small" maxlength="200" />
          </template>
        </el-table-column>
        <el-table-column :label="t('common.actions')" width="78" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" :disabled="importRows.length <= 1" @click="removeImportRow($index)">
              {{ t('common.delete') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-alert
        v-if="importResult"
        class="import-summary"
        type="success"
        :closable="false"
        show-icon
        :title="t('master.importSummaryToast', { created: importResult.created, mapped: importResult.mapped, reviews: importResult.reviews })"
      />

      <template #footer>
        <el-button @click="importDialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="importing" @click="submitImport">{{ t('master.submitImport') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resolveDialogVisible" :title="t('master.resolveReview')" width="460px">
      <el-form label-width="96px">
        <el-form-item :label="t('master.targetId')" required>
          <el-input v-model="resolveForm.targetId" inputmode="numeric" maxlength="20" />
        </el-form-item>
        <el-form-item :label="t('master.resolveNote')">
          <el-input v-model="resolveForm.note" type="textarea" :rows="3" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resolveDialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="resolving" @click="submitResolve">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.master-source-mapping-page {
  display: grid;
  gap: 16px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.import-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.import-tip {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.import-summary {
  margin-top: 12px;
}
</style>
