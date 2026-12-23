<script setup lang="ts">
/** 销售报价单独立页：支持报价查询、多行含税与项目归属报价创建及一键确认转单。 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { usePermissionStore } from '@/stores/permission'
import TaxAmounts from '@/components/TaxAmounts.vue'
import TaxConfigurationSelect from '@/components/TaxConfigurationSelect.vue'
import { confirmQuote, createQuote, listQuotes, type QuoteView, type SalesLineView } from '@/api/sales'
import { useOrderProjects } from '@/composables/useOrderProjects'
import { useSourceTaxConfigurations } from '@/composables/useSourceTaxConfigurations'

interface QuoteLineInput {
  key: number
  skuId: string
  projectId?: string
  taxConfigurationId?: string
  quantity: string
  unitPrice: string
}

const { t } = useI18n()
const router = useRouter()
const permissionStore = usePermissionStore()

/** 识别销售 409 缺失主数据映射错误，并按权限引导跳转或联系管理员。 */
async function handleMappingMissingError(error: unknown) {
  const errObj = error as { response?: { status?: number; data?: { message?: string } }; message?: string }
  const msg = errObj?.response?.data?.message || errObj?.message || ''
  const match = /MASTER_MAPPING_MISSING:(CRM|SRM|PROCUREMENT):(CUSTOMER|SUPPLIER|MATERIAL):([^\s]+)/.exec(msg)
  if (!match) return
  const [, domain, type, sourceId] = match
  if (!permissionStore.hasPermission('master:mapping:import')) {
    ElMessage.warning(t('salesPage.mappingMissingContactAdmin', { sourceId }))
    return
  }
  try {
    await ElMessageBox.confirm(
      t('salesPage.mappingMissingMessage', { sourceId }),
      t('salesPage.mappingMissingTitle'),
      {
        type: 'warning',
        confirmButtonText: t('salesPage.mappingMissingGoImport'),
        cancelButtonText: t('common.cancel'),
      },
    )
    await router.push({
      path: '/admin/master/source-mapping',
      query: { domain, type, sourceId },
    })
  } catch {
    // 用户取消跳转
  }
}

const loading = ref(false)
const quotes = ref<QuoteView[]>([])

let nextLineKey = 0
function emptyQuoteLine(): QuoteLineInput {
  return { key: nextLineKey++, skuId: '', quantity: '1', unitPrice: '' }
}

function hasTaxSnapshot(lines: SalesLineView[]) {
  return lines.some((line) => line.taxSnapshot)
}

const quoteDialog = ref(false)
const quoteSaving = ref(false)
const quoteForm = reactive({
  requestId: '',
  opportunityId: '',
  legalEntityCode: 'LE-PILOT-01',
  currencyCode: 'CNY',
  lines: [emptyQuoteLine()],
})
const { canSelectProject, projectOptions, loadOrderProjects } = useOrderProjects(() => quoteForm.legalEntityCode)
const { taxConfigurations, loadTaxConfigurations } = useSourceTaxConfigurations('SALE')
const positiveId = /^[1-9]\d*$/
const decimal = /^\d{1,13}(?:\.\d{1,6})?$/

/** 加载报价列表。 */
async function loadQuotes() {
  loading.value = true
  try {
    quotes.value = (await listQuotes()).data.data.records
  } finally {
    loading.value = false
  }
}

function openQuote() {
  quoteForm.requestId = `UI-QUOTE-${Date.now()}`
  quoteForm.opportunityId = ''
  quoteForm.lines = [emptyQuoteLine()]
  quoteDialog.value = true
  void loadOrderProjects()
  void loadTaxConfigurations(quoteForm.currencyCode)
}

function refreshTaxChoices() {
  quoteForm.lines.forEach((line) => {
    line.taxConfigurationId = undefined
  })
  void loadTaxConfigurations(quoteForm.currencyCode)
}

async function submitQuote() {
  const lines = quoteForm.lines.map(({ skuId, projectId, quantity, unitPrice, taxConfigurationId }) => ({
    skuId: skuId.trim(),
    projectId: projectId || undefined,
    quantity: quantity.trim(),
    unitPrice: unitPrice.trim(),
    taxConfigurationId: taxConfigurationId || undefined,
  }))
  if (!positiveId.test(quoteForm.opportunityId.trim()) || !quoteForm.legalEntityCode.trim()
      || !quoteForm.currencyCode.trim() || lines.some((line) => !positiveId.test(line.skuId)
        || !decimal.test(line.quantity) || !/[1-9]/.test(line.quantity) || !decimal.test(line.unitPrice))) {
    ElMessage.warning(t('salesPage.quoteRequired'))
    return
  }
  quoteSaving.value = true
  try {
    await createQuote({
      requestId: quoteForm.requestId,
      opportunityId: quoteForm.opportunityId.trim(),
      legalEntityCode: quoteForm.legalEntityCode.trim(),
      currencyCode: quoteForm.currencyCode.trim(),
      lines,
    })
    ElMessage.success(t('common.save'))
    quoteDialog.value = false
    await loadQuotes()
  } catch (error) {
    await handleMappingMissingError(error)
  } finally {
    quoteSaving.value = false
  }
}

const confirmingQuoteId = ref<string | number | null>(null)
const quoteConfirmTokens = new Map<string | number, string>()

async function confirm(row: QuoteView) {
  if (confirmingQuoteId.value === row.id) return
  let requestId = quoteConfirmTokens.get(row.id)
  if (!requestId) {
    requestId = `UI-QC-${row.id}-${Date.now()}`
    quoteConfirmTokens.set(row.id, requestId)
  }
  confirmingQuoteId.value = row.id
  try {
    await confirmQuote(row.id, requestId)
    quoteConfirmTokens.delete(row.id)
    ElMessage.success(t('common.success'))
    await loadQuotes()
  } catch (error) {
    await handleMappingMissingError(error)
  } finally {
    confirmingQuoteId.value = null
  }
}

onMounted(() => {
  void loadQuotes()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="sales-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.salesQuote') }}</h1>
      </div>
      <div class="header-actions">
        <el-button @click="loadQuotes">{{ t('common.refresh') }}</el-button>
        <el-button v-permission="'sales:quote:create'" type="primary" @click="openQuote">
          {{ t('salesPage.createQuote') }}
        </el-button>
      </div>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <el-table :data="quotes" border>
        <el-table-column type="expand">
          <template #default="{ row }">
            <el-table :data="row.lines || []" size="small">
              <el-table-column prop="lineNo" :label="t('salesPage.line')" width="80" />
              <el-table-column prop="skuCode" :label="t('manufacturingPage.sku')" />
              <el-table-column prop="projectId" :label="t('projectPage.project')" min-width="160" />
              <el-table-column prop="quantity" :label="t('manufacturingPage.quantity')" />
              <el-table-column prop="unitPrice" :label="t('salesPage.unitPrice')" />
              <el-table-column v-if="hasTaxSnapshot(row.lines)" :label="t('financeTax.configuration')" min-width="170">
                <template #default="{ row: line }"><TaxAmounts :snapshot="line.taxSnapshot" /></template>
              </el-table-column>
            </el-table>
          </template>
        </el-table-column>
        <el-table-column prop="quoteNo" :label="t('salesPage.quoteNo')" width="180" />
        <el-table-column prop="partnerId" :label="t('salesPage.partner')" width="120" />
        <el-table-column prop="currencyCode" :label="t('financePage.currency')" width="100" />
        <el-table-column prop="totalAmount" :label="t('financePage.amount')" width="130" />
        <el-table-column prop="status" :label="t('financePage.status')" width="120" />
        <el-table-column :label="t('common.actions')" width="140" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'sales:order:confirm'"
              size="small"
              :loading="confirmingQuoteId === row.id"
              :disabled="confirmingQuoteId === row.id || row.status !== 'DRAFT'"
              @click="confirm(row)"
            >
              {{ t('salesPage.confirm') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="quoteDialog" :title="t('salesPage.createQuote')" width="780px">
      <el-form label-position="top">
        <div class="quote-header">
          <el-form-item :label="t('salesPage.opportunityId')">
            <el-input v-model="quoteForm.opportunityId" inputmode="numeric" maxlength="19" />
          </el-form-item>
          <el-form-item :label="t('procurementPurchaseOrderPage.legalEntity')">
            <el-input v-model="quoteForm.legalEntityCode" maxlength="64" />
          </el-form-item>
          <el-form-item :label="t('financePage.currency')">
            <el-input v-model="quoteForm.currencyCode" maxlength="3" @change="refreshTaxChoices" />
          </el-form-item>
        </div>
        <el-table :data="quoteForm.lines" row-key="key">
          <el-table-column :label="t('salesPage.skuId')" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.skuId" inputmode="numeric" maxlength="19" :aria-label="t('salesPage.skuId')" />
            </template>
          </el-table-column>
          <el-table-column v-if="canSelectProject" :label="t('projectPage.project')" min-width="200">
            <template #default="{ row }">
              <el-select v-model="row.projectId" filterable clearable :placeholder="t('projectPage.project')">
                <el-option
                  v-for="project in projectOptions"
                  :key="project.value"
                  :label="project.label"
                  :value="project.value"
                />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column :label="t('manufacturingPage.quantity')" min-width="110">
            <template #default="{ row }">
              <el-input v-model="row.quantity" inputmode="decimal" :aria-label="t('manufacturingPage.quantity')" />
            </template>
          </el-table-column>
          <el-table-column :label="t('salesPage.unitPrice')" min-width="110">
            <template #default="{ row }">
              <el-input v-model="row.unitPrice" inputmode="decimal" :aria-label="t('salesPage.unitPrice')" />
            </template>
          </el-table-column>
          <el-table-column v-if="taxConfigurations.length" :label="t('financeTax.configuration')" min-width="210">
            <template #default="{ row }">
              <TaxConfigurationSelect v-model="row.taxConfigurationId" :configurations="taxConfigurations" />
            </template>
          </el-table-column>
          <el-table-column :label="t('common.actions')" width="80">
            <template #default="{ $index }">
              <el-button
                link
                type="danger"
                :disabled="quoteForm.lines.length <= 1"
                @click="quoteForm.lines.splice($index, 1)"
              >
                {{ t('common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-button
          class="add-quote-line"
          text
          :disabled="quoteForm.lines.length >= 200"
          @click="quoteForm.lines.push(emptyQuoteLine())"
        >
          {{ t('salesPage.addLine') }}
        </el-button>
      </el-form>
      <template #footer>
        <el-button @click="quoteDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button v-permission="'sales:quote:create'" type="primary" :loading="quoteSaving" @click="submitQuote">
          {{ t('common.save') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.sales-page {
  display: grid;
  gap: 16px;
}

.header-actions {
  display: flex;
  gap: 8px;
}

.quote-header {
  display: grid;
  grid-template-columns: 1fr 1fr 110px;
  gap: 12px;
}

.add-quote-line {
  margin-top: 10px;
}
</style>
