<script setup lang="ts">
/** 产品、销售政策与阶梯运价管理页（含实时运价试算沙箱与全量 CRUD 弹窗）。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createProduct,
  createRateTariff,
  createSalesPolicy,
  deleteProduct,
  deleteRateTariff,
  deleteSalesPolicy,
  listProducts,
  listSalesPolicies,
  pageRateTariffs,
  simulateRate,
  updateProduct,
  updateRateTariff,
  updateSalesPolicy,
  type PrcProductVO,
  type PrcRateTariffVO,
  type PrcSalesPolicyVO,
  type ProductSavePayload,
  type RateCalcResultVO,
  type RateTariffSavePayload,
  type SalesPolicySavePayload,
} from '@/api/pricing'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const activeTab = ref('tariffs')
const loading = ref(false)
const saving = ref(false)
const sandboxVisible = ref(false)

const products = ref<PrcProductVO[]>([])
const policies = ref<PrcSalesPolicyVO[]>([])
const tariffs = ref<PrcRateTariffVO[]>([])
const tariffTotal = ref(0)

const weightBreakOptions = ['M', 'N', 'Q45', 'Q100', 'Q300', 'Q500', 'Q1000']

const tariffQuery = reactive({
  pageNum: 1,
  pageSize: 20,
  origin: '',
  dest: '',
  salesPolicyCode: '',
  agentSixCode: '',
})

const calcForm = reactive({
  origin: 'PVG',
  dest: 'LAX',
  salesPolicyCode: 'CONTRACT',
  agentSixCode: 'AGT001',
  productCode: 'GEN',
  di: 'I',
  flightDate: new Date().toISOString().slice(0, 10),
  grossWeight: '500.000',
  volume: '1.200',
})
const calcResult = ref<RateCalcResultVO | null>(null)

// 阶梯运价弹窗
const tariffDialogVisible = ref(false)
const editingTariffId = ref<number | null>(null)
const tariffForm = reactive<RateTariffSavePayload>({
  tariffCode: '',
  salesPolicyCode: 'STD_112',
  origin: 'PVG',
  dest: 'LAX',
  agentSixCode: '',
  vipCode: '',
  productCode: 'GEN',
  commodityCode: '',
  splCode: '',
  di: 'I',
  weightBreakCode: 'Q100',
  minWeight: '100.000',
  maxWeight: '300.000',
  unitPrice: '25.0000',
  minCharge: '0.0000',
  currencyCode: 'CNY',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: '',
  status: 'NORMAL',
})

// 销售政策弹窗
const policyDialogVisible = ref(false)
const editingPolicyId = ref<number | null>(null)
const policyForm = reactive<SalesPolicySavePayload>({
  salesPolicyCode: '',
  salesPolicyName: '',
  salesPolicyNameEn: '',
  policyType: 'Standard',
  applyType: '112',
  requireLimitFlag: 0,
  status: 'NORMAL',
})

// 货运产品弹窗
const productDialogVisible = ref(false)
const editingProductId = ref<number | null>(null)
const productForm = reactive<ProductSavePayload>({
  productCode: '',
  productName: '',
  productNameEn: '',
  allowedSplCodes: '',
  allowedCommodities: '',
  allowedVoyageFlightsJson: '',
  status: 'ONLINE',
})

async function loadTariffs() {
  const res = await pageRateTariffs({
    pageNum: tariffQuery.pageNum,
    pageSize: tariffQuery.pageSize,
    origin: tariffQuery.origin.trim() || undefined,
    dest: tariffQuery.dest.trim() || undefined,
    salesPolicyCode: tariffQuery.salesPolicyCode.trim() || undefined,
    agentSixCode: tariffQuery.agentSixCode.trim() || undefined,
  })
  tariffs.value = res.data.data.records
  tariffTotal.value = res.data.data.total
}

async function loadAll() {
  loading.value = true
  try {
    const [p, s] = await Promise.all([listProducts(), listSalesPolicies(), loadTariffs()])
    products.value = p.data.data
    policies.value = s.data.data
  } finally {
    loading.value = false
  }
}

function handleSearchTariffs() {
  tariffQuery.pageNum = 1
  void loadTariffs()
}

function handleResetTariffs() {
  tariffQuery.origin = ''
  tariffQuery.dest = ''
  tariffQuery.salesPolicyCode = ''
  tariffQuery.agentSixCode = ''
  tariffQuery.pageNum = 1
  void loadTariffs()
}

function openCreateTariff() {
  editingTariffId.value = null
  Object.assign(tariffForm, {
    tariffCode: '',
    salesPolicyCode: 'STD_112',
    origin: 'PVG',
    dest: 'LAX',
    agentSixCode: '',
    vipCode: '',
    productCode: 'GEN',
    commodityCode: '',
    splCode: '',
    di: 'I',
    weightBreakCode: 'Q100',
    minWeight: '100.000',
    maxWeight: '',
    unitPrice: '25.0000',
    minCharge: '0.0000',
    currencyCode: 'CNY',
    effectiveDate: new Date().toISOString().slice(0, 10),
    expireDate: '',
    status: 'NORMAL',
  })
  tariffDialogVisible.value = true
}

function openEditTariff(row: PrcRateTariffVO) {
  editingTariffId.value = row.id
  Object.assign(tariffForm, {
    tariffCode: row.tariffCode,
    salesPolicyCode: row.salesPolicyCode,
    origin: row.origin,
    dest: row.dest,
    agentSixCode: row.agentSixCode ?? '',
    vipCode: row.vipCode ?? '',
    productCode: row.productCode ?? '',
    commodityCode: row.commodityCode ?? '',
    splCode: row.splCode ?? '',
    di: row.di,
    weightBreakCode: row.weightBreakCode,
    minWeight: String(row.minWeight ?? '0.000'),
    maxWeight: row.maxWeight != null ? String(row.maxWeight) : '',
    unitPrice: String(row.unitPrice ?? '0.0000'),
    minCharge: row.minCharge != null ? String(row.minCharge) : '0.0000',
    currencyCode: row.currencyCode || 'CNY',
    effectiveDate: row.effectiveDate,
    expireDate: row.expireDate ?? '',
    status: row.status,
  })
  tariffDialogVisible.value = true
}

async function submitTariff() {
  saving.value = true
  try {
    const payload: RateTariffSavePayload = {
      tariffCode: tariffForm.tariffCode.trim(),
      salesPolicyCode: tariffForm.salesPolicyCode.trim(),
      origin: tariffForm.origin.trim().toUpperCase(),
      dest: tariffForm.dest.trim().toUpperCase(),
      agentSixCode: tariffForm.agentSixCode?.trim() || undefined,
      vipCode: tariffForm.vipCode?.trim() || undefined,
      productCode: tariffForm.productCode?.trim() || undefined,
      commodityCode: tariffForm.commodityCode?.trim() || undefined,
      splCode: tariffForm.splCode?.trim() || undefined,
      di: tariffForm.di,
      weightBreakCode: tariffForm.weightBreakCode,
      minWeight: tariffForm.minWeight.trim(),
      maxWeight: tariffForm.maxWeight?.trim() || undefined,
      unitPrice: tariffForm.unitPrice.trim(),
      minCharge: tariffForm.minCharge?.trim() || '0.0000',
      currencyCode: tariffForm.currencyCode.trim().toUpperCase() || 'CNY',
      effectiveDate: tariffForm.effectiveDate,
      expireDate: tariffForm.expireDate || undefined,
      status: tariffForm.status,
    }
    if (editingTariffId.value) {
      await updateRateTariff(editingTariffId.value, payload)
    } else {
      await createRateTariff(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    tariffDialogVisible.value = false
    await loadTariffs()
  } finally {
    saving.value = false
  }
}

async function handleDeleteTariff(row: PrcRateTariffVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: row.tariffCode }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteRateTariff(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadTariffs()
}

function openCreatePolicy() {
  editingPolicyId.value = null
  Object.assign(policyForm, {
    salesPolicyCode: '',
    salesPolicyName: '',
    salesPolicyNameEn: '',
    policyType: 'Standard',
    applyType: '112',
    requireLimitFlag: 0,
    status: 'NORMAL',
  })
  policyDialogVisible.value = true
}

function openEditPolicy(row: PrcSalesPolicyVO) {
  editingPolicyId.value = row.id
  Object.assign(policyForm, {
    salesPolicyCode: row.salesPolicyCode,
    salesPolicyName: row.salesPolicyName,
    salesPolicyNameEn: row.salesPolicyNameEn ?? '',
    policyType: row.policyType,
    applyType: row.applyType,
    requireLimitFlag: row.requireLimitFlag ?? 0,
    status: row.status,
  })
  policyDialogVisible.value = true
}

async function submitPolicy() {
  saving.value = true
  try {
    const payload: SalesPolicySavePayload = {
      salesPolicyCode: policyForm.salesPolicyCode.trim(),
      salesPolicyName: policyForm.salesPolicyName.trim(),
      salesPolicyNameEn: policyForm.salesPolicyNameEn?.trim() || undefined,
      policyType: policyForm.policyType,
      applyType: policyForm.applyType,
      requireLimitFlag: policyForm.requireLimitFlag,
      status: policyForm.status,
    }
    if (editingPolicyId.value) {
      await updateSalesPolicy(editingPolicyId.value, payload)
    } else {
      await createSalesPolicy(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    policyDialogVisible.value = false
    await loadAll()
  } finally {
    saving.value = false
  }
}

async function handleDeletePolicy(row: PrcSalesPolicyVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: row.salesPolicyCode }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteSalesPolicy(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadAll()
}

function openCreateProduct() {
  editingProductId.value = null
  Object.assign(productForm, {
    productCode: '',
    productName: '',
    productNameEn: '',
    allowedSplCodes: '',
    allowedCommodities: '',
    allowedVoyageFlightsJson: '',
    status: 'ONLINE',
  })
  productDialogVisible.value = true
}

function openEditProduct(row: PrcProductVO) {
  editingProductId.value = row.id
  Object.assign(productForm, {
    productCode: row.productCode,
    productName: row.productName,
    productNameEn: row.productNameEn ?? '',
    allowedSplCodes: row.allowedSplCodes ?? '',
    allowedCommodities: row.allowedCommodities ?? '',
    allowedVoyageFlightsJson: row.allowedVoyageFlightsJson ?? '',
    status: row.status,
  })
  productDialogVisible.value = true
}

async function submitProduct() {
  saving.value = true
  try {
    const payload: ProductSavePayload = {
      productCode: productForm.productCode.trim(),
      productName: productForm.productName.trim(),
      productNameEn: productForm.productNameEn?.trim() || undefined,
      allowedSplCodes: productForm.allowedSplCodes?.trim() || undefined,
      allowedCommodities: productForm.allowedCommodities?.trim() || undefined,
      allowedVoyageFlightsJson: productForm.allowedVoyageFlightsJson?.trim() || undefined,
      status: productForm.status,
    }
    if (editingProductId.value) {
      await updateProduct(editingProductId.value, payload)
    } else {
      await createProduct(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    productDialogVisible.value = false
    await loadAll()
  } finally {
    saving.value = false
  }
}

async function handleDeleteProduct(row: PrcProductVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: row.productCode }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteProduct(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadAll()
}

async function runSandbox() {
  const res = await simulateRate({
    origin: calcForm.origin.trim(),
    dest: calcForm.dest.trim(),
    salesPolicyCode: calcForm.salesPolicyCode.trim() || undefined,
    agentSixCode: calcForm.agentSixCode.trim() || undefined,
    productCode: calcForm.productCode.trim() || undefined,
    di: calcForm.di,
    flightDate: calcForm.flightDate,
    grossWeight: calcForm.grossWeight,
    volume: calcForm.volume || undefined,
  })
  calcResult.value = res.data.data
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.tariffTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.tariffDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button type="primary" @click="sandboxVisible = true">
          {{ t('cargo.pricing.rateSandbox') }}
        </el-button>
        <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.pricing.tabTariffs')" name="tariffs">
          <div class="cargo-toolbar">
            <el-form :inline="true" :model="tariffQuery" class="cargo-filter-bar">
              <el-form-item :label="t('cargo.common.origin')">
                <el-input v-model="tariffQuery.origin" clearable style="width: 100px" />
              </el-form-item>
              <el-form-item :label="t('cargo.common.dest')">
                <el-input v-model="tariffQuery.dest" clearable style="width: 100px" />
              </el-form-item>
              <el-form-item :label="t('cargo.common.salesPolicy')">
                <el-input v-model="tariffQuery.salesPolicyCode" clearable style="width: 130px" />
              </el-form-item>
              <el-form-item :label="t('cargo.common.accAgentCode')">
                <el-input v-model="tariffQuery.agentSixCode" clearable style="width: 120px" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" @click="handleSearchTariffs">{{ t('cargo.common.search') }}</el-button>
                <el-button @click="handleResetTariffs">{{ t('cargo.common.reset') }}</el-button>
              </el-form-item>
            </el-form>
            <el-button v-permission="'pricing:tariff:write'" type="primary" @click="openCreateTariff">
              {{ t('cargo.pricing.createTariff') }}
            </el-button>
          </div>

          <el-table :data="tariffs" stripe border>
            <el-table-column :label="t('cargo.pricing.tariffCode')" prop="tariffCode" min-width="150" />
            <el-table-column :label="t('cargo.common.origin')" prop="origin" width="75" />
            <el-table-column :label="t('cargo.common.dest')" prop="dest" width="75" />
            <el-table-column :label="t('cargo.common.salesPolicy')" prop="salesPolicyCode" width="115" />
            <el-table-column :label="t('cargo.common.accAgentCode')" prop="agentSixCode" width="105">
              <template #default="{ row }">{{ row.agentSixCode || '-' }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.di')" prop="di" width="70" />
            <el-table-column :label="t('cargo.pricing.weightBreak')" prop="weightBreakCode" width="95" />
            <el-table-column :label="t('cargo.common.weight')" width="145">
              <template #default="{ row }">{{ row.minWeight }} ~ {{ row.maxWeight ?? '∞' }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.unitPrice')" width="120">
              <template #default="{ row }">{{ row.unitPrice }} {{ row.currencyCode }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.minCharge')" prop="minCharge" width="105" />
            <el-table-column :label="t('cargo.common.startDate')" prop="effectiveDate" width="110" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="90" />
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-permission="'pricing:tariff:write'"
                  link
                  type="primary"
                  @click="openEditTariff(row)"
                >
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button
                  v-permission="'pricing:tariff:write'"
                  link
                  type="danger"
                  @click="handleDeleteTariff(row)"
                >
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="cargo-pagination">
            <el-pagination
              v-model:current-page="tariffQuery.pageNum"
              v-model:page-size="tariffQuery.pageSize"
              :total="tariffTotal"
              :page-sizes="[10, 20, 50, 100]"
              layout="total, sizes, prev, pager, next"
              @current-change="loadTariffs"
              @size-change="handleSearchTariffs"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.tabPolicies')" name="policies">
          <div class="cargo-toolbar cargo-toolbar--end">
            <el-button v-permission="'pricing:tariff:write'" type="primary" @click="openCreatePolicy">
              {{ t('cargo.pricing.createPolicy') }}
            </el-button>
          </div>

          <el-table :data="policies" stripe border>
            <el-table-column :label="t('cargo.pricing.policyCode')" prop="salesPolicyCode" width="150" />
            <el-table-column :label="t('cargo.pricing.policyName')" prop="salesPolicyName" min-width="180" />
            <el-table-column :label="t('cargo.pricing.policyType')" prop="policyType" width="120" />
            <el-table-column :label="t('cargo.common.awbType')" prop="applyType" width="100" />
            <el-table-column :label="t('cargo.pricing.requireLimitFlag')" width="110">
              <template #default="{ row }">
                {{ row.requireLimitFlag === 1 ? t('cargo.pricing.yes') : t('cargo.pricing.no') }}
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-permission="'pricing:tariff:write'"
                  link
                  type="primary"
                  @click="openEditPolicy(row)"
                >
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button
                  v-permission="'pricing:tariff:write'"
                  link
                  type="danger"
                  @click="handleDeletePolicy(row)"
                >
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.tabProducts')" name="products">
          <div class="cargo-toolbar cargo-toolbar--end">
            <el-button v-permission="'pricing:tariff:write'" type="primary" @click="openCreateProduct">
              {{ t('cargo.pricing.createProduct') }}
            </el-button>
          </div>

          <el-table :data="products" stripe border>
            <el-table-column :label="t('cargo.common.productCode')" prop="productCode" width="130" />
            <el-table-column :label="t('cargo.pricing.productName')" prop="productName" min-width="160" />
            <el-table-column :label="t('cargo.pricing.allowedSplCodes')" prop="allowedSplCodes" min-width="140">
              <template #default="{ row }">{{ row.allowedSplCodes || '*' }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.allowedCommodities')" prop="allowedCommodities" min-width="140">
              <template #default="{ row }">{{ row.allowedCommodities || '*' }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-permission="'pricing:tariff:write'"
                  link
                  type="primary"
                  @click="openEditProduct(row)"
                >
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button
                  v-permission="'pricing:tariff:write'"
                  link
                  type="danger"
                  @click="handleDeleteProduct(row)"
                >
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 阶梯运价弹窗 -->
    <el-dialog
      v-model="tariffDialogVisible"
      :title="editingTariffId ? t('cargo.pricing.editTariff') : t('cargo.pricing.createTariff')"
      width="680px"
    >
      <el-form :model="tariffForm" label-width="120px" class="cargo-dialog-grid">
        <el-form-item :label="t('cargo.pricing.tariffCode')">
          <el-input v-model="tariffForm.tariffCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.salesPolicy')">
          <el-input v-model="tariffForm.salesPolicyCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.origin')">
          <el-input v-model="tariffForm.origin" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.dest')">
          <el-input v-model="tariffForm.dest" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.accAgentCode')">
          <el-input v-model="tariffForm.agentSixCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.productCode')">
          <el-input v-model="tariffForm.productCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.di')">
          <el-select v-model="tariffForm.di" style="width: 100%">
            <el-option :label="t('cargo.common.international')" value="I" />
            <el-option :label="t('cargo.common.domestic')" value="D" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.weightBreak')">
          <el-select v-model="tariffForm.weightBreakCode" style="width: 100%">
            <el-option v-for="code in weightBreakOptions" :key="code" :label="code" :value="code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.minWeight')">
          <el-input v-model="tariffForm.minWeight" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.maxWeight')">
          <el-input v-model="tariffForm.maxWeight" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.unitPrice')">
          <el-input v-model="tariffForm.unitPrice" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.minCharge')">
          <el-input v-model="tariffForm.minCharge" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.currencyCode')">
          <el-input v-model="tariffForm.currencyCode" maxlength="8" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.status')">
          <el-select v-model="tariffForm.status" style="width: 100%">
            <el-option label="NORMAL" value="NORMAL" />
            <el-option label="DISABLED" value="DISABLED" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker
            v-model="tariffForm.effectiveDate"
            type="date"
            :value-format="CARGO_DATE_FORMAT"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('cargo.common.endDate')">
          <el-date-picker
            v-model="tariffForm.expireDate"
            type="date"
            :value-format="CARGO_DATE_FORMAT"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="tariffDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitTariff">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 销售政策弹窗 -->
    <el-dialog
      v-model="policyDialogVisible"
      :title="editingPolicyId ? t('cargo.pricing.editPolicy') : t('cargo.pricing.createPolicy')"
      width="540px"
    >
      <el-form :model="policyForm" label-width="130px">
        <el-form-item :label="t('cargo.pricing.policyCode')">
          <el-input v-model="policyForm.salesPolicyCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.policyName')">
          <el-input v-model="policyForm.salesPolicyName" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.policyNameEn')">
          <el-input v-model="policyForm.salesPolicyNameEn" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.policyType')">
          <el-select v-model="policyForm.policyType" style="width: 100%">
            <el-option label="Standard" value="Standard" />
            <el-option label="Contract" value="Contract" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.common.awbType')">
          <el-select v-model="policyForm.applyType" style="width: 100%">
            <el-option label="112" value="112" />
            <el-option label="SPA" value="SPA" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.requireLimitFlag')">
          <el-switch v-model="policyForm.requireLimitFlag" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.status')">
          <el-select v-model="policyForm.status" style="width: 100%">
            <el-option label="NORMAL" value="NORMAL" />
            <el-option label="DISABLED" value="DISABLED" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="policyDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitPolicy">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 货运产品弹窗 -->
    <el-dialog
      v-model="productDialogVisible"
      :title="editingProductId ? t('cargo.pricing.editProduct') : t('cargo.pricing.createProduct')"
      width="560px"
    >
      <el-form :model="productForm" label-width="145px">
        <el-form-item :label="t('cargo.common.productCode')">
          <el-input v-model="productForm.productCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.productName')">
          <el-input v-model="productForm.productName" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.productNameEn')">
          <el-input v-model="productForm.productNameEn" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.allowedSplCodes')">
          <el-input v-model="productForm.allowedSplCodes" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.allowedCommodities')">
          <el-input v-model="productForm.allowedCommodities" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.allowedVoyageFlights')">
          <el-input v-model="productForm.allowedVoyageFlightsJson" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.status')">
          <el-select v-model="productForm.status" style="width: 100%">
            <el-option label="ONLINE" value="ONLINE" />
            <el-option label="OFFLINE" value="OFFLINE" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="productDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitProduct">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 试算沙箱抽屉 -->
    <el-drawer v-model="sandboxVisible" :title="t('cargo.pricing.rateSandbox')" size="480px">
      <el-form :model="calcForm" label-width="115px">
        <el-form-item :label="t('cargo.common.origin')">
          <el-input v-model="calcForm.origin" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.dest')">
          <el-input v-model="calcForm.dest" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.di')">
          <el-select v-model="calcForm.di" style="width: 100%">
            <el-option :label="t('cargo.common.international')" value="I" />
            <el-option :label="t('cargo.common.domestic')" value="D" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.common.salesPolicy')">
          <el-input v-model="calcForm.salesPolicyCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.accAgentCode')">
          <el-input v-model="calcForm.agentSixCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.productCode')">
          <el-input v-model="calcForm.productCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker
            v-model="calcForm.flightDate"
            type="date"
            :value-format="CARGO_DATE_FORMAT"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('cargo.common.weight')">
          <el-input v-model="calcForm.grossWeight" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.volume')">
          <el-input v-model="calcForm.volume" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="runSandbox">{{ t('cargo.pricing.runCalc') }}</el-button>
        </el-form-item>
      </el-form>

      <el-descriptions v-if="calcResult" :title="t('cargo.pricing.calcResult')" :column="1" border>
        <el-descriptions-item :label="t('cargo.common.salesPolicy')">
          {{ calcResult.salesPolicyCode || '-' }} ({{ calcResult.tariffCode || '-' }})
        </el-descriptions-item>
        <el-descriptions-item :label="t('cargo.pricing.weightBreak')">
          {{ calcResult.weightBreakCode || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('cargo.pricing.billableWeight')">
          {{ calcResult.billableWeight }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('cargo.pricing.unitPrice')">
          {{ calcResult.unitPrice }} {{ calcResult.currencyCode }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('cargo.pricing.totalCharge')">
          {{ calcResult.totalCharge }} {{ calcResult.currencyCode }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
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
.cargo-toolbar {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.cargo-toolbar--end {
  justify-content: flex-end;
}
.cargo-filter-bar {
  margin-bottom: 0;
}
.cargo-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.cargo-dialog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
}
</style>
