<script setup lang="ts">
/**
 * 客商建档向导：内置工商联想、信用代码校验、境内外/分类/草稿与跨库实时预判重阻断。
 */
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { createPartner } from '@/api/master'
import {
  enterpriseSuggest,
  partnerPreflightDuplicate,
  type EnterpriseProfile,
  type PartnerPreflightResult,
} from '@/api/partner-enterprise'

const props = defineProps<{
  /** 向导是否可见。 */
  modelValue: boolean
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'created'): void
}>()

const { t } = useI18n()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const form = reactive({
  partnerCode: '',
  partnerName: '',
  partnerType: 'COMPANY',
  domicileType: 'DOMESTIC',
  partnerCategory: 'DIRECT',
  businessSegment: 'DEFAULT',
  asDraft: false,
  roles: ['CUSTOMER'] as string[],
  creditCode: '',
  shortName: '',
})

const submitting = ref(false)
const checking = ref(false)
const suggestions = ref<EnterpriseProfile[]>([])
const preflight = ref<PartnerPreflightResult | null>(null)

/** 重置向导状态。 */
function resetWizard() {
  Object.assign(form, {
    partnerCode: '',
    partnerName: '',
    partnerType: 'COMPANY',
    domicileType: 'DOMESTIC',
    partnerCategory: 'DIRECT',
    businessSegment: 'DEFAULT',
    asDraft: false,
    roles: ['CUSTOMER'],
    creditCode: '',
    shortName: '',
  })
  suggestions.value = []
  preflight.value = null
}

watch(
  () => props.modelValue,
  (open) => {
    if (!open) resetWizard()
  },
)

/** 调用工商信息联想。 */
async function loadSuggestions() {
  if (!form.partnerName.trim()) {
    ElMessage.warning(t('partnerMdm.enterpriseNameRequired'))
    return
  }
  const response = await enterpriseSuggest(form.partnerName.trim())
  suggestions.value = response.data.data ?? []
}

/** 实时跨库预判重。 */
async function runPreflight() {
  if (!form.partnerName.trim() && !form.creditCode.trim() && !form.shortName.trim()) return
  checking.value = true
  try {
    const response = await partnerPreflightDuplicate({
      name: form.partnerName.trim() || undefined,
      creditCode: form.creditCode.trim() || undefined,
      shortName: form.shortName.trim() || undefined,
    })
    preflight.value = response.data.data
  } finally {
    checking.value = false
  }
}

/** 采用工商联想条目。 */
function applySuggestion(profile: EnterpriseProfile) {
  form.partnerName = profile.name
  form.creditCode = profile.creditCode ?? ''
  if (profile.domicileType) {
    form.domicileType = profile.domicileType
  }
  void runPreflight()
}

/** 提交建档。 */
async function submit() {
  if (!form.partnerCode.trim() || !form.partnerName.trim() || form.roles.length === 0) {
    ElMessage.warning(t('partnerMdm.requiredFieldsWarn'))
    return
  }
  if (!preflight.value) {
    await runPreflight()
  }
  if (preflight.value && !preflight.value.allowSubmit) {
    ElMessage.error(t('partnerMdm.preflightBlockedError'))
    return
  }
  submitting.value = true
  try {
    await createPartner({
      partnerCode: form.partnerCode.trim().toUpperCase(),
      partnerName: form.partnerName.trim(),
      partnerType: form.partnerType,
      roles: [...form.roles],
      creditCode: form.creditCode.trim() || undefined,
      shortName: form.shortName.trim() || undefined,
      domicileType: form.domicileType,
      partnerCategory: form.partnerCategory.trim() || undefined,
      businessSegment: form.businessSegment.trim() || undefined,
      asDraft: form.asDraft,
    })
    ElMessage.success(t('partnerMdm.createdSuccess'))
    emit('created')
    visible.value = false
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" :title="t('partnerMdm.createPartner')" width="740px" destroy-on-close>
    <el-form label-width="130px">
      <el-form-item :label="t('partnerMdm.enterpriseName')" required>
        <el-input
          v-model="form.partnerName"
          maxlength="200"
          :placeholder="t('partnerMdm.enterpriseNamePlaceholder')"
        >
          <template #append>
            <el-button :loading="checking" @click="runPreflight">{{ t('partnerMdm.preflight') }}</el-button>
          </template>
        </el-input>
        <el-button link type="primary" :disabled="!form.partnerName" @click="loadSuggestions">
          {{ t('partnerMdm.enterpriseSuggest') }}
        </el-button>
      </el-form-item>
      <el-form-item :label="t('partnerMdm.creditCode')">
        <el-input
          v-model="form.creditCode"
          maxlength="64"
          :placeholder="t('partnerMdm.creditCodePlaceholder')"
          @blur="runPreflight"
        />
      </el-form-item>
      <el-form-item :label="t('partnerMdm.shortName')">
        <el-input v-model="form.shortName" maxlength="100" />
      </el-form-item>
      <el-form-item :label="t('partnerMdm.partnerType')" required>
        <el-select v-model="form.partnerType" style="width: 180px">
          <el-option :label="t('partnerMdm.typeCompany')" value="COMPANY" />
          <el-option :label="t('partnerMdm.typePerson')" value="PERSON" />
        </el-select>
      </el-form-item>
      <el-form-item :label="t('partnerMdm.domicileType')">
        <el-select v-model="form.domicileType" style="width: 180px">
          <el-option :label="t('partnerMdm.domicileDomestic')" value="DOMESTIC" />
          <el-option :label="t('partnerMdm.domicileOverseas')" value="OVERSEAS" />
        </el-select>
      </el-form-item>
      <el-form-item :label="t('partnerMdm.partnerCategory')">
        <el-input v-model="form.partnerCategory" maxlength="64" style="width: 180px" />
      </el-form-item>
      <el-form-item :label="t('partnerMdm.businessSegment')">
        <el-input v-model="form.businessSegment" maxlength="64" style="width: 180px" />
      </el-form-item>
      <el-form-item :label="t('partnerMdm.role')" required>
        <el-checkbox-group v-model="form.roles">
          <el-checkbox value="CUSTOMER">{{ t('partnerMdm.roleCustomer') }}</el-checkbox>
          <el-checkbox value="SUPPLIER">{{ t('partnerMdm.roleSupplier') }}</el-checkbox>
        </el-checkbox-group>
      </el-form-item>
      <el-form-item :label="t('partnerMdm.partnerCode')" required>
        <el-input
          v-model="form.partnerCode"
          maxlength="64"
          :placeholder="t('partnerMdm.partnerCodePlaceholder')"
        />
      </el-form-item>
      <el-form-item :label="t('partnerMdm.asDraft')">
        <el-switch v-model="form.asDraft" />
      </el-form-item>
    </el-form>

    <el-alert
      v-if="preflight"
      :type="preflight.conflictLevel === 'BLOCK' ? 'error' : preflight.conflictLevel === 'WARN' ? 'warning' : 'success'"
      :title="
        preflight.conflictLevel === 'BLOCK'
          ? t('partnerMdm.preflightBlock')
          : preflight.conflictLevel === 'WARN'
            ? t('partnerMdm.preflightWarn')
            : t('partnerMdm.preflightNone')
      "
      :closable="false"
      show-icon
    >
      <div v-for="hit in preflight.hits" :key="`${hit.hitType}-${hit.partnerId}`">
        {{ hit.hitType }} · {{ hit.partnerCode }} · {{ hit.maskedName }} · {{ hit.reason }}
      </div>
    </el-alert>

    <el-table v-if="suggestions.length" :data="suggestions" size="small" border class="wizard-gap">
      <el-table-column prop="name" :label="t('partnerMdm.suggestName')" />
      <el-table-column prop="creditCode" :label="t('partnerMdm.creditCode')" width="180" />
      <el-table-column prop="enterpriseStatus" :label="t('partnerMdm.suggestStatus')" width="100" />
      <el-table-column :label="t('common.actions')" width="96">
        <template #default="{ row }">
          <el-button link type="primary" @click="applySuggestion(row)">
            {{ t('partnerMdm.applySuggestion') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <template #footer>
      <el-button @click="visible = false">{{ t('common.cancel') }}</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">
        {{ t('partnerMdm.submitCreate') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped lang="scss">
.wizard-gap {
  margin-top: 12px;
}
</style>
