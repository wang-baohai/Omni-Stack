<script setup lang="ts">
/** 工单成本与追溯独立页：按工单查询成本归集、报废分配、过账重试与领退料批次追溯。 */
import { onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  getCostTrace,
  getGenealogy,
  listWorkOrders,
  retryCostAllocation,
  retryOperationCost,
  type CostTraceView,
  type GenealogyView,
  type WorkOrderView,
} from '@/api/manufacturing'

const route = useRoute()
const { t } = useI18n()

const loading = ref(false)
const workOrders = ref<WorkOrderView[]>([])
const selectedWorkOrderId = ref<number>()
const costTrace = ref<CostTraceView>()
const genealogy = ref<GenealogyView[]>([])
const genealogyDialog = ref(false)
const retryingCost = ref<number>()
const retryingAllocation = ref<number>()

/** 加载指定工单的成本归集与分配明细。 */
async function loadCosts(workOrderId?: number) {
  const id = workOrderId ?? selectedWorkOrderId.value
  if (!id) return
  loading.value = true
  try {
    costTrace.value = (await getCostTrace(id)).data.data
  } finally {
    loading.value = false
  }
}

async function retryCost(id: number) {
  if (!selectedWorkOrderId.value) return
  retryingCost.value = id
  try {
    await retryOperationCost(selectedWorkOrderId.value, id)
    await loadCosts(selectedWorkOrderId.value)
  } finally {
    retryingCost.value = undefined
  }
}

async function retryAllocation(id: number) {
  if (!selectedWorkOrderId.value) return
  retryingAllocation.value = id
  try {
    await retryCostAllocation(selectedWorkOrderId.value, id)
    await loadCosts(selectedWorkOrderId.value)
  } finally {
    retryingAllocation.value = undefined
  }
}

async function openGenealogy() {
  if (!selectedWorkOrderId.value) return
  genealogy.value = (await getGenealogy(selectedWorkOrderId.value)).data.data
  genealogyDialog.value = true
}

watch(
  () => route.query.workOrderId,
  (val) => {
    const parsed = Number(val)
    if (Number.isInteger(parsed) && parsed > 0) {
      selectedWorkOrderId.value = parsed
      void loadCosts(parsed)
    }
  },
)

onMounted(async () => {
  workOrders.value = (await listWorkOrders()).data.data
  const fromQuery = Number(route.query.workOrderId)
  if (Number.isInteger(fromQuery) && fromQuery > 0) {
    selectedWorkOrderId.value = fromQuery
  } else if (workOrders.value.length > 0) {
    selectedWorkOrderId.value = workOrders.value[0].id
  }
  if (selectedWorkOrderId.value) {
    await loadCosts(selectedWorkOrderId.value)
  }
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="manufacturing-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.manufacturingCost') }}</h1>
      </div>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-select
          v-model="selectedWorkOrderId"
          style="width: 280px"
          :placeholder="t('manufacturingPage.selectWorkOrder')"
          @change="loadCosts()"
        >
          <el-option
            v-for="wo in workOrders"
            :key="wo.id"
            :label="`${wo.workOrderNo} (${wo.productSkuCode})`"
            :value="wo.id"
          />
        </el-select>
        <el-button type="primary" :disabled="!selectedWorkOrderId" @click="loadCosts()">
          {{ t('common.refresh') }}
        </el-button>
        <el-button :disabled="!selectedWorkOrderId" @click="openGenealogy">
          {{ t('manufacturingPage.genealogy') }}
        </el-button>
      </div>

      <el-descriptions v-if="costTrace" :column="4" border>
        <el-descriptions-item :label="t('manufacturingPage.collectedCost')">
          {{ costTrace.collectedCost }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('manufacturingPage.allocatedCost')">
          {{ costTrace.allocatedCost }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('manufacturingPage.scrapCost')">
          {{ costTrace.scrapCost }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('manufacturingPage.endingWip')">
          {{ costTrace.endingWip }}
        </el-descriptions-item>
      </el-descriptions>

      <el-table v-if="costTrace" :data="costTrace.collections" border class="mt">
        <el-table-column prop="sourceType" :label="t('manufacturingPage.type')" width="130" />
        <el-table-column prop="sourceActionId" :label="t('manufacturingPage.source')" min-width="220" />
        <el-table-column prop="amount" :label="t('manufacturingPage.amount')" width="120" />
        <el-table-column prop="period" :label="t('manufacturingPage.period')" width="110" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="120" />
        <el-table-column prop="operationMinutes" :label="t('manufacturingPage.operationMinutes')" width="115" />
        <el-table-column prop="ratePerHour" :label="t('manufacturingPage.ratePerHour')" width="115" />
        <el-table-column prop="rateApprovalRef" :label="t('manufacturingPage.approvalRef')" min-width="140" />
        <el-table-column prop="voucherId" :label="t('manufacturingPage.voucher')" min-width="180" />
        <el-table-column prop="postingRuleVersion" :label="t('manufacturingPage.postingRule')" min-width="145" />
        <el-table-column prop="postingFailure" :label="t('manufacturingPage.postingFailure')" min-width="145" />
        <el-table-column :label="t('common.actions')" width="100">
          <template #default="{ row }">
            <el-button
              v-if="row.operationId && row.status !== 'COLLECTED'"
              v-permission="'manufacturing:work-order:confirm-operation'"
              size="small"
              :loading="retryingCost === row.id"
              @click="retryCost(row.id)"
            >
              {{ t('common.retry') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-table v-if="costTrace" :data="costTrace.allocations" border class="mt">
        <el-table-column prop="allocationType" :label="t('manufacturingPage.type')" width="130" />
        <el-table-column prop="allocatedAmount" :label="t('manufacturingPage.amount')" width="120" />
        <el-table-column prop="residualWip" :label="t('manufacturingPage.endingWip')" width="120" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="120" />
        <el-table-column prop="voucherId" :label="t('manufacturingPage.voucher')" width="130" />
        <el-table-column prop="failureMessage" :label="t('manufacturingPage.postingFailure')" min-width="160" />
        <el-table-column :label="t('common.actions')" width="100">
          <template #default="{ row }">
            <el-button
              v-if="row.allocationType === 'SCRAP' && row.status === 'PENDING'"
              v-permission="'manufacturing:work-order:complete'"
              size="small"
              :loading="retryingAllocation === row.id"
              @click="retryAllocation(row.id)"
            >
              {{ t('common.retry') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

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

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.mt {
  margin-top: 12px;
}

.return-trace {
  overflow-wrap: anywhere;
}
</style>
