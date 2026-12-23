<script setup lang="ts">
/** 项目台账与任务独立页：维护项目清单、任务分解及新建操作。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { createProject, createTask, listProjects, listTasks, type ProjectView, type TaskView } from '@/api/project'

const { t } = useI18n()

const loading = ref(false)
const projects = ref<ProjectView[]>([])
const tasks = ref<TaskView[]>([])
const selectedProject = ref<ProjectView>()

const projectDialog = ref(false)
const projectForm = reactive({
  projectCode: '',
  projectName: '',
  legalEntityCode: 'LE-PILOT-01',
  startDate: '2026-01-01',
  endDate: '2026-12-31',
  requestId: '',
})

const taskDialog = ref(false)
const taskForm = reactive({ taskCode: '', taskName: '', plannedHours: '0' })

/** 加载项目列表并自动展开首个项目任务。 */
async function loadProjects() {
  loading.value = true
  try {
    projects.value = (await listProjects()).data.data
    if (!selectedProject.value && projects.value.length > 0) {
      await selectProject(projects.value[0])
    }
  } finally {
    loading.value = false
  }
}

async function selectProject(project: ProjectView) {
  selectedProject.value = project
  tasks.value = (await listTasks(project.id)).data.data
}

function openProjectDialog() {
  projectForm.requestId = `UI-PRJ-${Date.now()}`
  projectDialog.value = true
}

async function submitProject() {
  await createProject(projectForm)
  ElMessage.success(t('common.success'))
  projectDialog.value = false
  await loadProjects()
}

function openTaskDialog() {
  if (!selectedProject.value) return
  taskForm.taskCode = `T-${Date.now()}`
  taskDialog.value = true
}

async function submitTask() {
  if (!selectedProject.value) return
  await createTask(selectedProject.value.id, taskForm)
  ElMessage.success(t('common.success'))
  taskDialog.value = false
  await selectProject(selectedProject.value)
}

onMounted(() => {
  void loadProjects()
})
</script>

<template>
  <div class="project-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.projectList') }}</h1>
      </div>
      <div class="header-actions">
        <el-button :loading="loading" @click="loadProjects">{{ t('common.refresh') }}</el-button>
        <el-button v-permission="'project:create'" type="primary" @click="openProjectDialog">
          {{ t('projectPage.createProject') }}
        </el-button>
      </div>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <el-table :data="projects" border @row-click="selectProject">
        <el-table-column prop="projectCode" :label="t('projectPage.projectCode')" width="150" />
        <el-table-column prop="projectName" :label="t('projectPage.projectName')" min-width="180" />
        <el-table-column prop="legalEntityCode" :label="t('manufacturingPage.legalEntity')" width="140" />
        <el-table-column prop="startDate" :label="t('projectPage.startDate')" width="120" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="110" />
        <el-table-column :label="t('common.actions')" width="160" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'project:task:create'" size="small" @click.stop="selectProject(row); openTaskDialog()">
              {{ t('projectPage.addTask') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <h4 v-if="selectedProject" class="section-title">
        {{ selectedProject.projectName }} · {{ t('projectPage.tasks') }}
      </h4>
      <el-table v-if="tasks.length > 0" :data="tasks" border>
        <el-table-column prop="taskCode" :label="t('projectPage.taskCode')" width="140" />
        <el-table-column prop="taskName" :label="t('projectPage.taskName')" min-width="180" />
        <el-table-column prop="plannedHours" :label="t('projectPage.plannedHours')" width="120" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="110" />
      </el-table>
    </el-card>

    <el-dialog v-model="projectDialog" :title="t('projectPage.createProject')" width="480px">
      <el-form label-width="120px">
        <el-form-item :label="t('projectPage.projectCode')">
          <el-input v-model="projectForm.projectCode" />
        </el-form-item>
        <el-form-item :label="t('projectPage.projectName')">
          <el-input v-model="projectForm.projectName" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.legalEntity')">
          <el-input v-model="projectForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('projectPage.startDate')">
          <el-date-picker v-model="projectForm.startDate" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('projectPage.endDate')">
          <el-date-picker v-model="projectForm.endDate" value-format="YYYY-MM-DD" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="projectDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitProject">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="taskDialog" :title="t('projectPage.addTask')" width="440px">
      <el-form label-width="120px">
        <el-form-item :label="t('projectPage.taskCode')">
          <el-input v-model="taskForm.taskCode" />
        </el-form-item>
        <el-form-item :label="t('projectPage.taskName')">
          <el-input v-model="taskForm.taskName" />
        </el-form-item>
        <el-form-item :label="t('projectPage.plannedHours')">
          <el-input v-model="taskForm.plannedHours" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="taskDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitTask">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.project-page {
  display: grid;
  gap: 16px;
}

.header-actions {
  display: flex;
  gap: 8px;
}

.section-title {
  margin: 16px 0 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--omni-text-primary);
}
</style>
