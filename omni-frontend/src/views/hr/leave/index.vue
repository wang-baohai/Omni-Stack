<script setup lang="ts">
/** 休假与额度独立页：维护假期额度初始化、提交请假申请及审批重试。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  initializeBalance,
  listBalances,
  listEmployees,
  listLeaves,
  retryLeaveApproval,
  submitLeave,
  type BalanceView,
  type EmployeeView,
  type LeaveView,
} from '@/api/hr'
import { usePermissionStore } from '@/stores/permission'

const { t } = useI18n()
const permissionStore = usePermissionStore()
const leavePermission = computed(() =>
  permissionStore.hasPermission('hr:leave:self') ? 'hr:leave:self' : 'hr:leave:balance:manage',
)

const loading = ref(false)
const employees = ref<EmployeeView[]>([])
const selectedEmployee = ref<EmployeeView>()
const balances = ref<BalanceView[]>([])
const leaves = ref<LeaveView[]>([])
const savingLeave = ref(false)
const retryingLeave = ref<LeaveView['id'] | null>(null)

const balanceDialog = ref(false)
const balanceForm = reactive({ leaveType: 'ANNUAL', balanceYear: 2026, totalDays: '10.00' })

const leaveDialog = ref(false)
const leaveForm = reactive({
  actionId: '',
  leaveType: 'ANNUAL',
  startDate: '2026-11-20',
  endDate: '2026-11-21',
  reason: '',
})

/** 加载当前所选员工的休假额度与请假记录。 */
async function loadScoped() {
  const employeeId = selectedEmployee.value?.id
  if (employeeId === undefined) return
  loading.value = true
  try {
    const [balanceResponse, leaveResponse] = await Promise.all([
      listBalances(employeeId, 2026),
      listLeaves(employeeId),
    ])
    if (employeeId !== selectedEmployee.value?.id) return
    balances.value = balanceResponse.data.data
    leaves.value = leaveResponse.data.data
  } finally {
    loading.value = false
  }
}

async function loadEmployees() {
  employees.value = (await listEmployees()).data.data
  if (!selectedEmployee.value && employees.value.length > 0) {
    selectedEmployee.value = employees.value[0]
    await loadScoped()
  }
}

async function submitBalance() {
  if (!selectedEmployee.value) return
  await initializeBalance({ employeeId: selectedEmployee.value.id, ...balanceForm })
  ElMessage.success(t('common.success'))
  balanceDialog.value = false
  await loadScoped()
}

function openLeaveDialog() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  leaveForm.actionId = 'UI-LEAVE-' + Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
  leaveDialog.value = true
}

function showLeaveResult(leave: LeaveView) {
  if (leave.status === 'SUBMITTED' && !leave.approvalRef) {
    ElMessage.warning(t('hrPage.leaveAwaitingAssignment'))
  } else {
    ElMessage.success(t('common.success'))
  }
}

async function submitLeaveForm() {
  if (savingLeave.value) return
  savingLeave.value = true
  try {
    const { data } = await submitLeave({
      actionId: leaveForm.actionId,
      employeeId: selectedEmployee.value?.id,
      leaveType: leaveForm.leaveType,
      startDate: leaveForm.startDate,
      endDate: leaveForm.endDate,
      reason: leaveForm.reason || undefined,
    })
    showLeaveResult(data.data)
    leaveDialog.value = false
    await loadScoped()
  } finally {
    savingLeave.value = false
  }
}

async function retryLeave(leave: LeaveView) {
  if (retryingLeave.value !== null) return
  retryingLeave.value = leave.id
  try {
    const { data } = await retryLeaveApproval(leave.id)
    showLeaveResult(data.data)
    await loadScoped()
  } finally {
    retryingLeave.value = null
  }
}

onMounted(() => {
  void loadEmployees()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="hr-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.hrLeave') }}</h1>
      </div>
      <div class="header-actions">
        <el-button v-permission="'hr:leave:balance:manage'" @click="balanceDialog = true">
          {{ t('hrPage.initializeBalance') }}
        </el-button>
        <el-button v-permission="leavePermission" type="primary" @click="openLeaveDialog">
          {{ t('hrPage.submitLeave') }}
        </el-button>
      </div>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-select v-model="selectedEmployee" value-key="id" style="width: 240px" @change="loadScoped">
          <el-option
            v-for="employee in employees"
            :key="employee.id"
            :label="`${employee.employeeNo} ${employee.employeeName}`"
            :value="employee"
          />
        </el-select>
      </div>

      <el-table :data="balances" border class="mt">
        <el-table-column prop="leaveType" :label="t('hrPage.leaveType')" width="130" />
        <el-table-column prop="balanceYear" :label="t('hrPage.year')" width="100" />
        <el-table-column prop="totalDays" :label="t('hrPage.totalDays')" width="110" />
        <el-table-column prop="usedDays" :label="t('hrPage.usedDays')" width="110" />
        <el-table-column prop="remainingDays" :label="t('hrPage.remainingDays')" min-width="110" />
      </el-table>

      <el-table :data="leaves" border class="mt">
        <el-table-column prop="leaveType" :label="t('hrPage.leaveType')" width="120" />
        <el-table-column prop="startDate" :label="t('projectPage.startDate')" width="120" />
        <el-table-column prop="endDate" :label="t('projectPage.endDate')" width="120" />
        <el-table-column prop="days" :label="t('hrPage.days')" width="90" />
        <el-table-column :label="t('manufacturingPage.status')" min-width="120">
          <template #default="{ row }">
            {{
              row.status === 'SUBMITTED' && !row.approvalRef
                ? t('hrPage.leaveAwaitingAssignment')
                : t(`hrPage.leaveStates.${row.status}`)
            }}
          </template>
        </el-table-column>
        <el-table-column prop="approvalRef" :label="t('hrPage.leaveInstance')" min-width="180" />
        <el-table-column :label="t('common.actions')" min-width="130">
          <template #default="{ row }">
            <el-button
              v-if="row.approvalRetryable"
              v-permission="leavePermission"
              link
              type="primary"
              :loading="retryingLeave === row.id"
              @click="retryLeave(row)"
            >
              {{ t('hrPage.retryLeaveApproval') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="balanceDialog" :title="t('hrPage.initializeBalance')" width="420px">
      <el-form label-width="120px">
        <el-form-item :label="t('hrPage.leaveType')">
          <el-input v-model="balanceForm.leaveType" />
        </el-form-item>
        <el-form-item :label="t('hrPage.year')">
          <el-input v-model.number="balanceForm.balanceYear" />
        </el-form-item>
        <el-form-item :label="t('hrPage.totalDays')">
          <el-input v-model="balanceForm.totalDays" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="balanceDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitBalance">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="leaveDialog" :title="t('hrPage.submitLeave')" width="460px">
      <el-form label-width="120px">
        <el-form-item :label="t('hrPage.leaveType')">
          <el-input v-model="leaveForm.leaveType" />
        </el-form-item>
        <el-form-item :label="t('projectPage.startDate')">
          <el-date-picker v-model="leaveForm.startDate" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('projectPage.endDate')">
          <el-date-picker v-model="leaveForm.endDate" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('projectPage.reason')">
          <el-input v-model="leaveForm.reason" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="leaveDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button v-permission="leavePermission" type="primary" :loading="savingLeave" @click="submitLeaveForm">
          {{ t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.hr-page {
  display: grid;
  gap: 16px;
}

.header-actions {
  display: flex;
  gap: 8px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.mt {
  margin-top: 12px;
}
</style>
