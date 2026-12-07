<script setup lang="ts">
/** 考勤管理独立页：按员工查询考勤记录与自助打卡登记。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { listAttendance, listEmployees, recordAttendance, type AttendanceView, type EmployeeView } from '@/api/hr'

const { t } = useI18n()

const loading = ref(false)
const employees = ref<EmployeeView[]>([])
const selectedEmployee = ref<EmployeeView>()
const attendance = ref<AttendanceView[]>([])
const attendanceForm = reactive({
  workDate: '2026-11-18',
  hours: '8',
  clockIn: '09:00',
  clockOut: '17:00',
})

/** 加载当前所选员工考勤记录。 */
async function loadAttendance() {
  const employeeId = selectedEmployee.value?.id
  if (employeeId === undefined) return
  loading.value = true
  try {
    const response = await listAttendance(employeeId)
    if (employeeId === selectedEmployee.value?.id) {
      attendance.value = response.data.data
    }
  } finally {
    loading.value = false
  }
}

async function loadEmployees() {
  employees.value = (await listEmployees()).data.data
  if (!selectedEmployee.value && employees.value.length > 0) {
    selectedEmployee.value = employees.value[0]
    await loadAttendance()
  }
}

async function submitAttendance() {
  await recordAttendance({
    employeeId: selectedEmployee.value?.id,
    ...attendanceForm,
  })
  ElMessage.success(t('common.success'))
  await loadAttendance()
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
        <h1 class="omni-page-header__title">{{ t('common.hrAttendance') }}</h1>
      </div>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-select v-model="selectedEmployee" value-key="id" style="width: 240px" @change="loadAttendance">
          <el-option
            v-for="employee in employees"
            :key="employee.id"
            :label="`${employee.employeeNo} ${employee.employeeName}`"
            :value="employee"
          />
        </el-select>
        <el-input v-model="attendanceForm.workDate" style="width: 140px" />
        <el-input v-model="attendanceForm.hours" style="width: 90px" />
        <el-button v-permission="'hr:attendance:self'" type="primary" @click="submitAttendance">
          {{ t('hrPage.recordAttendance') }}
        </el-button>
      </div>

      <el-table :data="attendance" border>
        <el-table-column prop="workDate" :label="t('manufacturingPage.period')" width="120" />
        <el-table-column prop="clockIn" :label="t('hrPage.clockIn')" width="110" />
        <el-table-column prop="clockOut" :label="t('hrPage.clockOut')" width="110" />
        <el-table-column prop="hours" :label="t('projectPage.hours')" width="90" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" min-width="110" />
      </el-table>
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.hr-page {
  display: grid;
  gap: 16px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
</style>
