<script setup lang="ts">
/**
 * 客商审核台：展示变更单与字段级 Diff，支持财务审在线补录与审批中撤销。
 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  cancelPartnerChange,
  financeSupplementChange,
  listPartnerChanges,
  type PartnerChangeRequest,
} from '@/api/partner-enterprise'
import PartnerFieldDiffViewer from '@/components/partner/PartnerFieldDiffViewer.vue'

const { t } = useI18n()

const pageKey = 'master-partner-review'
const loading = ref(false)
const rows = ref<PartnerChangeRequest[]>([])
const query = reactive({ partnerId: '' })
const selected = ref<PartnerChangeRequest | null>(null)

const supplementVisible = ref(false)
const supplementSaving = ref(false)
const supplementTarget = ref<PartnerChangeRequest | null>(null)
const supplementForm = reactive({
  legalEntityCode: '',
  roleCode: 'CUSTOMER',
  financeAccountCode: '',
  paymentTermCode: '',
  partnerCategory: '',
})

/** 加载变更单列表。 */
async function load() {
  loading.value = true
  try {
    const pid = query.partnerId.trim()
    const response = await listPartnerChanges(pid || undefined)
    rows.value = response.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 打开财务补录弹窗。 */
function openSupplement(row: PartnerChangeRequest) {
  supplementTarget.value = row
  Object.assign(supplementForm, {
    legalEntityCode: '',
    roleCode: 'CUSTOMER',
    financeAccountCode: '',
    paymentTermCode: '',
    partnerCategory: '',
  })
  supplementVisible.value = true
}

/** 提交财务补录。 */
async function submitSupplement() {
  if (!supplementTarget.value) return
  supplementSaving.value = true
  try {
    await financeSupplementChange(supplementTarget.value.id, {
      legalEntityCode: supplementForm.legalEntityCode || undefined,
      roleCode: supplementForm.roleCode || undefined,
      financeAccountCode: supplementForm.financeAccountCode || undefined,
      paymentTermCode: supplementForm.paymentTermCode || undefined,
      partnerCategory: supplementForm.partnerCategory || undefined,
    })
    ElMessage.success(t('partnerMdm.supplementSubmitted'))
    supplementVisible.value = false
    await load()
  } finally {
    supplementSaving.value = false
  }
}

/** 撤销审批中的变更单。 */
async function handleCancel(row: PartnerChangeRequest) {
  await cancelPartnerChange(row.id)
  ElMessage.success(t('partnerMdm.cancelChangeSuccess'))
  await load()
}

onMounted(load)
</script>

<template>
  <el-card shadow="never" :data-page-key="pageKey">
    <template #header>
      <span>{{ t('partnerMdm.reviewTitle') }}</span>
    </template>

    <el-form :inline="true" @submit.prevent>
      <el-form-item :label="t('partnerMdm.partnerId')">
        <el-input v-model="query.partnerId" clearable style="width: 180px" @keyup.enter="load" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="load">{{ t('common.search') }}</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="requestNo" :label="t('partnerMdm.requestNo')" width="180" />
      <el-table-column prop="partnerId" :label="t('partnerMdm.partnerId')" width="110" />
      <el-table-column prop="changeType" :label="t('partnerMdm.changeType')" width="140" />
      <el-table-column prop="status" :label="t('partnerMdm.status')" width="110" />
      <el-table-column prop="submittedBy" :label="t('partnerMdm.submittedBy')" width="110" />
      <el-table-column prop="submittedTime" :label="t('partnerMdm.submittedTime')" width="170" />
      <el-table-column :label="t('common.actions')" fixed="right" width="290">
        <template #default="{ row }">
          <el-button size="small" @click="selected = row">{{ t('partnerMdm.viewDiff') }}</el-button>
          <el-button
            v-if="row.status === 'APPROVING'"
            v-permission="'master:partner:finance-approve'"
            size="small"
            type="primary"
            @click="openSupplement(row)"
          >
            {{ t('partnerMdm.financeSupplement') }}
          </el-button>
          <el-button
            v-if="row.status === 'APPROVING'"
            v-permission="'master:partner:change:submit'"
            size="small"
            type="warning"
            @click="handleCancel(row)"
          >
            {{ t('partnerMdm.cancelChange') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-divider content-position="left">{{ t('partnerMdm.diffColumn') }}</el-divider>
    <PartnerFieldDiffViewer :diff-json="selected?.diffJson ?? null" />

    <el-dialog v-model="supplementVisible" :title="t('partnerMdm.financeSupplementTitle')" width="520px">
      <el-form label-width="120px">
        <el-form-item :label="t('partnerMdm.changeRequest')">
          {{ supplementTarget?.requestNo }}
        </el-form-item>
        <el-form-item :label="t('partnerMdm.targetLegalEntity')">
          <el-input v-model="supplementForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.role')">
          <el-select v-model="supplementForm.roleCode" style="width: 160px">
            <el-option :label="t('partnerMdm.roleCustomer')" value="CUSTOMER" />
            <el-option :label="t('partnerMdm.roleSupplier')" value="SUPPLIER" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.financeAccountCode')">
          <el-input v-model="supplementForm.financeAccountCode" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.paymentTerm')">
          <el-input v-model="supplementForm.paymentTermCode" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.partnerCategory')">
          <el-input v-model="supplementForm.partnerCategory" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="supplementVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="supplementSaving" @click="submitSupplement">
          {{ t('common.save') }}
        </el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<style scoped lang="scss">
.page-card {
  min-height: 200px;
}
</style>
