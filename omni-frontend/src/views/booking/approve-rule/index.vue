<script setup lang="ts">
/** 订舱规则与 6 大业务兼容开关配置页。 */
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  listAutoConfirmRules,
  listBookingFlags,
  listEmbargoRules,
  updateBookingFlag,
  type AutoConfirmRuleVO,
  type ConfigFlagVO,
  type EmbargoRuleVO,
} from '@/api/booking-space'

const { t } = useI18n()
const activeTab = ref('flags')
const loading = ref(false)
const flags = ref<ConfigFlagVO[]>([])
const embargoes = ref<EmbargoRuleVO[]>([])
const autoRules = ref<AutoConfirmRuleVO[]>([])

async function loadAll() {
  loading.value = true
  try {
    const [f, e, a] = await Promise.all([
      listBookingFlags(),
      listEmbargoRules(),
      listAutoConfirmRules(),
    ])
    flags.value = f.data.data
    embargoes.value = e.data.data
    autoRules.value = a.data.data
  } finally {
    loading.value = false
  }
}

async function handleToggleFlag(row: ConfigFlagVO, nextVal: boolean) {
  await updateBookingFlag(row.flagKey, nextVal)
  row.enabled = nextVal
  ElMessage.success(t('cargo.common.saveSuccess'))
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.approveRuleTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.approveRuleDesc') }}</p>
      </div>
      <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.booking.tabFlags')" name="flags">
          <el-table :data="flags" stripe border>
            <el-table-column :label="t('cargo.booking.flagKey')" prop="flagKey" min-width="280" />
            <el-table-column :label="t('cargo.common.remark')" prop="flagName" min-width="200" />
            <el-table-column :label="t('cargo.booking.flagEnabled')" width="140">
              <template #default="{ row }">
                <el-switch
                  v-permission="'booking:rule:write'"
                  :model-value="row.enabled"
                  @change="(val: string | number | boolean) => handleToggleFlag(row, Boolean(val))"
                />
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabEmbargo')" name="embargo">
          <el-table :data="embargoes" stripe border>
            <el-table-column :label="t('cargo.common.remark')" prop="ruleName" min-width="180" />
            <el-table-column :label="t('cargo.common.origin')" prop="origin" width="90" />
            <el-table-column :label="t('cargo.common.dest')" prop="dest" width="90" />
            <el-table-column :label="t('cargo.common.sphcd')" prop="sphcd" width="130" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabAutoConfirm')" name="auto">
          <el-table :data="autoRules" stripe border>
            <el-table-column :label="t('cargo.common.remark')" prop="ruleName" min-width="180" />
            <el-table-column :label="t('cargo.common.awbType')" prop="ruleType" width="130" />
            <el-table-column :label="t('cargo.common.origin')" prop="origin" width="90" />
            <el-table-column :label="t('cargo.common.dest')" prop="dest" width="90" />
            <el-table-column :label="t('cargo.common.weight')" prop="maxWeight" width="120" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
</style>
