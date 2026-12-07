<script setup lang="ts">
/** 盘点待处理记录的原因审批与重分类回执。 */
import { computed, reactive, ref, watch } from 'vue'
import { usePermissionStore } from '@/stores/permission'
import {
  getStocktakeResolution,
  listStocktakeResolutionReasons,
  retryStocktakeResolution,
  submitStocktakeResolution,
  type StocktakePendingView,
  type StocktakeResolutionReason,
  type StocktakeResolutionView,
} from '@/api/finance'

const props = defineProps<{ row: StocktakePendingView; asOf: boolean }>()
const open = defineModel<boolean>({ required: true })
const emit = defineEmits<{ updated: [] }>()
const permissionStore = usePermissionStore()
const terminalStates = ['REJECTED', 'CANCELLED', 'POSTING_FAILED']
const retryableStates = ['STARTING', 'START_FAILED', 'APPROVED', 'POSTING_FAILED']
const review = ref<StocktakeResolutionView | null>(null)
const loaded = ref(false)
const loading = ref(false)
const saving = ref(false)
const reasons = ref<StocktakeResolutionReason[]>([])
const reasonsLoading = ref(false)
const allowed = computed(() => !props.asOf && props.row.status === 'PENDING'
  && permissionStore.hasPermission('finance:stocktake:resolve'))
const canStart = computed(() => loaded.value && allowed.value
  && (!review.value || terminalStates.includes(review.value.status)))
const canRetry = computed(() => allowed.value && review.value && retryableStates.includes(review.value.status))
const form = reactive({ actionId: '', postingDate: '', reasonCode: '', reason: '', responsibility: '', evidenceRef: '' })
const canSubmit = computed(() => !saving.value && !reasonsLoading.value && form.postingDate
  && reasons.value.some(reason => reason.code === form.reasonCode)
  && form.reason.trim() && form.responsibility.trim() && form.evidenceRef.trim())
let reasonRequest = 0

async function refresh() {
  loading.value = true
  try {
    review.value = (await getStocktakeResolution(props.row.id)).data.data ?? null
    loaded.value = true
  } finally {
    loading.value = false
  }
}

async function loadReasons() {
  const request = ++reasonRequest
  reasons.value = []
  form.reasonCode = ''
  if (!canStart.value || !form.postingDate) {
    reasonsLoading.value = false
    return
  }
  reasonsLoading.value = true
  try {
    const response = await listStocktakeResolutionReasons(props.row.id, form.postingDate)
    if (request === reasonRequest) reasons.value = response.data.data
  } finally {
    if (request === reasonRequest) reasonsLoading.value = false
  }
}

function newActionId() {
  const suffix = Array.from(crypto.getRandomValues(new Uint32Array(2)), value => value.toString(16).padStart(8, '0')).join('')
  return 'ST-RES-' + props.row.id + '-' + suffix
}

async function submit() {
  if (!canStart.value || !canSubmit.value) return
  saving.value = true
  try {
    form.actionId ||= newActionId()
    review.value = (await submitStocktakeResolution(props.row.id, { ...form, version: props.row.version })).data.data
    Object.assign(form, { actionId: '', postingDate: '', reasonCode: '', reason: '', responsibility: '', evidenceRef: '' })
    emit('updated')
  } finally {
    saving.value = false
  }
}

async function retry() {
  if (!canRetry.value || !review.value || saving.value) return
  saving.value = true
  try {
    review.value = (await retryStocktakeResolution(props.row.id, review.value.actionId)).data.data
    emit('updated')
  } finally {
    saving.value = false
  }
}

watch([() => form.postingDate, canStart], loadReasons)
void refresh()
</script>

<template>
  <el-dialog v-model="open" :title="$t('stocktakeResolution.title')" width="min(94vw, 700px)">
    <div v-loading="loading">
      <el-descriptions :column="2" border>
        <el-descriptions-item :label="$t('warehouseStocktake.source')">{{ row.sourceDocumentId }}</el-descriptions-item>
        <el-descriptions-item :label="$t('warehouseStocktake.voucher')">{{ row.voucherId }}</el-descriptions-item>
        <el-descriptions-item :label="$t('warehouseStocktake.pendingAmount')">
          {{ row.pendingAmount }} {{ row.currencyCode }}
        </el-descriptions-item>
        <el-descriptions-item v-if="review" :label="$t('warehouseStocktake.status')">
          {{ $t('stocktakeResolution.states.' + review.status) }}
        </el-descriptions-item>
      </el-descriptions>

      <el-descriptions v-if="review" :column="2" border class="resolution-details">
        <el-descriptions-item :label="$t('stocktakeResolution.process')">
          {{ review.processInstanceId ?? '—' }}
        </el-descriptions-item>
        <el-descriptions-item :label="$t('stocktakeResolution.secondVoucher')">
          {{ review.voucherId ?? '—' }}
        </el-descriptions-item>
        <el-descriptions-item :label="$t('stocktakeResolution.postingDate')">{{ review.postingDate }}</el-descriptions-item>
        <el-descriptions-item :label="$t('stocktakeResolution.offsetAccount')">{{ review.offsetAccountCode }}</el-descriptions-item>
        <el-descriptions-item :label="$t('warehouseStocktake.reason')" :span="2">
          {{ review.reasonCode }} · {{ review.reason }}
        </el-descriptions-item>
        <el-descriptions-item :label="$t('stocktakeResolution.responsibility')">{{ review.responsibility }}</el-descriptions-item>
        <el-descriptions-item :label="$t('stocktakeResolution.evidenceRef')">{{ review.evidenceRef }}</el-descriptions-item>
        <el-descriptions-item :label="$t('warehouseStocktake.rule')">{{ review.ruleVersion }}</el-descriptions-item>
        <el-descriptions-item :label="$t('stocktakeResolution.decidedBy')">
          {{ review.decisionUserId ?? '—' }} {{ review.decisionAt }}
        </el-descriptions-item>
      </el-descriptions>
      <el-alert v-if="review?.failureMessage" type="warning" :title="review.failureMessage" :closable="false" show-icon />

      <el-form v-if="canStart" label-position="top" class="resolution-details" @submit.prevent="submit">
        <el-form-item :label="$t('stocktakeResolution.postingDate')" required>
          <el-date-picker v-model="form.postingDate" type="date" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item :label="$t('stocktakeResolution.reasonCode')" required>
          <el-select v-model="form.reasonCode" :loading="reasonsLoading" :disabled="!form.postingDate">
            <el-option
              v-for="reason in reasons"
              :key="reason.code"
              :value="reason.code"
              :label="reason.name + ' · ' + reason.accountCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('warehouseStocktake.reason')" required>
          <el-input v-model="form.reason" maxlength="200" />
        </el-form-item>
        <el-form-item :label="$t('stocktakeResolution.responsibility')" required>
          <el-input v-model="form.responsibility" maxlength="200" />
        </el-form-item>
        <el-form-item :label="$t('stocktakeResolution.evidenceRef')" required>
          <el-input v-model="form.evidenceRef" maxlength="128" />
        </el-form-item>
        <el-button
          v-permission="'finance:stocktake:resolve'"
          native-type="submit"
          type="primary"
          :disabled="!canSubmit"
          :loading="saving"
        >
          {{ $t('stocktakeResolution.submit') }}
        </el-button>
      </el-form>
    </div>
    <template #footer>
      <el-button v-if="canRetry" v-permission="'finance:stocktake:resolve'" :loading="saving" @click="retry">
        {{ $t('stocktakeResolution.retry') }}
      </el-button>
      <el-button :loading="loading" @click="refresh">{{ $t('stocktakeResolution.refresh') }}</el-button>
      <el-button @click="open = false">{{ $t('common.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.resolution-details { margin-top: 16px; }
</style>
