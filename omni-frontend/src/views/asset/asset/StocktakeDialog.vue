<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import type { AssetStatus, AssetSummary } from '@/api/asset-asset'
import { usePermissionStore } from '@/stores/permission'
import {
  approveAssetStocktake,
  confirmAssetStocktake,
  createAssetStocktake,
  listAssetStocktakes,
  type AssetStocktakeView,
} from '@/api/asset-stocktake'

const visible = defineModel<boolean>({ required: true })
const props = defineProps<{
  asset: AssetSummary | null
  statusLabels: Record<AssetStatus, { label: string }>
}>()
const emit = defineEmits<{ confirmed: [] }>()
const { t } = useI18n()
const permissionStore = usePermissionStore()
const rows = ref<AssetStocktakeView[]>([])
const loading = ref(false)
const actionPending = ref(false)
const form = reactive({ actualFound: true, note: '' })

watch(visible, async (opened) => {
  const assetId = props.asset?.id
  if (!opened || assetId == null) return
  rows.value = []
  Object.assign(form, { actualFound: true, note: '' })
  loading.value = true
  try {
    const response = await listAssetStocktakes()
    if (visible.value && props.asset?.id === assetId) {
      rows.value = response.data.data.filter(row => String(row.assetId) === String(assetId))
    }
  } finally {
    loading.value = false
  }
})

async function saveRecord(operation: () => ReturnType<typeof createAssetStocktake>, confirmed = false) {
  if (actionPending.value) return
  actionPending.value = true
  try {
    const response = await operation()
    const record = response.data.data
    rows.value = [record, ...rows.value.filter(row => row.id !== record.id)]
    ElMessage.success(t('assetStocktakePage.saved'))
    if (confirmed) emit('confirmed')
  } finally {
    actionPending.value = false
  }
}

async function createRecord() {
  if (!props.asset) return
  const assetId = String(props.asset.id)
  await saveRecord(() => createAssetStocktake(assetId, form.actualFound, form.note.trim()))
  form.note = ''
}
</script>

<template>
  <el-dialog
    v-model="visible"
    :title="[t('assetStocktakePage.title'), asset?.assetNo, asset?.name].filter(Boolean).join(' · ')"
    :close-on-click-modal="!actionPending"
    :close-on-press-escape="!actionPending"
    :show-close="!actionPending"
    width="min(960px, 95vw)"
  >
    <el-form v-if="asset && permissionStore.hasPermission('asset:asset:update') && !['DISPOSED', 'SCRAPPED'].includes(asset.status)" inline>
      <el-form-item :label="t('assetStocktakePage.physicalResult')">
        <el-radio-group v-model="form.actualFound">
          <el-radio-button :value="true">{{ t('assetStocktakePage.found') }}</el-radio-button>
          <el-radio-button :value="false">{{ t('assetStocktakePage.missing') }}</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item :label="t('assetStocktakePage.note')">
        <el-input v-model="form.note" :maxlength="500" />
      </el-form-item>
      <el-form-item>
        <el-button
          v-permission="'asset:asset:update'"
          type="primary"
          :loading="actionPending"
          :disabled="loading"
          @click="createRecord"
        >
          {{ t('assetStocktakePage.register') }}
        </el-button>
      </el-form-item>
    </el-form>
    <el-table v-loading="loading" :data="rows" row-key="id" stripe>
      <el-table-column prop="stocktakeNo" :label="t('assetStocktakePage.number')" min-width="140" />
      <el-table-column :label="t('assetStocktakePage.expectedStatus')" min-width="115">
        <template #default="{ row }">{{ statusLabels[row.expectedStatus as AssetStatus]?.label ?? row.expectedStatus }}</template>
      </el-table-column>
      <el-table-column :label="t('assetStocktakePage.physicalResult')" min-width="110">
        <template #default="{ row }">{{ t(row.actualFound ? 'assetStocktakePage.found' : 'assetStocktakePage.missing') }}</template>
      </el-table-column>
      <el-table-column :label="t('assetStocktakePage.status')" min-width="120">
        <template #default="{ row }">
          {{ t(`assetStocktakePage.state.${row.status === 'PENDING' ? row.approvalStatus : row.status}`) }}
        </template>
      </el-table-column>
      <el-table-column prop="note" :label="t('assetStocktakePage.note')" min-width="135" show-overflow-tooltip />
      <el-table-column :label="t('assetStocktakePage.voucher')" min-width="150">
        <template #default="{ row }">{{ row.writeOffVoucherId || (!row.actualFound && row.confirmedActionId) || '—' }}</template>
      </el-table-column>
      <el-table-column :label="t('common.actions')" width="145">
        <template #default="{ row }">
          <el-button
            v-if="row.status === 'PENDING' && row.approvalStatus === 'PENDING'"
            v-permission="'asset:disposal:approve'"
            link
            type="primary"
            :disabled="actionPending"
            @click="saveRecord(() => approveAssetStocktake(row.id))"
          >
            {{ t('assetStocktakePage.approve') }}
          </el-button>
          <el-button
            v-if="row.status === 'PENDING' && row.approvalStatus === 'APPROVED'"
            v-permission="'asset:asset:update'"
            link
            type="primary"
            :disabled="actionPending"
            @click="saveRecord(() => confirmAssetStocktake(row.id), true)"
          >
            {{ t(row.actualFound ? 'common.confirm' : 'assetStocktakePage.confirmWriteOff') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-dialog>
</template>
