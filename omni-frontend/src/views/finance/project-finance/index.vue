<script setup lang="ts">
/** 项目费控与付款独立页：查看项目利润、费用申请台账及借支/报销付款流。 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import ProjectProfitReport from '@/components/ProjectProfitReport.vue'
import { useProjectProfit } from '@/composables/useProjectProfit'
import { usePermissionStore } from '@/stores/permission'
import { createProjectExpense, listProjectExpenses, type ExpenseView } from '@/api/finance'
import { listProjects, type ProjectView } from '@/api/project'
import ProjectPayments from './ProjectPayments.vue'

const { t } = useI18n()
const permissionStore = usePermissionStore()

const loading = ref(false)
const period = ref('2026-11')
const projects = ref<ProjectView[]>([])
const selectedProjectId = ref('')
const expenses = ref<ExpenseView[]>([])
const { profit, loadProfit, canRead: canReadProfit } = useProjectProfit(selectedProjectId, period)
const canReadProjectCosts = computed(() => permissionStore.hasPermission('finance:read'))
let projectRequestVersion = 0

const expenseDialog = ref(false)
const expenseForm = reactive({ actionId: '', expenseType: 'TRAVEL', amount: '', description: '' })

watch([selectedProjectId, () => permissionStore.permissions], () => {
  projectRequestVersion++
  expenses.value = []
}, { flush: 'sync' })

/** 加载当前所选项目的利润及费用台账。 */
async function loadProject() {
  const projectId = selectedProjectId.value
  const version = ++projectRequestVersion
  loading.value = true
  try {
    await loadProfit()
    if (!projectId || version !== projectRequestVersion || !canReadProjectCosts.value) return
    const expenseResponse = await listProjectExpenses(projectId)
    if (version === projectRequestVersion && canReadProjectCosts.value) {
      expenses.value = expenseResponse.data.data
    }
  } finally {
    if (version === projectRequestVersion) loading.value = false
  }
}

async function loadProjects() {
  projects.value = (await listProjects()).data.data
  if (!selectedProjectId.value && projects.value.length > 0) {
    selectedProjectId.value = String(projects.value[0].id)
    await loadProject()
  }
}

function openExpenseDialog() {
  expenseForm.actionId = `UI-EXP-${Date.now()}`
  expenseDialog.value = true
}

async function submitExpense() {
  await createProjectExpense({
    ...expenseForm,
    projectId: selectedProjectId.value,
  })
  ElMessage.success(t('common.success'))
  expenseDialog.value = false
  await loadProject()
}

onMounted(() => {
  void loadProjects()
})
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeProjectFinance') }}</h1>
      </div>
      <el-button v-permission="'finance:expense:create'" type="primary" @click="openExpenseDialog">
        {{ t('financePage.newExpense') }}
      </el-button>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-input v-model="period" style="width: 120px" :placeholder="t('financePage.period')" />
        <el-select v-model="selectedProjectId" style="width: 240px" @change="loadProject">
          <el-option
            v-for="project in projects"
            :key="project.id"
            :label="project.projectName"
            :value="String(project.id)"
          />
        </el-select>
        <el-button v-if="canReadProfit || canReadProjectCosts" type="primary" @click="loadProject">
          {{ t('financePage.load') }}
        </el-button>
      </div>

      <ProjectProfitReport v-if="profit" :report="profit" />

      <el-table v-if="canReadProjectCosts" :data="expenses" border class="mt">
        <el-table-column prop="expenseNo" :label="t('financePage.expenseNo')" width="180" />
        <el-table-column prop="expenseType" :label="t('financePage.expenseType')" width="130" />
        <el-table-column prop="amount" :label="t('financePage.amount')" width="120" />
        <el-table-column prop="status" :label="t('financePage.status')" min-width="120" />
      </el-table>

      <ProjectPayments
        v-if="selectedProjectId && canReadProjectCosts"
        :key="selectedProjectId"
        :project-id="selectedProjectId"
        class="mt"
      />
    </el-card>

    <el-dialog v-model="expenseDialog" :title="t('financePage.newExpense')" width="440px">
      <el-form label-width="110px">
        <el-form-item :label="t('financePage.expenseType')">
          <el-input v-model="expenseForm.expenseType" />
        </el-form-item>
        <el-form-item :label="t('financePage.amount')">
          <el-input v-model="expenseForm.amount" />
        </el-form-item>
        <el-form-item :label="t('financePage.description')">
          <el-input v-model="expenseForm.description" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="expenseDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitExpense">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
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
</style>
