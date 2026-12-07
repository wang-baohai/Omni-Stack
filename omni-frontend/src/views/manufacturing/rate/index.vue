<script setup lang="ts">
/** 工作中心费率独立页：维护工作中心小时费率与审批生效依据。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { listRates, listWorkCenters, saveRate, type RateView, type WorkCenterView } from '@/api/manufacturing'

const { t } = useI18n()

const loading = ref(false)
const workCenters = ref<WorkCenterView[]>([])
const rates = ref<RateView[]>([])
const rateDialog = ref(false)
const rateForm = reactive({
  workCenterId: 0,
  ratePerHour: '',
  effectiveFrom: '',
  approvedBy: '',
  approvalRef: '',
})

/** 加载工作中心与费率列表。 */
async function loadData() {
  loading.value = true
  try {
    const [wcRes, rateRes] = await Promise.all([listWorkCenters(), listRates()])
    workCenters.value = wcRes.data.data
    rates.value = rateRes.data.data
  } finally {
    loading.value = false
  }
}

function openRateDialog() {
  rateForm.workCenterId = workCenters.value[0]?.id || 0
  rateForm.ratePerHour = ''
  rateForm.effectiveFrom = ''
  rateForm.approvedBy = ''
  rateForm.approvalRef = ''
  rateDialog.value = true
}

async function submitRate() {
  await saveRate(rateForm)
  ElMessage.success(t('common.success'))
  rateDialog.value = false
  await loadData()
}

onMounted(() => {
  void loadData()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="manufacturing-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.manufacturingRate') }}</h1>
      </div>
      <div class="header-actions">
        <el-button :loading="loading" @click="loadData">{{ t('common.refresh') }}</el-button>
        <el-button v-permission="'manufacturing:work-center:create'" type="primary" @click="openRateDialog">
          {{ t('manufacturingPage.saveRate') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-table v-loading="loading" :data="rates" border>
        <el-table-column prop="workCenterId" :label="t('manufacturingPage.workCenter')" width="150" />
        <el-table-column prop="ratePerHour" :label="t('manufacturingPage.ratePerHour')" width="140" />
        <el-table-column prop="effectiveFrom" :label="t('manufacturingPage.effectiveFrom')" width="130" />
        <el-table-column prop="approvedBy" :label="t('manufacturingPage.approvedBy')" min-width="140" />
        <el-table-column prop="approvalRef" :label="t('manufacturingPage.approvalRef')" min-width="140" />
        <el-table-column prop="status" :label="t('manufacturingPage.status')" width="110" />
      </el-table>
    </el-card>

    <el-dialog v-model="rateDialog" :title="t('manufacturingPage.saveRate')" width="480px">
      <el-form label-width="140px">
        <el-form-item :label="t('manufacturingPage.workCenter')">
          <el-select v-model="rateForm.workCenterId">
            <el-option
              v-for="center in workCenters"
              :key="center.id"
              :label="center.workCenterName"
              :value="center.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.ratePerHour')">
          <el-input v-model="rateForm.ratePerHour" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.effectiveFrom')">
          <el-date-picker v-model="rateForm.effectiveFrom" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.approvedBy')">
          <el-input v-model="rateForm.approvedBy" />
        </el-form-item>
        <el-form-item :label="t('manufacturingPage.approvalRef')">
          <el-input v-model="rateForm.approvalRef" maxlength="128" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rateDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button
          type="primary"
          :disabled="!rateForm.workCenterId || !rateForm.effectiveFrom || !rateForm.approvedBy.trim() || !rateForm.approvalRef.trim()"
          @click="submitRate"
        >
          {{ t('common.save') }}
        </el-button>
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
