<script setup lang="ts">
/** 过账异常独立页：查看各业务域入账失败记录并触发重试。 */
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { listExceptions, retryException, type ExceptionView } from '@/api/finance'

const { t } = useI18n()

const loading = ref(false)
const exceptions = ref<ExceptionView[]>([])

/** 加载过账异常列表。 */
async function loadExceptions() {
  loading.value = true
  try {
    exceptions.value = (await listExceptions()).data.data
  } finally {
    loading.value = false
  }
}

async function retry(row: ExceptionView) {
  await retryException(row.id)
  ElMessage.success(t('common.success'))
  await loadExceptions()
}

onMounted(() => {
  void loadExceptions()
})
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeException') }}</h1>
      </div>
      <el-button :loading="loading" @click="loadExceptions">{{ t('common.refresh') }}</el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-table v-loading="loading" :data="exceptions" row-key="id" border>
        <el-table-column prop="sourceDomain" :label="t('financePage.sourceDomain')" width="160" />
        <el-table-column prop="sourceActionId" :label="t('financePage.sourceAction')" min-width="200" />
        <el-table-column prop="postingType" :label="t('financePage.postingType')" width="180" />
        <el-table-column prop="status" :label="t('financePage.status')" width="110" />
        <el-table-column prop="failureMessage" :label="t('financePage.failure')" min-width="220" />
        <el-table-column :label="t('common.actions')" width="110" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'finance:exception:retry'" size="small" @click="retry(row)">
              {{ t('financePage.retry') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
