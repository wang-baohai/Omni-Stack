<script setup lang="ts">
/** 销售订单与履约独立页：订单明细查看、出库交付、销退及库存过账回执。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import StockPostingResults from '@/components/StockPostingResults.vue'
import TaxAmounts from '@/components/TaxAmounts.vue'
import {
  deliver,
  getOrder,
  listFulfillments,
  listOrders,
  returnGoods,
  type FulfillmentView,
  type OrderLineView,
  type OrderView,
  type SalesLineView,
} from '@/api/sales'

const { t } = useI18n()

const loading = ref(false)
const orders = ref<OrderView[]>([])
const selectedOrder = ref<OrderView>()
const fulfillments = ref<FulfillmentView[]>([])

const deliverDialog = ref(false)
const deliverForm = reactive({ lineId: '', quantity: '', actionId: '' })
const returnDialog = ref(false)
const returnForm = reactive({
  lineId: '',
  quantity: '',
  actionId: '',
  deliverActionId: '',
})

const lineDeliveries = computed(() =>
  fulfillments.value.filter(
    (row) => row.actionType === 'DELIVER' && row.status === 'POSTED' && String(row.orderLineId) === returnForm.lineId,
  ),
)

function hasTaxSnapshot(lines: SalesLineView[]) {
  return lines.some((line) => line.taxSnapshot)
}

/** 加载销售订单列表。 */
async function loadOrders() {
  loading.value = true
  try {
    orders.value = (await listOrders()).data.data.records
  } finally {
    loading.value = false
  }
}

async function selectOrder(order: OrderView) {
  selectedOrder.value = (await getOrder(order.id)).data.data
  fulfillments.value = (await listFulfillments(order.id)).data.data
}

function openDeliver(lineId: OrderLineView['id']) {
  deliverForm.lineId = String(lineId)
  deliverForm.actionId = `UI-DEL-${lineId}-${Date.now()}`
  deliverDialog.value = true
}

async function submitDeliver() {
  if (!selectedOrder.value) return
  await deliver(selectedOrder.value.id, deliverForm)
  ElMessage.success(t('common.success'))
  deliverDialog.value = false
  await selectOrder(selectedOrder.value)
}

function openReturn(lineId: OrderLineView['id']) {
  returnForm.lineId = String(lineId)
  returnForm.actionId = `UI-RET-${lineId}-${Date.now()}`
  returnForm.deliverActionId = ''
  returnDialog.value = true
}

async function submitReturn() {
  if (!selectedOrder.value) return
  await returnGoods(selectedOrder.value.id, returnForm)
  ElMessage.success(t('common.success'))
  returnDialog.value = false
  await selectOrder(selectedOrder.value)
}

onMounted(() => {
  void loadOrders()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="sales-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.salesOrder') }}</h1>
      </div>
      <el-button :loading="loading" @click="loadOrders">{{ t('common.refresh') }}</el-button>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <el-table :data="orders" border style="width: 100%" @row-click="selectOrder">
        <el-table-column prop="orderNo" :label="t('salesPage.orderNo')" min-width="220" show-overflow-tooltip />
        <el-table-column prop="partnerId" :label="t('salesPage.partner')" min-width="120" />
        <el-table-column prop="currencyCode" :label="t('financePage.currency')" width="100" />
        <el-table-column prop="totalAmount" :label="t('financePage.amount')" min-width="130" />
        <el-table-column prop="status" :label="t('financePage.status')" min-width="120" />
        <el-table-column :label="t('common.actions')" width="140" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click.stop="selectOrder(row)">
              {{ t('salesPage.detail') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <template v-if="selectedOrder">
        <h4 class="section-title">{{ selectedOrder.orderNo }}</h4>
        <el-table :data="selectedOrder.lines" border>
          <el-table-column prop="lineNo" :label="t('salesPage.line')" width="80" />
          <el-table-column prop="skuCode" :label="t('manufacturingPage.sku')" width="140" />
          <el-table-column prop="projectId" :label="t('projectPage.project')" min-width="160" />
          <el-table-column prop="quantity" :label="t('manufacturingPage.quantity')" width="110" />
          <el-table-column prop="unitPrice" :label="t('salesPage.unitPrice')" width="120" />
          <el-table-column v-if="hasTaxSnapshot(selectedOrder.lines)" :label="t('financeTax.configuration')" min-width="170">
            <template #default="{ row }"><TaxAmounts :snapshot="row.taxSnapshot" /></template>
          </el-table-column>
          <el-table-column prop="fulfilledQty" :label="t('salesPage.fulfilled')" width="110" />
          <el-table-column prop="returnedQty" :label="t('salesPage.returned')" width="110" />
          <el-table-column :label="t('common.actions')" width="200" fixed="right">
            <template #default="{ row }">
              <el-button
                v-permission="'sales:fulfillment:create'"
                size="small"
                type="primary"
                @click="openDeliver(row.id)"
              >
                {{ t('salesPage.deliver') }}
              </el-button>
              <el-button
                v-permission="'sales:fulfillment:create'"
                size="small"
                type="warning"
                @click="openReturn(row.id)"
              >
                {{ t('salesPage.returnGoods') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <h4 class="section-title">{{ t('salesPage.fulfillments') }}</h4>
        <el-table :data="fulfillments" border>
          <el-table-column prop="actionType" :label="t('salesPage.actionType')" width="130" />
          <el-table-column prop="actionId" :label="t('financePage.sourceAction')" min-width="200" />
          <el-table-column prop="projectId" :label="t('projectPage.project')" min-width="160" />
          <el-table-column prop="quantity" :label="t('manufacturingPage.quantity')" width="110" />
          <el-table-column prop="status" :label="t('financePage.status')" width="120" />
          <el-table-column prop="value" :label="t('financePage.amount')" width="120" />
          <el-table-column :label="t('stockPosting.title')" min-width="220">
            <template #default="{ row }">
              <StockPostingResults :results="row.postingResults" />
            </template>
          </el-table-column>
        </el-table>
      </template>
    </el-card>

    <el-dialog v-model="deliverDialog" :title="t('salesPage.deliver')" width="420px">
      <el-form label-width="120px">
        <el-form-item :label="t('manufacturingPage.quantity')">
          <el-input v-model="deliverForm.quantity" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deliverDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitDeliver">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="returnDialog" :title="t('salesPage.returnGoods')" width="440px">
      <el-form label-width="140px">
        <el-form-item :label="t('manufacturingPage.quantity')">
          <el-input v-model="returnForm.quantity" />
        </el-form-item>
        <el-form-item :label="t('salesPage.deliverActionId')">
          <el-select v-model="returnForm.deliverActionId" filterable>
            <el-option
              v-for="delivery in lineDeliveries"
              :key="delivery.actionId"
              :label="delivery.actionId"
              :value="delivery.actionId"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="returnDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :disabled="!returnForm.deliverActionId" @click="submitReturn">
          {{ t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.sales-page {
  display: grid;
  gap: 16px;
}

.section-title {
  margin: 16px 0 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--omni-text-primary);
}
</style>
