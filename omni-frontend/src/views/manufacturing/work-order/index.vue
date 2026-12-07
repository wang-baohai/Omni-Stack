<script setup lang="ts">
/** 生产工单独立页：工单下达、领料、工序报工、质检判定、完工入库、批次追溯与成本钻取。 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  completeWorkOrder,
  confirmOperation,
  getGenealogy,
  issueMaterials,
  listWorkOrders,
  recordQc,
  releaseWorkOrder,
  type GenealogyView,
  type WorkOrderView,
} from '@/api/manufacturing'

const router = useRouter()
const { t } = useI18n()

const loading = ref(false)
const workOrders = ref<WorkOrderView[]>([])
const selectedWorkOrder = ref<WorkOrderView>()
const genealogy = ref<GenealogyView[]>([])
const genealogyDialog = ref(false)

const issueDialog = ref(false)
const issueForm = reactive({
  actionId: '',
  warehouseCode: 'WH-PILOT-01',
  businessDate: '',
  componentSkuCode: '',
  quantity: '',
  batchNo: '',
})

const operationDialog = ref(false)
const operationSubmitting = ref(false)
const operationForm = reactive({
  operationId: 0,
  actionId: '',
  businessDate: '',
  confirmedQty: '',
  confirmedMinutes: '',
})

const qcDialog = ref(false)
const qcForm = reactive({
  actionId: '',
  inspectedQty: '',
  passedQty: '',
  failedQty: '0',
  failDisposition: 'QUARANTINE',
  batchNo: '',
})

const completeDialog = ref(false)
const completeForm = reactive({
  actionId: '',
  qcResultId: 0,
  unitCost: '',
  warehouseCode: 'WH-PILOT-01',
  businessDate: '',
  fgBatchNo: '',
})

/** 加载生产工单列表。 */
async function loadWorkOrders() {
  loading.value = true
  try {
    workOrders.value = (await listWorkOrders()).data.data
    if (!selectedWorkOrder.value && workOrders.value.length > 0) {
      selectedWorkOrder.value = workOrders.value[0]
    }
  } finally {
    loading.value = false
  }
}

async function release(workOrder: WorkOrderView) {
  const response = await releaseWorkOrder(workOrder.id, `UI-REL-${workOrder.id}-${Date.now()}`)
  ElMessage.success(response.data.message || t('common.success'))
  await loadWorkOrders()
}

function openIssue(workOrder: WorkOrderView) {
  selectedWorkOrder.value = workOrder
  issueForm.actionId = `UI-ISS-${workOrder.id}-${Date.now()}`
  issueForm.businessDate = ''
  issueForm.componentSkuCode = ''
  issueForm.quantity = ''
  issueForm.batchNo = ''
  issueDialog.value = true
}

async function submitIssue() {
  if (!selectedWorkOrder.value || !issueForm.businessDate) return
  await issueMaterials(selectedWorkOrder.value.id, {
    actionId: issueForm.actionId,
    warehouseCode: issueForm.warehouseCode,
    businessDate: issueForm.businessDate,
    lines: [{
      componentSkuCode: issueForm.componentSkuCode,
      quantity: issueForm.quantity,
      batchNo: issueForm.batchNo || undefined,
    }],
  })
  ElMessage.success(t('common.success'))
  issueDialog.value = false
  await loadWorkOrders()
}

function openOperation(workOrder: WorkOrderView) {
  const operation = workOrder.operations.find((row) => row.status !== 'CONFIRMED')
  if (!operation) return
  selectedWorkOrder.value = workOrder
  operationForm.operationId = operation.id
  operationForm.actionId = `UI-OP-${workOrder.id}-${Date.now()}`
  operationForm.confirmedQty = workOrder.quantity
  operationForm.confirmedMinutes = ''
  operationForm.businessDate = ''
  operationDialog.value = true
}

async function submitOperation() {
  const workOrder = selectedWorkOrder.value
  if (!workOrder || !operationForm.operationId || !operationForm.businessDate || !operationForm.confirmedMinutes.trim()) return
  operationSubmitting.value = true
  try {
    await confirmOperation(workOrder.id, operationForm.operationId, {
      actionId: operationForm.actionId,
      confirmedQty: operationForm.confirmedQty,
      confirmedMinutes: operationForm.confirmedMinutes,
      businessDate: operationForm.businessDate,
    })
    operationDialog.value = false
    await loadWorkOrders()
  } finally {
    operationSubmitting.value = false
  }
}

function openQc(workOrder: WorkOrderView) {
  selectedWorkOrder.value = workOrder
  qcForm.actionId = `UI-QC-${workOrder.id}-${Date.now()}`
  qcForm.inspectedQty = ''
  qcForm.passedQty = ''
  qcForm.failedQty = '0'
  qcForm.batchNo = `FG-${workOrder.id}-${Date.now()}`
  qcDialog.value = true
}

async function submitQc() {
  if (!selectedWorkOrder.value) return
  await recordQc(selectedWorkOrder.value.id, qcForm)
  ElMessage.success(t('common.success'))
  qcDialog.value = false
  await loadWorkOrders()
}

function openComplete(workOrder: WorkOrderView) {
  selectedWorkOrder.value = workOrder
  const qc = workOrder.qcResults[workOrder.qcResults.length - 1]
  completeForm.actionId = `UI-COMP-${workOrder.id}-${Date.now()}`
  completeForm.businessDate = ''
  completeForm.qcResultId = qc ? qc.id : 0
  completeForm.fgBatchNo = qc ? qc.batchNo : ''
  completeForm.unitCost = ''
  completeDialog.value = true
}

async function submitComplete() {
  if (!selectedWorkOrder.value || !completeForm.businessDate) return
  await completeWorkOrder(selectedWorkOrder.value.id, {
    actionId: completeForm.actionId,
    qcResultId: completeForm.qcResultId,
    unitCost: completeForm.unitCost || undefined,
    warehouseCode: completeForm.warehouseCode,
    businessDate: completeForm.businessDate,
    fgBatchNo: completeForm.fgBatchNo || undefined,
  })
  ElMessage.success(t('common.success'))
  completeDialog.value = false
  await loadWorkOrders()
}

function openCosts(workOrder: WorkOrderView) {
  void router.push({
    path: '/admin/manufacturing/cost',
    query: { workOrderId: String(workOrder.id) },
  })
}

async function openGenealogy(workOrder: WorkOrderView) {
  genealogy.value = (await getGenealogy(workOrder.id)).data.data
  genealogyDialog.value = true
}

onMounted(() => {
  void loadWorkOrders()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="manufacturing-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.manufacturingWorkOrder') }}</h1>
      </div>
      <el-button :loading="loading" @click="loadWorkOrders">{{ t('common.refresh') }}</el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-table v-loading="loading" :data="workOrders" border>
        <el-table-column prop="workOrderNo" :label="t('manufacturingPage.workOrderNo')" min-width="170" />
        <el-table-column prop="productSkuCode" :label="t('manufacturingPage.product')" min-width="130" />
        <el-table-column prop="quantity" :label="t('manufacturingPage.quantity')" width="100" />
        <el-table-column prop="completedQty" :label="t('manufacturingPage.completedQty')" width="110" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="120" />
        <el-table-column prop="endingWip" :label="t('manufacturingPage.endingWip')" width="120" />
        <el-table-column :label="t('common.actions')" min-width="430">
          <template #default="{ row }">
            <el-button v-permission="'manufacturing:work-order:release'" size="small" @click="release(row)">
              {{ t('manufacturingPage.release') }}
            </el-button>
            <el-button v-permission="'manufacturing:work-order:issue'" size="small" type="primary" @click="openIssue(row)">
              {{ t('manufacturingPage.issue') }}
            </el-button>
            <el-button
              v-permission="'manufacturing:work-order:confirm-operation'"
              :disabled="row.operations.every((operation: { status: string }) => operation.status === 'CONFIRMED')"
              size="small"
              @click="openOperation(row)"
            >
              {{ t('manufacturingPage.confirmOperation') }}
            </el-button>
            <el-button v-permission="'manufacturing:qc:judge'" size="small" type="warning" @click="openQc(row)">
              {{ t('manufacturingPage.qc') }}
            </el-button>
            <el-button v-permission="'manufacturing:work-order:complete'" size="small" type="success" @click="openComplete(row)">
              {{ t('manufacturingPage.complete') }}
            </el-button>
            <el-button size="small" @click="openCosts(row)">
              {{ t('manufacturingPage.costs') }}
            </el-button>
            <el-button size="small" @click="openGenealogy(row)">
              {{ t('manufacturingPage.genealogy') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="issueDialog" :title="t('manufacturingPage.issue')" width="480px">
      <el-form label-width="120px">
        <el-form-item :label="t('manufacturingPage.warehouse')">
          <el-input v-model="issueForm.warehouseCode" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.businessDate')" required>
          <el-date-picker v-model="issueForm.businessDate" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.component')">
          <el-input v-model="issueForm.componentSkuCode" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.quantity')">
          <el-input v-model="issueForm.quantity" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.batchNo')">
          <el-input v-model="issueForm.batchNo" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="issueDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :disabled="!issueForm.businessDate" @click="submitIssue">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="qcDialog" :title="t('manufacturingPage.qc')" width="480px">
      <el-form label-width="120px">
        <el-form-item :label="t('manufacturingPage.inspectedQty')">
          <el-input v-model="qcForm.inspectedQty" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.passedQty')">
          <el-input v-model="qcForm.passedQty" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.failedQty')">
          <el-input v-model="qcForm.failedQty" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.disposition')">
          <el-select v-model="qcForm.failDisposition">
            <el-option label="QUARANTINE" value="QUARANTINE" />
            <el-option label="SCRAP" value="SCRAP" />
            <el-option label="NONE" value="NONE" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.batchNo')">
          <el-input v-model="qcForm.batchNo" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="qcDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitQc">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="completeDialog" :title="t('manufacturingPage.complete')" width="480px">
      <el-form label-width="140px">
        <el-form-item :label="t('manufacturingPage.qcResultId')">
          <el-input v-model.number="completeForm.qcResultId" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.unitCost')">
          <el-input v-model="completeForm.unitCost" :placeholder="t('manufacturingPage.autoCost')" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.warehouse')">
          <el-input v-model="completeForm.warehouseCode" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.businessDate')" required>
          <el-date-picker v-model="completeForm.businessDate" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.fgBatchNo')">
          <el-input v-model="completeForm.fgBatchNo" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="completeDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :disabled="!completeForm.businessDate" @click="submitComplete">
          {{ t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="operationDialog" :title="t('manufacturingPage.confirmOperation')" width="480px">
      <el-form label-width="140px">
        <el-form-item :label="t('manufacturingPage.operation')">
          <el-select v-model="operationForm.operationId">
            <el-option
              v-for="operation in selectedWorkOrder?.operations.filter((item) => item.status !== 'CONFIRMED')"
              :key="operation.id"
              :label="operation.operationName"
              :value="operation.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.operationDate')">
          <el-date-picker v-model="operationForm.businessDate" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.quantity')">
          <el-input v-model="operationForm.confirmedQty" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.operationMinutes')">
          <el-input v-model="operationForm.confirmedMinutes" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="operationDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button
          type="primary"
          :loading="operationSubmitting"
          :disabled="!operationForm.businessDate || !operationForm.confirmedQty.trim() || !operationForm.confirmedMinutes.trim()"
          @click="submitOperation"
        >
          {{ t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="genealogyDialog" :title="t('manufacturingPage.genealogy')" width="min(960px, 94vw)">
      <el-table :data="genealogy" border>
        <el-table-column prop="fgBatchNo" :label="t('manufacturingPage.fgBatchNo')" />
        <el-table-column prop="componentSkuCode" :label="t('manufacturingPage.component')" />
        <el-table-column prop="componentBatchNo" :label="t('manufacturingPage.batchNo')" />
        <el-table-column prop="issuedQty" :label="t('manufacturingPage.issuedBatchQty')" width="110" />
        <el-table-column prop="consumedQty" :label="t('manufacturingPage.quantity')" width="110" />
        <el-table-column :label="t('manufacturingPage.returnTrace')" min-width="220">
          <template #default="{ row }">
            <span v-if="row.returnSources == null">{{ t('manufacturingPage.traceUnavailable') }}</span>
            <span v-else-if="row.returnSources.length === 0">—</span>
            <div v-for="source in row.returnSources ?? []" :key="source.allocationId" class="return-trace">
              {{ source.sourceActionId }} · {{ source.quantity }}
            </div>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.manufacturing-page {
  display: grid;
  gap: 16px;
}

.return-trace {
  overflow-wrap: anywhere;
}
</style>
