<script setup lang="ts">
/** 员工档案独立页：员工台账检索与新建员工建档。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { createEmployee, listEmployees, type EmployeeView } from '@/api/hr'

const { t } = useI18n()

const loading = ref(false)
const employees = ref<EmployeeView[]>([])
const employeeDialog = ref(false)
const employeeForm = reactive({
  employeeNo: '',
  employeeName: '',
  legalEntityCode: 'LE-PILOT-01',
  hireDate: '2026-01-01',
  positionName: '',
  userId: '',
  departmentId: '',
  managerUserId: '',
  idNumber: '',
  phone: '',
  email: '',
  baseSalary: '',
})

/** 加载员工列表。 */
async function loadEmployees() {
  loading.value = true
  try {
    employees.value = (await listEmployees()).data.data
  } finally {
    loading.value = false
  }
}

function openEmployeeDialog() {
  employeeDialog.value = true
}

async function submitEmployee() {
  await createEmployee({
    ...employeeForm,
    userId: employeeForm.userId.trim() || undefined,
    departmentId: employeeForm.departmentId.trim() || undefined,
    managerUserId: employeeForm.managerUserId.trim() || undefined,
    idNumber: employeeForm.idNumber || undefined,
    phone: employeeForm.phone || undefined,
    email: employeeForm.email || undefined,
    baseSalary: employeeForm.baseSalary || undefined,
  })
  ElMessage.success(t('common.success'))
  employeeDialog.value = false
  await loadEmployees()
}

onMounted(() => {
  void loadEmployees()
})
</script>

<template>
  <div class="hr-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.hrEmployee') }}</h1>
      </div>
      <div class="header-actions">
        <el-button :loading="loading" @click="loadEmployees">{{ t('common.refresh') }}</el-button>
        <el-button v-permission="'hr:employee:create'" type="primary" @click="openEmployeeDialog">
          {{ t('hrPage.createEmployee') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-table v-loading="loading" :data="employees" border>
        <el-table-column prop="employeeNo" :label="t('hrPage.employeeNo')" width="120" />
        <el-table-column prop="employeeName" :label="t('hrPage.employeeName')" min-width="140" />
        <el-table-column prop="legalEntityCode" :label="t('manufacturingPage.legalEntity')" width="140" />
        <el-table-column prop="positionName" :label="t('hrPage.position')" min-width="140" />
        <el-table-column prop="hireDate" :label="t('hrPage.hireDate')" width="120" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="100" />
        <el-table-column prop="phone" :label="t('hrPage.phone')" width="140" />
        <el-table-column prop="baseSalary" :label="t('hrPage.baseSalary')" width="130" />
      </el-table>
    </el-card>

    <el-dialog v-model="employeeDialog" :title="t('hrPage.createEmployee')" width="520px">
      <el-form label-width="120px">
        <el-form-item :label="t('hrPage.employeeNo')">
          <el-input v-model="employeeForm.employeeNo" />
        </el-form-item>
        <el-form-item :label="t('hrPage.employeeName')">
          <el-input v-model="employeeForm.employeeName" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.legalEntity')">
          <el-input v-model="employeeForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('hrPage.hireDate')">
          <el-date-picker v-model="employeeForm.hireDate" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('hrPage.position')">
          <el-input v-model="employeeForm.positionName" />
        </el-form-item>
        <el-form-item :label="t('hrPage.userId')">
          <el-input v-model="employeeForm.userId" inputmode="numeric" maxlength="19" />
        </el-form-item>
        <el-form-item :label="t('hrPage.departmentId')">
          <el-input v-model="employeeForm.departmentId" inputmode="numeric" maxlength="19" />
        </el-form-item>
        <el-form-item :label="t('hrPage.managerUserId')">
          <el-input v-model="employeeForm.managerUserId" inputmode="numeric" maxlength="19" />
        </el-form-item>
        <el-form-item :label="t('hrPage.phone')">
          <el-input v-model="employeeForm.phone" />
        </el-form-item>
        <el-form-item :label="t('hrPage.baseSalary')">
          <el-input v-model="employeeForm.baseSalary" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="employeeDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitEmployee">{{ t('common.confirm') }}</el-button>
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
</style>
