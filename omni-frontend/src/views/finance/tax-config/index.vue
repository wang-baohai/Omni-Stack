<script setup lang="ts">
/** 税务配置参照数据治理页：查询已发布外部税务配置版本并受控发布新版本。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  listTaxConfigurations,
  publishTaxConfiguration,
  type TaxConfigurationView,
} from '@/api/finance'

const { t } = useI18n()

const loading = ref(false)
const submitting = ref(false)
const rows = ref<TaxConfigurationView[]>([])

const dialogVisible = ref(false)
const form = reactive<{
  legalEntityCode: string
  currencyCode: string
  direction: 'PURCHASE' | 'SALE'
  providerCode: string
  externalConfigCode: string
  externalVersion: string
  invoiceType: string
  taxCode: string
  rate: string
  effectiveFrom: string
  effectiveThrough: string
  approvalRef: string
}>({
  legalEntityCode: 'LE-PILOT-01',
  currencyCode: 'CNY',
  direction: 'SALE',
  providerCode: 'TAX-EXT',
  externalConfigCode: '',
  externalVersion: '',
  invoiceType: 'VAT_SPECIAL',
  taxCode: 'VAT13',
  rate: '0.130000',
  effectiveFrom: new Date().toISOString().slice(0, 10),
  effectiveThrough: '2099-12-31',
  approvalRef: '',
})

/** 加载已发布的外部税务配置版本列表。 */
async function loadVersions() {
  loading.value = true
  try {
    const response = await listTaxConfigurations()
    rows.value = response.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 打开发布税务配置弹窗。 */
function openPublishDialog() {
  form.externalConfigCode = ''
  form.externalVersion = ''
  form.approvalRef = ''
  dialogVisible.value = true
}

/** 提交发布新的税务配置版本。 */
async function submitPublish() {
  const requiredValues = [
    form.legalEntityCode,
    form.currencyCode,
    form.providerCode,
    form.externalConfigCode,
    form.externalVersion,
    form.invoiceType,
    form.taxCode,
    form.rate,
    form.effectiveFrom,
    form.effectiveThrough,
    form.approvalRef,
  ]
  if (requiredValues.some((v) => !v.trim())) {
    ElMessage.warning(t('finance.taxConfigPage.requiredFields'))
    return
  }
  submitting.value = true
  try {
    await publishTaxConfiguration({
      legalEntityCode: form.legalEntityCode.trim().toUpperCase(),
      currencyCode: form.currencyCode.trim().toUpperCase(),
      direction: form.direction,
      providerCode: form.providerCode.trim(),
      externalConfigCode: form.externalConfigCode.trim(),
      externalVersion: form.externalVersion.trim(),
      invoiceType: form.invoiceType.trim(),
      taxCode: form.taxCode.trim(),
      rate: form.rate.trim(),
      effectiveFrom: form.effectiveFrom,
      effectiveThrough: form.effectiveThrough,
      approvalRef: form.approvalRef.trim(),
    })
    ElMessage.success(t('finance.taxConfigPage.configPublished'))
    dialogVisible.value = false
    await loadVersions()
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  void loadVersions()
})
</script>

<template>
  <div class="finance-tax-config-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('finance.taxConfigPage.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('finance.taxConfigPage.desc') }}</p>
      </div>
      <div class="omni-page-header__actions">
        <el-button
          v-permission="'finance:tax:configure'"
          type="primary"
          @click="openPublishDialog"
        >
          {{ t('finance.taxConfigPage.publishConfig') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column :label="t('finance.taxConfigPage.legalEntityCode')" min-width="130">
          <template #default="{ row }">{{ row.configuration.legalEntityCode }}</template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.currencyCode')" width="90">
          <template #default="{ row }">{{ row.configuration.currencyCode }}</template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.direction')" width="120">
          <template #default="{ row }">
            <el-tag size="small" :type="row.configuration.direction === 'SALE' ? 'success' : 'warning'">
              {{ row.configuration.direction === 'SALE'
                ? t('finance.taxConfigPage.directionSale')
                : t('finance.taxConfigPage.directionPurchase') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.taxCode')" width="120">
          <template #default="{ row }">{{ row.configuration.taxCode }}</template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.rate')" width="110">
          <template #default="{ row }">{{ row.configuration.rate }}</template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.providerCode')" min-width="120">
          <template #default="{ row }">{{ row.configuration.providerCode }}</template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.externalVersion')" min-width="140">
          <template #default="{ row }">
            {{ row.configuration.externalConfigCode }} / {{ row.configuration.externalVersion }}
          </template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.effectiveFrom')" width="120">
          <template #default="{ row }">{{ row.configuration.effectiveFrom }}</template>
        </el-table-column>
        <el-table-column :label="t('finance.taxConfigPage.effectiveThrough')" width="120">
          <template #default="{ row }">{{ row.configuration.effectiveThrough }}</template>
        </el-table-column>
        <el-table-column prop="approvalRef" :label="t('finance.taxConfigPage.approvalRef')" min-width="140" />
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="t('finance.taxConfigPage.publishConfig')" width="560px">
      <el-form label-width="130px">
        <el-form-item :label="t('finance.taxConfigPage.legalEntityCode')" required>
          <el-input v-model="form.legalEntityCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.currencyCode')" required>
          <el-input v-model="form.currencyCode" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.direction')" required>
          <el-select v-model="form.direction" style="width: 100%">
            <el-option :label="t('finance.taxConfigPage.directionSale')" value="SALE" />
            <el-option :label="t('finance.taxConfigPage.directionPurchase')" value="PURCHASE" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.providerCode')" required>
          <el-input v-model="form.providerCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.externalConfigCode')" required>
          <el-input v-model="form.externalConfigCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.externalVersion')" required>
          <el-input v-model="form.externalVersion" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.invoiceType')" required>
          <el-input v-model="form.invoiceType" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.taxCode')" required>
          <el-input v-model="form.taxCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.rate')" required>
          <el-input v-model="form.rate" maxlength="16" />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.effectiveFrom')" required>
          <el-date-picker
            v-model="form.effectiveFrom"
            type="date"
            value-format="YYYY-MM-DD"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.effectiveThrough')" required>
          <el-date-picker
            v-model="form.effectiveThrough"
            type="date"
            value-format="YYYY-MM-DD"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('finance.taxConfigPage.approvalRef')" required>
          <el-input v-model="form.approvalRef" maxlength="128" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitPublish">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.finance-tax-config-page {
  display: grid;
  gap: 16px;
}
</style>
