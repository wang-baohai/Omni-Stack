<script setup lang="ts">
/** 项目工时独立页：按项目填报、确认及退回工时记录。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  confirmTimesheet,
  createTimesheet,
  listProjects,
  listTasks,
  listTimesheets,
  returnTimesheet,
  type ProjectView,
  type TaskView,
  type TimesheetView,
} from '@/api/project'

const { t } = useI18n()

const loading = ref(false)
const projects = ref<ProjectView[]>([])
const tasks = ref<TaskView[]>([])
const timesheets = ref<TimesheetView[]>([])
const selectedProject = ref<ProjectView>()

const timesheetDialog = ref(false)
const timesheetForm = reactive({
  actionId: '',
  projectId: '',
  taskId: '',
  workDate: '2026-11-18',
  hours: '8',
  description: '',
})
const confirmForm = reactive({ ratePerHour: '100.000000' })
const returnReason = ref('')

/** 切换项目时同步加载任务与工时列表。 */
async function selectProject(project?: ProjectView) {
  if (!project) return
  selectedProject.value = project
  loading.value = true
  try {
    const [taskRes, tsRes] = await Promise.all([listTasks(project.id), listTimesheets(project.id)])
    tasks.value = taskRes.data.data
    timesheets.value = tsRes.data.data
  } finally {
    loading.value = false
  }
}

async function loadProjects() {
  loading.value = true
  try {
    projects.value = (await listProjects()).data.data
    if (projects.value.length > 0) {
      await selectProject(selectedProject.value ?? projects.value[0])
    }
  } finally {
    loading.value = false
  }
}

function openTimesheetDialog() {
  if (!selectedProject.value || tasks.value.length === 0) return
  timesheetForm.actionId = `UI-TS-${Date.now()}`
  timesheetForm.projectId = String(selectedProject.value.id)
  timesheetForm.taskId = String(tasks.value[0].id)
  timesheetDialog.value = true
}

async function submitTimesheet() {
  await createTimesheet(timesheetForm)
  ElMessage.success(t('common.success'))
  timesheetDialog.value = false
  await selectProject(selectedProject.value)
}

async function confirmTimesheetRow(row: TimesheetView) {
  await confirmTimesheet(row.id, `UI-TSC-${row.id}-${Date.now()}`, confirmForm.ratePerHour)
  ElMessage.success(t('common.success'))
  await selectProject(selectedProject.value)
}

async function returnTimesheetRow(row: TimesheetView) {
  await returnTimesheet(row.id, `UI-TSR-${row.id}-${Date.now()}`, returnReason.value || 'returned')
  ElMessage.success(t('common.success'))
  await selectProject(selectedProject.value)
}

onMounted(() => {
  void loadProjects()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="project-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.projectTimesheet') }}</h1>
      </div>
      <el-button
        v-permission="'project:timesheet:create'"
        type="primary"
        :disabled="!selectedProject || tasks.length === 0"
        @click="openTimesheetDialog"
      >
        {{ t('projectPage.createTimesheet') }}
      </el-button>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-select v-model="selectedProject" value-key="id" style="width: 240px" @change="selectProject">
          <el-option v-for="project in projects" :key="project.id" :label="project.projectName" :value="project" />
        </el-select>
        <el-input
          v-model="confirmForm.ratePerHour"
          style="width: 140px"
          :placeholder="t('manufacturingPage.ratePerHour')"
        />
        <el-input v-model="returnReason" style="width: 180px" :placeholder="t('projectPage.reason')" />
      </div>

      <el-table :data="timesheets" border>
        <el-table-column prop="workDate" :label="t('projectPage.workDate')" width="120" />
        <el-table-column prop="hours" :label="t('projectPage.hours')" width="90" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="120" />
        <el-table-column prop="ratePerHour" :label="t('manufacturingPage.ratePerHour')" width="130" />
        <el-table-column prop="amount" :label="t('manufacturingPage.amount')" width="120" />
        <el-table-column :label="t('common.actions')" min-width="240" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'project:timesheet:confirm'"
              size="small"
              type="success"
              @click="confirmTimesheetRow(row)"
            >
              {{ t('projectPage.confirmTimesheet') }}
            </el-button>
            <el-button
              v-permission="'project:timesheet:confirm'"
              size="small"
              type="warning"
              @click="returnTimesheetRow(row)"
            >
              {{ t('projectPage.returnTimesheet') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="timesheetDialog" :title="t('projectPage.createTimesheet')" width="460px">
      <el-form label-width="120px">
        <el-form-item :label="t('projectPage.tasks')">
          <el-select v-model="timesheetForm.taskId">
            <el-option v-for="task in tasks" :key="task.id" :label="task.taskName" :value="task.id" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('projectPage.workDate')">
          <el-date-picker v-model="timesheetForm.workDate" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('projectPage.hours')">
          <el-input v-model="timesheetForm.hours" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="timesheetDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitTimesheet">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.project-page {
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
