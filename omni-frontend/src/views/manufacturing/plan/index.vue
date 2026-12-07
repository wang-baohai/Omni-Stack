<script setup lang="ts">
/** 生产计划（MRP）独立页：运行 MRP 计划、展开建议行并确认下达生产工单。 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { confirmPlan, listPlans, runPlan, type PlanView } from '@/api/manufacturing'

const { t } = useI18n()
const router = useRouter()

const loading = ref(false)
const plans = ref<PlanView[]>([])
const unmappedSupplyWarnings = ref<string[]>([])
const planDialog = ref(false)
const planForm = reactive({
  requestId: '',
  legalEntityCode: 'LE-PILOT-01',
  warehouseCode: 'WH-PILOT-01',
  demandFrom: '2026-11-01',
  demandTo: '2026-12-31',
})

/** 加载 MRP 计划列表。 */
async function loadPlans() {
  loading.value = true
  try {
    plans.value = (await listPlans()).data.data
  } finally {
    loading.value = false
  }
}

function openPlanDialog() {
  planForm.requestId = `UI-MRP-${Date.now()}`
  planDialog.value = true
}

async function submitPlan() {
  const response = await runPlan(planForm)
  unmappedSupplyWarnings.value = response.data.data?.unmappedSupplyWarnings ?? []
  ElMessage.success(response.data.message || t('common.success'))
  planDialog.value = false
  await loadPlans()
}

/** 跳转至主数据来源映射页补齐未映射采购物料。 */
function goSourceMapping() {
  void router.push({
    path: '/admin/master/source-mapping',
    query: { domain: 'PROCUREMENT', type: 'MATERIAL' },
  })
}

async function confirm(plan: PlanView) {
  await confirmPlan(plan.id, `UI-CONFIRM-${plan.id}-${Date.now()}`)
  ElMessage.success(t('common.success'))
  await loadPlans()
}

onMounted(() => {
  void loadPlans()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="manufacturing-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.manufacturingPlan') }}</h1>
      </div>
      <div class="header-actions">
        <el-button @click="loadPlans">{{ t('common.refresh') }}</el-button>
        <el-button v-permission="'manufacturing:plan:create'" type="primary" @click="openPlanDialog">
          {{ t('manufacturingPage.runPlan') }}
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="unmappedSupplyWarnings.length > 0"
      type="warning"
      show-icon
      closable
      :title="t('manufacturingPage.unmappedSupplyWarningTitle', { items: unmappedSupplyWarnings.join(', ') })"
      @close="unmappedSupplyWarnings = []"
    >
      <template #default>
        <el-button link type="primary" @click="goSourceMapping">
          {{ t('manufacturingPage.unmappedSupplyWarningAction') }}
        </el-button>
      </template>
    </el-alert>

    <el-card shadow="never" class="omni-bento-card">
      <el-table v-loading="loading" :data="plans" border>
        <el-table-column prop="runNo" :label="t('manufacturingPage.runNo')" min-width="160" />
        <el-table-column prop="demandFrom" :label="t('manufacturingPage.demandFrom')" width="120" />
        <el-table-column prop="demandTo" :label="t('manufacturingPage.demandTo')" width="120" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="110" />
        <el-table-column :label="t('common.actions')" width="140">
          <template #default="{ row }">
            <el-button v-permission="'manufacturing:plan:create'" size="small" type="primary" @click="confirm(row)">
              {{ t('common.confirm') }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column type="expand">
          <template #default="{ row }">
            <el-table :data="row.lines" size="small" border>
              <el-table-column prop="suggestionType" :label="t('manufacturingPage.type')" width="110" />
              <el-table-column prop="skuCode" :label="t('manufacturingPage.sku')" />
              <el-table-column prop="suggestedQty" :label="t('manufacturingPage.suggestedQty')" width="120" />
              <el-table-column prop="dueDate" :label="t('manufacturingPage.dueDate')" width="120" />
              <el-table-column prop="status" :label="t('manufacturingPage.status')" width="110" />
            </el-table>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="planDialog" :title="t('manufacturingPage.runPlan')" width="480px">
      <el-form label-width="120px">
        <el-form-item :label="t('manufacturingPage.legalEntity')">
          <el-input v-model="planForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.warehouse')">
          <el-input v-model="planForm.warehouseCode" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.demandFrom')">
          <el-date-picker v-model="planForm.demandFrom" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.demandTo')">
          <el-date-picker v-model="planForm.demandTo" value-format="YYYY-MM-DD" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="planDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitPlan">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.manufacturing-page {
  display: grid;
  gap: 16px;
}

.header-actions {
  display: flex;
  gap: 8px;
}
</style>
