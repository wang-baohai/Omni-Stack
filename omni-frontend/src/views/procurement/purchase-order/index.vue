<script setup lang="ts">
/** 采购订单页面，跟踪询价定标后订单的发送、确认和收货进度。 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import {
  cancelProcurementPurchaseOrder,
  closeProcurementPurchaseOrder,
  confirmProcurementPurchaseOrder,
  createProcurementDirectOrder,
  deleteProcurementPurchaseOrder,
  getProcurementPurchaseOrder,
  listProcurementPurchaseOrders,
  sendProcurementPurchaseOrder,
  updateProcurementPurchaseOrder,
  type ProcurementPurchaseOrderDetail,
  type ProcurementPurchaseOrderStatus,
  type ProcurementPurchaseOrderSummary,
} from '@/api/procurement-purchase-order'
import PurchaseOrderTracker from '@/components/procurement/PurchaseOrderTracker.vue'
import TaxConfigurationSelect from '@/components/TaxConfigurationSelect.vue'
import { useOrderProjects } from '@/composables/useOrderProjects'
import { useSourceTaxConfigurations } from '@/composables/useSourceTaxConfigurations'

const { t } = useI18n()
const route = useRoute()
const loading = ref(false)
const rows = ref<ProcurementPurchaseOrderSummary[]>([])
const total = ref(0)
const currentPage = ref(1)
const pageSize = ref(10)
const query = reactive<{
  keyword: string
  status?: ProcurementPurchaseOrderStatus
  expectedDeliveryRange: string[]
}>({ keyword: '', status: undefined, expectedDeliveryRange: [] })

const statusMap = computed<Record<
  ProcurementPurchaseOrderStatus,
  { label: string; type: 'info' | 'primary' | 'warning' | 'success' | 'danger' }
>>(() => ({
  DRAFT: { label: t('procurementPurchaseOrderTracker.statusDraft'), type: 'info' },
  SENT: { label: t('procurementPurchaseOrderTracker.statusSent'), type: 'primary' },
  CONFIRMED: { label: t('procurementPurchaseOrderTracker.statusConfirmed'), type: 'success' },
  PARTIAL_RECEIVED: { label: t('procurementPurchaseOrderTracker.statusPartialReceived'), type: 'warning' },
  RECEIVED: { label: t('procurementPurchaseOrderTracker.statusReceived'), type: 'success' },
  CLOSED: { label: t('procurementPurchaseOrderTracker.statusClosed'), type: 'info' },
  CANCELLED: { label: t('procurementPurchaseOrderTracker.statusCancelled'), type: 'danger' },
}))

function statusInfo(status: ProcurementPurchaseOrderStatus) {
  return statusMap.value[status]
}

async function loadRows() {
  loading.value = true
  try {
    const response = await listProcurementPurchaseOrders({
      keyword: query.keyword.trim() || undefined,
      status: query.status,
      expectedDeliveryFrom: query.expectedDeliveryRange[0],
      expectedDeliveryTo: query.expectedDeliveryRange[1],
      page: currentPage.value,
      size: pageSize.value,
    })
    rows.value = response.data.data.records
    total.value = response.data.data.total
  } finally {
    loading.value = false
  }
}

function search() {
  currentPage.value = 1
  loadRows()
}

function resetQuery() {
  Object.assign(query, { keyword: '', status: undefined, expectedDeliveryRange: [] })
  search()
}

const editVisible = ref(false)
const formRef = ref<FormInstance>()
const editing = ref<ProcurementPurchaseOrderDetail>()
const editTaxLines = ref<{ id: string; name: string; configurationId?: string }[]>([])
const { taxConfigurations, loadTaxConfigurations } = useSourceTaxConfigurations('PURCHASE')
const form = reactive({
  title: '',
  expectedDeliveryDate: '',
  deliveryAddress: '',
  contactName: '',
  contactPhone: '',
  version: 0,
})
const rules = computed<FormRules>(() => ({
  title: [
    { required: true, message: t('procurementPurchaseOrderMessages.titleRequired'), trigger: 'blur' },
    { max: 200, message: t('procurementPurchaseOrderMessages.titleLength'), trigger: 'blur' },
  ],
  deliveryAddress: [
    { required: true, message: t('procurementPurchaseOrderMessages.addressRequired'), trigger: 'blur' },
    { max: 500, message: t('procurementPurchaseOrderMessages.addressLength'), trigger: 'blur' },
  ],
  contactName: [
    { required: true, message: t('procurementPurchaseOrderMessages.contactRequired'), trigger: 'blur' },
    { max: 100, message: t('procurementPurchaseOrderMessages.contactLength'), trigger: 'blur' },
  ],
  contactPhone: [
    { required: true, message: t('procurementPurchaseOrderMessages.phoneRequired'), trigger: 'blur' },
    { max: 50, message: t('procurementPurchaseOrderMessages.phoneLength'), trigger: 'blur' },
  ],
}))

async function openEdit(row: ProcurementPurchaseOrderSummary) {
  const response = await getProcurementPurchaseOrder(row.id)
  editing.value = response.data.data
  Object.assign(form, {
    title: response.data.data.title,
    expectedDeliveryDate: response.data.data.expectedDeliveryDate || '',
    deliveryAddress: response.data.data.deliveryAddress,
    contactName: response.data.data.contactName,
    contactPhone: response.data.data.contactPhone,
    version: response.data.data.version,
  })
  editVisible.value = true
  editTaxLines.value = response.data.data.status === 'DRAFT' ? response.data.data.lines.map(line => ({
    id: String(line.id),
    name: line.materialName,
    configurationId: line.taxSnapshot?.configuration.id,
  })) : []
  if (response.data.data.status === 'DRAFT') void loadTaxConfigurations(response.data.data.currencyCode)
}

async function save() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid || !editing.value) return
  const priorVersions = new Map(editing.value.lines.map(line => [String(line.id), line.taxSnapshot?.configuration.id]))
  const taxSelections = editTaxLines.value
    .filter(line => (line.configurationId || undefined) !== priorVersions.get(line.id))
    .map(line => ({ poLineId: line.id, taxConfigurationId: line.configurationId || null }))
  await updateProcurementPurchaseOrder(editing.value.id, {
    version: form.version,
    title: form.title.trim(),
    expectedDeliveryDate: form.expectedDeliveryDate || undefined,
    deliveryAddress: form.deliveryAddress.trim(),
    contactName: form.contactName.trim(),
    contactPhone: form.contactPhone.trim(),
    taxSelections: taxSelections.length ? taxSelections : undefined,
  })
  ElMessage.success(t('procurementPurchaseOrderMessages.updateSuccess'))
  editVisible.value = false
  await loadRows()
}

const directVisible = ref(false)
const directFormRef = ref<FormInstance>()
const directForm = reactive<{
  requestId: string
  legalEntityCode: string
  supplierId: string
  title: string
  currencyCode: string
  expectedDeliveryDate: string
  deliveryAddress: string
  contactName: string
  contactPhone: string
  lines: Array<{
    materialId: string
    projectId?: string
    taxConfigurationId?: string
    quantity: string
    unitPrice: string
    remark: string
  }>
}>({
  requestId: '',
  legalEntityCode: 'LE-PILOT-01',
  supplierId: '',
  title: '',
  currencyCode: 'CNY',
  expectedDeliveryDate: '',
  deliveryAddress: '',
  contactName: '',
  contactPhone: '',
  lines: [{ materialId: '', quantity: '1', unitPrice: '', remark: '' }],
})
const { canSelectProject, projectOptions, loadOrderProjects } = useOrderProjects(() => directForm.legalEntityCode)
const positiveId = /^[1-9]\d*$/
const directRules = computed<FormRules>(() => ({
  title: [
    { required: true, message: t('procurementPurchaseOrderMessages.titleRequired'), trigger: 'blur' },
    { max: 200, message: t('procurementPurchaseOrderMessages.titleLength'), trigger: 'blur' },
  ],
  deliveryAddress: [
    { required: true, message: t('procurementPurchaseOrderMessages.addressRequired'), trigger: 'blur' },
    { max: 500, message: t('procurementPurchaseOrderMessages.addressLength'), trigger: 'blur' },
  ],
  contactName: [
    { required: true, message: t('procurementPurchaseOrderMessages.contactRequired'), trigger: 'blur' },
    { max: 100, message: t('procurementPurchaseOrderMessages.contactLength'), trigger: 'blur' },
  ],
  contactPhone: [
    { required: true, message: t('procurementPurchaseOrderMessages.phoneRequired'), trigger: 'blur' },
    { max: 50, message: t('procurementPurchaseOrderMessages.phoneLength'), trigger: 'blur' },
  ],
}))

function openDirect() {
  directForm.requestId = `DIRECT-${Date.now()}`
  directForm.supplierId = ''
  directForm.title = ''
  directForm.expectedDeliveryDate = ''
  directForm.deliveryAddress = ''
  directForm.contactName = ''
  directForm.contactPhone = ''
  directForm.lines.splice(0, directForm.lines.length, {
    materialId: '',
    quantity: '1',
    unitPrice: '',
    remark: '',
  })
  directVisible.value = true
  void loadOrderProjects()
  void loadTaxConfigurations(directForm.currencyCode)
}

function refreshDirectTaxChoices() {
  directForm.lines.forEach(line => { line.taxConfigurationId = undefined })
  void loadTaxConfigurations(directForm.currencyCode)
}

function addDirectLine() {
  directForm.lines.push({ materialId: '', quantity: '1', unitPrice: '', remark: '' })
}

function removeDirectLine(index: number) {
  if (directForm.lines.length > 1) {
    directForm.lines.splice(index, 1)
  }
}

async function saveDirect() {
  const valid = await directFormRef.value?.validate().catch(() => false)
  if (!valid) return
  if (!positiveId.test(directForm.supplierId.trim())) {
    ElMessage.warning(t('procurementPurchaseOrderMessages.supplierRequired'))
    return
  }
  const lines = directForm.lines.map((line) => ({
    materialId: line.materialId.trim(),
    projectId: line.projectId || undefined,
    taxConfigurationId: line.taxConfigurationId || undefined,
    quantity: line.quantity.trim(),
    unitPrice: line.unitPrice.trim(),
    remark: line.remark.trim() || undefined,
  }))
  if (lines.some((line) => !positiveId.test(line.materialId)
      || !(Number(line.quantity) > 0) || !(Number(line.unitPrice) > 0))) {
    ElMessage.warning(t('procurementPurchaseOrderMessages.lineRequired'))
    return
  }
  await createProcurementDirectOrder({
    requestId: directForm.requestId,
    legalEntityCode: directForm.legalEntityCode,
    supplierId: directForm.supplierId.trim(),
    title: directForm.title.trim(),
    currencyCode: directForm.currencyCode,
    expectedDeliveryDate: directForm.expectedDeliveryDate || undefined,
    deliveryAddress: directForm.deliveryAddress.trim(),
    contactName: directForm.contactName.trim(),
    contactPhone: directForm.contactPhone.trim(),
    lines,
  })
  ElMessage.success(t('procurementPurchaseOrderMessages.directSuccess'))
  directVisible.value = false
  await loadRows()
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<ProcurementPurchaseOrderDetail>()

async function openDetail(id: number | string) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = undefined
  try {
    const response = await getProcurementPurchaseOrder(id)
    detail.value = response.data.data
  } finally {
    detailLoading.value = false
  }
}

watch(() => route.query.poId, id => {
  if (typeof id === 'string' && /^[1-9]\d{0,18}$/.test(id)) void openDetail(id)
}, { immediate: true })

const closeVisible = ref(false)
const closePending = ref(false)
const closeForm = reactive({ reason: '', waiveRemaining: false })
const canClose = computed(() => !!detail.value && ['CONFIRMED', 'PARTIAL_RECEIVED', 'RECEIVED'].includes(detail.value.status))
const hasRemaining = computed(() => detail.value?.lines.some(line => Number(line.remainingQuantity) > 0) ?? false)

function openClose() {
  Object.assign(closeForm, { reason: '', waiveRemaining: false })
  closeVisible.value = true
}

async function closeOrder() {
  if (!detail.value || !canClose.value || closePending.value || !closeForm.reason.trim()) return
  closePending.value = true
  try {
    const response = await closeProcurementPurchaseOrder(detail.value.id, {
      version: detail.value.version,
      reason: closeForm.reason.trim(),
      waiveRemaining: closeForm.waiveRemaining,
    })
    detail.value = response.data.data
    closeVisible.value = false
    await loadRows()
  } finally {
    closePending.value = false
  }
}

async function remove(row: ProcurementPurchaseOrderSummary) {
  try {
    await ElMessageBox.confirm(
      t('procurementPurchaseOrderMessages.deleteConfirm', { no: row.poNo }),
      t('procurementPurchaseOrderMessages.deleteTitle'),
      { type: 'warning' },
    )
    await deleteProcurementPurchaseOrder(row.id, row.version)
    ElMessage.success(t('procurementPurchaseOrderMessages.deleteSuccess'))
    await loadRows()
  } catch {
    // 用户取消或请求失败时保留当前列表。
  }
}

async function send(row: ProcurementPurchaseOrderSummary) {
  try {
    await ElMessageBox.confirm(
      t('procurementPurchaseOrderMessages.sendConfirm', { no: row.poNo }),
      t('procurementPurchaseOrderMessages.sendTitle'),
      { type: 'warning' },
    )
    await sendProcurementPurchaseOrder(row.id, row.version)
    ElMessage.success(t('procurementPurchaseOrderMessages.sendSuccess'))
  } finally {
    await loadRows()
  }
}

async function confirmOrder(row: ProcurementPurchaseOrderSummary) {
  try {
    await ElMessageBox.confirm(
      t('procurementPurchaseOrderMessages.confirmText', { no: row.poNo }),
      t('procurementPurchaseOrderMessages.confirmTitle'),
    )
    await confirmProcurementPurchaseOrder(row.id, row.version)
    ElMessage.success(t('procurementPurchaseOrderTracker.statusConfirmed'))
  } finally {
    await loadRows()
  }
}

async function cancelOrder(row: ProcurementPurchaseOrderSummary) {
  try {
    await ElMessageBox.confirm(
      t('procurementPurchaseOrderMessages.cancelConfirm', { no: row.poNo }),
      t('procurementPurchaseOrderMessages.cancelTitle'),
      { type: 'warning' },
    )
    await cancelProcurementPurchaseOrder(row.id, row.version)
    ElMessage.success(t('procurementPurchaseOrderMessages.cancelSuccess'))
  } finally {
    await loadRows()
  }
}

onMounted(loadRows)
</script>

<template>
  <div class="purchase-order-page">
    <el-alert
      type="info"
      :closable="false"
      show-icon
      :title="t('procurementPurchaseOrderPage.notice')"
    />

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>{{ t('procurementPurchaseOrderPage.title') }}</span>
          <div class="header-actions">
            <span class="header-tip">{{ t('procurementPurchaseOrderPage.headerTip') }}</span>
            <el-button
              v-permission="'procurement:purchase-order:create'"
              type="primary"
              size="small"
              @click="openDirect"
            >
              {{ t('procurementPurchaseOrderPage.directCreate') }}
            </el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" :model="query">
        <el-form-item :label="t('procurementPurchaseOrderPage.keyword')">
          <el-input
            v-model="query.keyword"
            clearable
            :placeholder="t('procurementPurchaseOrderPage.keywordPlaceholder')"
            @keyup.enter="search"
          />
        </el-form-item>
        <el-form-item :label="t('procurementPurchaseOrderPage.status')">
          <el-select v-model="query.status" clearable :placeholder="t('procurementPurchaseOrderPage.all')" style="width: 150px">
            <el-option
              v-for="(option, key) in statusMap"
              :key="key"
              :label="option.label"
              :value="key"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('procurementPurchaseOrderTracker.expectedDelivery')">
          <el-date-picker
            v-model="query.expectedDeliveryRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            :start-placeholder="t('procurementPurchaseOrderPage.startDate')"
            :end-placeholder="t('procurementPurchaseOrderPage.endDate')"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="search">{{ t('common.search') }}</el-button>
          <el-button @click="resetQuery">{{ t('common.reset') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" stripe>
        <el-table-column prop="poNo" :label="t('procurementPurchaseOrderTracker.orderNo')" min-width="180" />
        <el-table-column prop="title" :label="t('procurementPurchaseOrderTracker.orderTitle')" min-width="200" show-overflow-tooltip />
        <el-table-column
          prop="supplierNameSnapshot"
          :label="t('procurementPurchaseOrderTracker.supplier')"
          min-width="180"
          show-overflow-tooltip
        />
        <el-table-column :label="t('procurementPurchaseOrderTracker.orderAmount')" min-width="150" align="right">
          <template #default="{ row }">{{ row.totalAmount }} {{ row.currencyCode }}</template>
        </el-table-column>
        <el-table-column prop="expectedDeliveryDate" :label="t('procurementPurchaseOrderTracker.expectedDelivery')" min-width="120">
          <template #default="{ row }">{{ row.expectedDeliveryDate || '—' }}</template>
        </el-table-column>
        <el-table-column :label="t('procurementPurchaseOrderPage.status')" min-width="120">
          <template #default="{ row }">
            <el-tag :type="statusInfo(row.status).type">{{ statusInfo(row.status).label }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="contactPhoneMasked" :label="t('procurementPurchaseOrderTracker.contact')" min-width="130">
          <template #default="{ row }">{{ row.contactPhoneMasked || '—' }}</template>
        </el-table-column>
        <el-table-column :label="t('common.actions')" min-width="320" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row.id)">
              {{ t('procurementRequisitionPage.detail') }}
            </el-button>
            <el-button
              v-if="row.status === 'DRAFT'"
              v-permission="'procurement:purchase-order:update'"
              link
              type="primary"
              @click="openEdit(row)"
            >
              {{ t('procurementPurchaseOrderPage.editDelivery') }}
            </el-button>
            <el-button
              v-if="row.status === 'DRAFT'"
              v-permission="'procurement:purchase-order:send'"
              link
              type="success"
              @click="send(row)"
            >
              {{ t('procurementPurchaseOrderPage.send') }}
            </el-button>
            <el-button
              v-if="row.status === 'SENT'"
              v-permission="'procurement:purchase-order:confirm'"
              link
              type="success"
              @click="confirmOrder(row)"
            >
              {{ t('common.confirm') }}
            </el-button>
            <el-button
              v-if="row.status === 'DRAFT' && row.sourceType !== 'REPLACEMENT'"
              v-permission="'procurement:purchase-order:delete'"
              link
              type="danger"
              @click="remove(row)"
            >
              {{ t('common.delete') }}
            </el-button>
            <el-button
              v-if="['DRAFT', 'SENT', 'CONFIRMED'].includes(row.status)"
              v-permission="'procurement:purchase-order:cancel'"
              link
              type="danger"
              @click="cancelOrder(row)"
            >
              {{ t('common.cancel') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="currentPage"
        v-model:page-size="pageSize"
        class="pagination"
        background
        layout="total, sizes, prev, pager, next, jumper"
        :total="total"
        :page-sizes="[5, 10, 20, 50, 100]"
        @current-change="loadRows"
        @size-change="search"
      />
    </el-card>

    <el-dialog v-model="editVisible" :title="t('procurementPurchaseOrderPage.editDeliveryTitle')" width="640px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="auto">
        <el-form-item :label="t('procurementPurchaseOrderTracker.orderTitle')" prop="title">
          <el-input v-model="form.title" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item :label="t('procurementPurchaseOrderTracker.expectedDelivery')">
          <el-date-picker
            v-model="form.expectedDeliveryDate"
            type="date"
            value-format="YYYY-MM-DD"
            :placeholder="t('procurementPurchaseOrderPage.optional')"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('procurementPurchaseOrderTracker.deliveryAddress')" prop="deliveryAddress">
          <el-input v-model="form.deliveryAddress" type="textarea" :rows="3" maxlength="500" />
        </el-form-item>
        <el-form-item :label="t('procurementPurchaseOrderTracker.contact')" prop="contactName">
          <el-input v-model="form.contactName" maxlength="100" />
        </el-form-item>
        <el-form-item :label="t('procurementPurchaseOrderPage.contactPhone')" prop="contactPhone">
          <el-input v-model="form.contactPhone" maxlength="50" />
        </el-form-item>
        <template v-if="taxConfigurations.length || editTaxLines.some(line => line.configurationId)">
          <el-form-item v-for="line in editTaxLines" :key="line.id" :label="line.name">
            <TaxConfigurationSelect v-model="line.configurationId" :configurations="taxConfigurations" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button v-permission="'procurement:purchase-order:update'" type="primary" @click="save">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="directVisible" :title="t('procurementPurchaseOrderPage.directTitle')" width="900px">
      <el-form ref="directFormRef" :model="directForm" :rules="directRules" label-width="auto">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item :label="t('procurementPurchaseOrderTracker.orderTitle')" prop="title">
              <el-input v-model="directForm.title" maxlength="200" show-word-limit />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('procurementPurchaseOrderPage.supplierId')">
              <el-input v-model="directForm.supplierId" inputmode="numeric" maxlength="19" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('procurementPurchaseOrderPage.legalEntity')">
              <el-input v-model="directForm.legalEntityCode" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('procurementPurchaseOrderPage.currency')">
              <el-input v-model="directForm.currencyCode" maxlength="3" @change="refreshDirectTaxChoices" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('procurementPurchaseOrderTracker.expectedDelivery')">
              <el-date-picker
                v-model="directForm.expectedDeliveryDate"
                type="date"
                value-format="YYYY-MM-DD"
                :placeholder="t('procurementPurchaseOrderPage.optional')"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('procurementPurchaseOrderPage.contactPhone')" prop="contactPhone">
              <el-input v-model="directForm.contactPhone" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('procurementPurchaseOrderTracker.contact')" prop="contactName">
              <el-input v-model="directForm.contactName" maxlength="100" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item :label="t('procurementPurchaseOrderTracker.deliveryAddress')" prop="deliveryAddress">
              <el-input v-model="directForm.deliveryAddress" type="textarea" :rows="2" maxlength="500" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-divider content-position="left">{{ t('procurementPurchaseOrderPage.lineItems') }}</el-divider>
        <div
          v-for="(line, index) in directForm.lines"
          :key="index"
          class="direct-line"
        >
          <el-input
            v-model="line.materialId"
            inputmode="numeric"
            maxlength="19"
            :placeholder="t('procurementPurchaseOrderPage.materialId')"
            class="direct-material"
          />
          <el-select
            v-if="canSelectProject"
            v-model="line.projectId"
            filterable
            clearable
            :placeholder="t('projectPage.project')"
            class="direct-project"
          >
            <el-option
              v-for="project in projectOptions"
              :key="project.value"
              :label="project.label"
              :value="project.value"
            />
          </el-select>
          <TaxConfigurationSelect
            v-if="taxConfigurations.length" v-model="line.taxConfigurationId"
            :configurations="taxConfigurations" class="direct-project"
          />
          <el-input v-model="line.quantity" :placeholder="t('procurementPurchaseOrderPage.quantity')" />
          <el-input v-model="line.unitPrice" :placeholder="t('procurementPurchaseOrderPage.unitPrice')" />
          <el-input v-model="line.remark" :placeholder="t('procurementPurchaseOrderPage.remarkLabel')" />
          <el-button link type="danger" @click="removeDirectLine(index)">
            {{ t('procurementPurchaseOrderPage.removeLine') }}
          </el-button>
        </div>
        <el-button link type="primary" @click="addDirectLine">
          {{ t('procurementPurchaseOrderPage.addLine') }}
        </el-button>
      </el-form>
      <template #footer>
        <el-button @click="directVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button v-permission="'procurement:purchase-order:create'" type="primary" @click="saveDirect">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="t('procurementPurchaseOrderPage.detailTitle')" size="76%">
      <div v-loading="detailLoading">
        <el-space v-if="detail" class="detail-actions" wrap>
          <el-button v-if="canClose" v-permission="'procurement:purchase-order:close'" @click="openClose">
            {{ t('procurementReturnPage.closeOrder') }}
          </el-button>
          <router-link
            v-permission="'procurement:purchase-return:list'"
            :to="{ path: '/admin/procurement/overview', query: { poId: String(detail.id) } }"
          >
            {{ t('procurementReturnPage.title') }}
          </router-link>
        </el-space>
        <PurchaseOrderTracker :order-detail="detail" />
        <template v-if="detail?.close">
          <h3>{{ t('procurementReturnPage.closeSnapshot') }}</h3>
          <el-descriptions :column="2" border>
            <el-descriptions-item :label="t('procurementReturnPage.closeOrder')">{{ detail.close.closeNo }}</el-descriptions-item>
            <el-descriptions-item :label="t('procurementReturnPage.closedAt')">{{ detail.close.closedTime }}</el-descriptions-item>
            <el-descriptions-item :label="t('procurementReturnPage.closedBy')">{{ detail.close.closedBy || detail.close.closedByUserId }}</el-descriptions-item>
            <el-descriptions-item :label="t('procurementReturnPage.reason')">{{ detail.close.reason }}</el-descriptions-item>
          </el-descriptions>
          <el-table :data="detail.close.lines" row-key="poLineId">
            <el-table-column prop="poLineId" :label="t('procurementReturnPage.orderLineId')" min-width="130" />
            <el-table-column prop="receivedQty" :label="t('procurementReturnPage.qualifiedQty')" min-width="100" />
            <el-table-column prop="returnedQty" :label="t('procurementReturnPage.returnedQty')" min-width="100" />
            <el-table-column prop="waivedQty" :label="t('procurementReturnPage.waivedQty')" min-width="110" />
            <el-table-column prop="invoiceEligibleQty" :label="t('procurementReturnPage.invoiceEligibleQty')" min-width="110" />
          </el-table>
        </template>
      </div>
    </el-drawer>

    <el-dialog
      v-model="closeVisible" :title="t('procurementReturnPage.closeOrder')" width="min(500px, 95vw)"
      :close-on-click-modal="!closePending" :close-on-press-escape="!closePending" :show-close="!closePending"
    >
      <el-form :disabled="closePending" label-position="top" @submit.prevent="closeOrder">
        <el-form-item :label="t('procurementReturnPage.reason')" required>
          <el-input v-model="closeForm.reason" type="textarea" :maxlength="500" />
        </el-form-item>
        <el-checkbox v-model="closeForm.waiveRemaining">{{ t('procurementReturnPage.waiveRemaining') }}</el-checkbox>
      </el-form>
      <template #footer>
        <el-button :disabled="closePending" @click="closeVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button
          v-permission="'procurement:purchase-order:close'" type="primary" :loading="closePending"
          :disabled="!closeForm.reason.trim() || (hasRemaining && !closeForm.waiveRemaining)" @click="closeOrder"
        >
          {{ t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.purchase-order-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-actions {
  margin-bottom: 12px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.header-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.direct-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.direct-material {
  min-width: 160px;
}

.direct-project {
  min-width: 155px;
}

.pagination {
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
