<script setup lang="ts">
/**
 * 客商治理策略：配置审批模式、提交前必填项、敏感重审字段与内部客商豁免开关。
 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createPartnerPolicy,
  listPartnerPolicies,
  updatePartnerPolicy,
  type EntityId,
  type PartnerPolicy,
} from '@/api/partner-enterprise'

const { t } = useI18n()

const pageKey = 'master-partner-policy'
const loading = ref(false)
const saving = ref(false)
const rows = ref<PartnerPolicy[]>([])

const dialogVisible = ref(false)
const editingId = ref<EntityId | null>(null)
const form = reactive({
  businessSegment: 'DEFAULT',
  roleCode: 'ALL',
  partnerCategory: 'ALL',
  approvalMode: 'SINGLE_STAGE',
  workflowCategory: '',
  requiredBeforeSubmit: '',
  reapprovalTriggerFields: '',
  exemptInternalPartner: 0,
  creditControlEnabled: 0,
  status: 1,
  version: 0,
})

/** 加载策略列表。 */
async function load() {
  loading.value = true
  try {
    const response = await listPartnerPolicies()
    rows.value = response.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 打开新建策略弹窗。 */
function openCreate() {
  editingId.value = null
  Object.assign(form, {
    businessSegment: 'DEFAULT',
    roleCode: 'ALL',
    partnerCategory: 'ALL',
    approvalMode: 'SINGLE_STAGE',
    workflowCategory: '',
    requiredBeforeSubmit: '',
    reapprovalTriggerFields: '',
    exemptInternalPartner: 0,
    creditControlEnabled: 0,
    status: 1,
    version: 0,
  })
  dialogVisible.value = true
}

/** 打开编辑策略弹窗。 */
function openEdit(row: PartnerPolicy) {
  editingId.value = row.id
  Object.assign(form, {
    businessSegment: row.businessSegment ?? '',
    roleCode: row.roleCode ?? 'ALL',
    partnerCategory: row.partnerCategory ?? 'ALL',
    approvalMode: row.approvalMode ?? 'SINGLE_STAGE',
    workflowCategory: row.workflowCategory ?? '',
    requiredBeforeSubmit: (row.requiredBeforeSubmit ?? []).join(','),
    reapprovalTriggerFields: (row.reapprovalTriggerFields ?? []).join(','),
    exemptInternalPartner: row.exemptInternalPartner ?? 0,
    creditControlEnabled: row.creditControlEnabled ?? 0,
    status: row.status ?? 1,
    version: row.version,
  })
  dialogVisible.value = true
}

/** 将逗号分隔文本转为字段列表。 */
function parseFields(value: string): string[] {
  return value
    .split(',')
    .map((item) => item.trim())
    .filter((item) => item.length > 0)
}

/** 保存策略。 */
async function save() {
  if (!form.approvalMode) {
    ElMessage.warning(t('partnerMdm.selectApprovalMode'))
    return
  }
  saving.value = true
  try {
    const payload: Partial<PartnerPolicy> = {
      businessSegment: form.businessSegment || undefined,
      roleCode: form.roleCode,
      partnerCategory: form.partnerCategory,
      approvalMode: form.approvalMode,
      workflowCategory: form.workflowCategory || undefined,
      requiredBeforeSubmit: parseFields(form.requiredBeforeSubmit),
      reapprovalTriggerFields: parseFields(form.reapprovalTriggerFields),
      exemptInternalPartner: form.exemptInternalPartner,
      creditControlEnabled: form.creditControlEnabled,
      status: form.status,
    }
    if (editingId.value) {
      await updatePartnerPolicy(editingId.value, { ...payload, version: form.version })
      ElMessage.success(t('partnerMdm.policyUpdated'))
    } else {
      await createPartnerPolicy(payload)
      ElMessage.success(t('partnerMdm.policyCreated'))
    }
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <el-card shadow="never" :data-page-key="pageKey">
    <template #header>
      <div class="page-header">
        <span>{{ t('partnerMdm.policyTitle') }}</span>
        <el-button v-permission="'master:policy:manage'" type="primary" @click="openCreate">
          {{ t('partnerMdm.createPolicy') }}
        </el-button>
      </div>
    </template>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="businessSegment" :label="t('partnerMdm.businessSegment')" width="120" />
      <el-table-column prop="roleCode" :label="t('partnerMdm.role')" width="100" />
      <el-table-column prop="partnerCategory" :label="t('partnerMdm.partnerCategory')" width="110" />
      <el-table-column prop="approvalMode" :label="t('partnerMdm.approvalMode')" width="140" />
      <el-table-column prop="workflowCategory" :label="t('partnerMdm.workflowCategory')" width="160" />
      <el-table-column :label="t('partnerMdm.requiredBeforeSubmit')" min-width="180">
        <template #default="{ row }">
          {{ (row.requiredBeforeSubmit ?? []).join(', ') || '—' }}
        </template>
      </el-table-column>
      <el-table-column :label="t('partnerMdm.reapprovalFields')" min-width="180">
        <template #default="{ row }">
          {{ (row.reapprovalTriggerFields ?? []).join(', ') || '—' }}
        </template>
      </el-table-column>
      <el-table-column :label="t('partnerMdm.exemptInternal')" width="110">
        <template #default="{ row }">{{ row.exemptInternalPartner === 1 ? t('partnerMdm.yes') : t('partnerMdm.no') }}</template>
      </el-table-column>
      <el-table-column :label="t('partnerMdm.creditControlSwitch')" width="110">
        <template #default="{ row }">
          {{ row.creditControlEnabled === 1 ? t('partnerMdm.creditControlOn') : t('partnerMdm.creditControlOff') }}
        </template>
      </el-table-column>
      <el-table-column :label="t('common.actions')" fixed="right" width="100">
        <template #default="{ row }">
          <el-button
            v-permission="'master:policy:manage'"
            size="small"
            type="primary"
            link
            @click="openEdit(row)"
          >
            {{ t('common.edit') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? t('partnerMdm.editPolicy') : t('partnerMdm.createPolicy')"
      width="560px"
    >
      <el-form label-width="140px">
        <el-form-item :label="t('partnerMdm.businessSegment')">
          <el-input v-model="form.businessSegment" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.role')">
          <el-select v-model="form.roleCode" style="width: 160px">
            <el-option :label="t('partnerMdm.roleAll')" value="ALL" />
            <el-option :label="t('partnerMdm.roleCustomer')" value="CUSTOMER" />
            <el-option :label="t('partnerMdm.roleSupplier')" value="SUPPLIER" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.partnerCategory')">
          <el-input v-model="form.partnerCategory" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.approvalMode')">
          <el-select v-model="form.approvalMode" style="width: 180px">
            <el-option :label="t('partnerMdm.modeExempt')" value="EXEMPT" />
            <el-option :label="t('partnerMdm.modeSingleStage')" value="SINGLE_STAGE" />
            <el-option :label="t('partnerMdm.modeTwoStage')" value="TWO_STAGE" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.workflowCategory')">
          <el-input v-model="form.workflowCategory" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.requiredBeforeSubmit')">
          <el-input
            v-model="form.requiredBeforeSubmit"
            :placeholder="t('partnerMdm.requiredBeforeSubmitPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.reapprovalFields')">
          <el-input
            v-model="form.reapprovalTriggerFields"
            :placeholder="t('partnerMdm.reapprovalFieldsPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.exemptInternal')">
          <el-switch v-model="form.exemptInternalPartner" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.creditControlSwitch')">
          <el-switch v-model="form.creditControlEnabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="save">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<style scoped lang="scss">
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
