<script setup lang="ts">
/** 项目利润独立页：按项目查看收入、工时成本、费用成本与净利明细。 */
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import ProjectProfitReport from '@/components/ProjectProfitReport.vue'
import { useProjectProfit } from '@/composables/useProjectProfit'
import { listProjects, type ProjectView } from '@/api/project'

const { t } = useI18n()

const loading = ref(false)
const projects = ref<ProjectView[]>([])
const selectedProject = ref<ProjectView>()
const period = ref('2026-11')
const { profit, loadProfit } = useProjectProfit(() => selectedProject.value?.id, period)

/** 加载项目下拉列表。 */
async function loadProjects() {
  loading.value = true
  try {
    projects.value = (await listProjects()).data.data
    if (!selectedProject.value && projects.value.length > 0) {
      selectedProject.value = projects.value[0]
    }
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadProjects()
})
</script>

<template>
  <div class="project-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.projectProfit') }}</h1>
      </div>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-select v-model="selectedProject" value-key="id" style="width: 240px">
          <el-option v-for="project in projects" :key="project.id" :label="project.projectName" :value="project" />
        </el-select>
        <el-input v-model="period" style="width: 140px" placeholder="YYYY-MM" />
        <el-button v-permission="'finance:project-profit:read'" type="primary" @click="loadProfit">
          {{ t('projectPage.loadProfit') }}
        </el-button>
      </div>

      <ProjectProfitReport v-if="profit" :report="profit" />
    </el-card>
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
