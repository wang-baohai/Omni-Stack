<script setup lang="ts">
/** 订舱变更审批管理页：提交 4 类变更、查看差异明细与失败备注，支持工作流幂等重试启动。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  pageBookingChanges,
  retryStartChangeWorkflow,
  submitBookingChange,
  type ChangeRequestVO,
} from '@/api/booking-change'

const { t } = useI18n()

const loading = ref(false)
const dialogVisible = ref(false)
const rows = ref<ChangeRequestVO[]>([])
const form = reactive({
  resId: 1,
  changeType: 'FLIGHT_EDIT' as 'FLIGHT_UU' | 'FLIGHT_EDIT' | 'FLIGHT_TRANSFER' | 'SALES_POLICY',
  changeReason: '',
  newPieces: undefined as number | undefined,
  newRemarks: '',
  newSegRemarks: '',
})

async function loadTable() {
  loading.value = true
  try {
    const res = await pageBookingChanges({ pageNum: 1, pageSize: 30 })
    rows.value = res.data.data.records
  } finally {
    loading.value = false
  }
}

async function handleSubmit() {
  await submitBookingChange({
    resId: form.resId,
    changeType: form.changeType,
    changeReason: form.changeReason || undefined,
    newPieces: form.newPieces,
    newRemarks: form.newRemarks || undefined,
    newSegRemarks: form.newSegRemarks || undefined,
  })
  dialogVisible.value = false
  ElMessage.success(t('cargo.common.submitSuccess'))
  await loadTable()
}

async function handleRetry(row: ChangeRequestVO) {
  await retryStartChangeWorkflow(row.id)
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadTable()
}

onMounted(() => {
  void loadTable()
})
</script>

<template>
  <div class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.changeTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.changeDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button
          v-permission="'booking:change:submit'"
          type="primary"
          @click="dialogVisible = true"
        >
          {{ t('cargo.booking.submitChange') }}
        </el-button>
        <el-button @click="loadTable">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" stripe border>
        <el-table-column :label="t('cargo.booking.changeNo')" prop="changeNo" width="150" />
        <el-table-column label="Res ID" prop="resId" width="90" />
        <el-table-column :label="t('cargo.booking.changeType')" prop="changeType" width="140" />
        <el-table-column :label="t('cargo.common.status')" prop="status" width="110" />
        <el-table-column :label="t('cargo.booking.workflowStatus')" prop="workflowStartStatus" width="120" />
        <el-table-column :label="t('cargo.booking.executeRemark')" prop="executeRemark" min-width="200" />
        <el-table-column :label="t('cargo.common.actions')" width="150" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.workflowStartStatus === 'PENDING' || row.workflowStartStatus === 'FAILED'"
              v-permission="'booking:change:retry'"
              link
              type="warning"
              @click="handleRetry(row)"
            >
              {{ t('cargo.booking.retryStart') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="t('cargo.booking.submitChange')" width="500px">
      <el-form :model="form" label-width="115px">
        <el-form-item label="Res ID">
          <el-input-number v-model="form.resId" :min="1" />
        </el-form-item>
        <el-form-item :label="t('cargo.booking.changeType')">
          <el-select v-model="form.changeType" style="width: 100%">
            <el-option label="FLIGHT_EDIT" value="FLIGHT_EDIT" />
            <el-option label="FLIGHT_UU" value="FLIGHT_UU" />
            <el-option label="FLIGHT_TRANSFER" value="FLIGHT_TRANSFER" />
            <el-option label="SALES_POLICY" value="SALES_POLICY" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.common.pieces')">
          <el-input-number v-model="form.newPieces" :min="1" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.remark')">
          <el-input v-model="form.newRemarks" />
        </el-form-item>
        <el-form-item :label="t('cargo.booking.changeReason')">
          <el-input v-model="form.changeReason" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="handleSubmit">{{ t('cargo.common.submit') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-actions {
  display: flex;
  gap: 8px;
}
</style>
