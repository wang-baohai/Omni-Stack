<script setup lang="ts">
/** 运价基础配置页：多态分组、重量等级与密度比、ULD 基重与变更历史、航线/代理下限、区域精度、30 天三跳汇率与流水号。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  convertFxRate,
  createAgentMinCharge,
  createAreaPrecision,
  createFxRate,
  createLineMinWeight,
  createPricingGroup,
  createUldBaseWeight,
  createWeightLevel,
  deleteAgentMinCharge,
  deleteAreaPrecision,
  deleteFxRate,
  deleteLineMinWeight,
  deletePricingGroup,
  deleteUldBaseWeight,
  deleteWeightLevel,
  listSerialConfigs,
  listUldBaseWeightLogs,
  nextSerialNumber,
  pageAgentMinCharges,
  pageAreaPrecisions,
  pageFxRates,
  pageLineMinWeights,
  pagePricingGroups,
  pageUldBaseWeights,
  pageWeightLevels,
  updateAgentMinCharge,
  updateAreaPrecision,
  updateFxRate,
  updateLineMinWeight,
  updatePricingGroup,
  updateUldBaseWeight,
  updateWeightLevel,
  type AgentMinChargeSavePayload,
  type AgentMinChargeVO,
  type AreaPrecisionSavePayload,
  type AreaPrecisionVO,
  type FxConvertResultVO,
  type FxRateSavePayload,
  type FxRateVO,
  type GroupDetailVO,
  type GroupSavePayload,
  type LineMinWeightSavePayload,
  type LineMinWeightVO,
  type SerialConfigVO,
  type UldBaseWeightLogVO,
  type UldBaseWeightSavePayload,
  type UldBaseWeightVO,
  type WeightLevelDetailVO,
  type WeightLevelSavePayload,
} from '@/api/pricing-master-data'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const activeTab = ref('groups')
const loading = ref(false)
const saving = ref(false)

const groupTypes = ['AIRPORT', 'CARGO', 'AGENT', 'FLIGHT', 'ULD', 'COUNTRY', 'REGION']
const sceneTypes = ['PRICE', 'CHARGE', 'EXTRA', 'HANDLE']
const roundingModes = ['HALF_UP', 'UP', 'DOWN', 'HALF_EVEN']

// 1. 多态分组
const groups = ref<GroupDetailVO[]>([])
const groupTotal = ref(0)
const groupQuery = reactive({ pageNum: 1, pageSize: 20, groupType: '', keyword: '' })
const groupDialogVisible = ref(false)
const editingGroupId = ref<number | null>(null)
const editingGroupLocked = ref(false)
const groupForm = reactive<GroupSavePayload>({
  groupType: 'AIRPORT',
  groupCode: '',
  groupName: '',
  matchMode: 'INCLUDE',
  status: 'ACTIVE',
  remark: '',
  members: [],
})
const memberDrawerVisible = ref(false)
const inspectingGroup = ref<GroupDetailVO | null>(null)

// 2. 重量等级与密度比
const weightLevels = ref<WeightLevelDetailVO[]>([])
const weightLevelTotal = ref(0)
const wlDialogVisible = ref(false)
const editingWlId = ref<number | null>(null)
const wlForm = reactive<WeightLevelSavePayload>({
  levelCode: '',
  levelName: '',
  levelType: 'WEIGHT',
  hasMinCharge: 1,
  di: 'I',
  status: 'ACTIVE',
  remark: '',
  items: [],
  scales: [],
})

// 3. ULD 基重与变更历史
const uldWeights = ref<UldBaseWeightVO[]>([])
const uldTotal = ref(0)
const uldDialogVisible = ref(false)
const editingUldId = ref<number | null>(null)
const uldForm = reactive<UldBaseWeightSavePayload>({
  uldType: 'PMC',
  actype: 'ALL',
  di: 'I',
  pivotWeight: '2800.000',
  maxWeight: '5035.000',
  volumeCbm: '11.500',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: '',
  status: 'ACTIVE',
  remark: '',
  changeReason: '',
})
const uldLogsDrawerVisible = ref(false)
const uldLogs = ref<UldBaseWeightLogVO[]>([])

// 4. 航线最低重 & 代理最低运费
const lineMinWeights = ref<LineMinWeightVO[]>([])
const agentMinCharges = ref<AgentMinChargeVO[]>([])
const lineDialogVisible = ref(false)
const editingLineId = ref<number | null>(null)
const lineForm = reactive<LineMinWeightSavePayload>({
  origin: 'PVG',
  dest: 'LAX',
  di: 'I',
  productCode: 'ALL',
  minChargeableWeight: '45.000',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: '',
  status: 'ACTIVE',
  remark: '',
})
const agentMinDialogVisible = ref(false)
const editingAgentMinId = ref<number | null>(null)
const agentMinForm = reactive<AgentMinChargeSavePayload>({
  agentSixCode: 'AGT001',
  origin: 'PVG',
  dest: 'LAX',
  di: 'I',
  currencyCode: 'CNY',
  minChargeAmount: '420.0000',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: '',
  status: 'ACTIVE',
  remark: '',
})

// 5. 区域计费精度
const areaPrecisions = ref<AreaPrecisionVO[]>([])
const precisionDialogVisible = ref(false)
const editingPrecisionId = ref<number | null>(null)
const precisionForm = reactive<AreaPrecisionSavePayload>({
  areaCode: 'CN',
  currencyCode: 'CNY',
  sceneType: 'CHARGE',
  decimalScale: 2,
  roundingMode: 'HALF_UP',
  status: 'ACTIVE',
  remark: '',
})

// 6. 30天三跳汇率 & 流水号
const fxRates = ref<FxRateVO[]>([])
const fxDialogVisible = ref(false)
const editingFxId = ref<number | null>(null)
const fxForm = reactive<FxRateSavePayload>({
  fromCurrency: 'USD',
  toCurrency: 'CNY',
  rateDate: new Date().toISOString().slice(0, 10),
  exchangeRate: '7.250000',
  sourceType: 'MANUAL',
  status: 'ACTIVE',
  remark: '',
})
const fxConvertForm = reactive({
  fromCurrency: 'USD',
  toCurrency: 'EUR',
  amount: '100.0000',
  asOfDate: new Date().toISOString().slice(0, 10),
})
const fxConvertResult = ref<FxConvertResultVO | null>(null)
const serialConfigs = ref<SerialConfigVO[]>([])

async function loadGroups() {
  const res = await pagePricingGroups({
    pageNum: groupQuery.pageNum,
    pageSize: groupQuery.pageSize,
    groupType: groupQuery.groupType || undefined,
    keyword: groupQuery.keyword.trim() || undefined,
  })
  groups.value = res.data.data.records
  groupTotal.value = res.data.data.total
}

async function loadWeightLevels() {
  const res = await pageWeightLevels({ pageNum: 1, pageSize: 50 })
  weightLevels.value = res.data.data.records
  weightLevelTotal.value = res.data.data.total
}

async function loadUlds() {
  const res = await pageUldBaseWeights({ pageNum: 1, pageSize: 50 })
  uldWeights.value = res.data.data.records
  uldTotal.value = res.data.data.total
}

async function loadLimits() {
  const [lm, am] = await Promise.all([
    pageLineMinWeights({ pageNum: 1, pageSize: 50 }),
    pageAgentMinCharges({ pageNum: 1, pageSize: 50 }),
  ])
  lineMinWeights.value = lm.data.data.records
  agentMinCharges.value = am.data.data.records
}

async function loadPrecisions() {
  const res = await pageAreaPrecisions({ pageNum: 1, pageSize: 50 })
  areaPrecisions.value = res.data.data.records
}

async function loadFxAndSerial() {
  const [fx, sc] = await Promise.all([
    pageFxRates({ pageNum: 1, pageSize: 50 }),
    listSerialConfigs(),
  ])
  fxRates.value = fx.data.data.records
  serialConfigs.value = sc.data.data
}

async function loadAll() {
  loading.value = true
  try {
    await Promise.all([
      loadGroups(),
      loadWeightLevels(),
      loadUlds(),
      loadLimits(),
      loadPrecisions(),
      loadFxAndSerial(),
    ])
  } finally {
    loading.value = false
  }
}

// 分组操作
function openCreateGroup() {
  editingGroupId.value = null
  editingGroupLocked.value = false
  Object.assign(groupForm, {
    groupType: 'AIRPORT',
    groupCode: '',
    groupName: '',
    matchMode: 'INCLUDE',
    status: 'ACTIVE',
    remark: '',
    members: [{ memberCode: '', memberName: '', memberMode: 'INCLUDE', sortOrder: 1 }],
  })
  groupDialogVisible.value = true
}

function openEditGroup(row: GroupDetailVO) {
  editingGroupId.value = row.id
  editingGroupLocked.value = row.refCount > 0
  Object.assign(groupForm, {
    groupType: row.groupType,
    groupCode: row.groupCode,
    groupName: row.groupName,
    matchMode: row.matchMode,
    status: row.status,
    remark: row.remark ?? '',
    members: (row.members ?? []).map((m, i) => ({
      memberCode: m.memberCode,
      memberName: m.memberName ?? '',
      memberMode: m.memberMode || 'INCLUDE',
      sortOrder: m.sortOrder ?? i + 1,
    })),
  })
  groupDialogVisible.value = true
}

function addGroupMemberRow() {
  groupForm.members.push({
    memberCode: '',
    memberName: '',
    memberMode: 'INCLUDE',
    sortOrder: groupForm.members.length + 1,
  })
}

function removeGroupMemberRow(index: number) {
  groupForm.members.splice(index, 1)
}

async function submitGroup() {
  saving.value = true
  try {
    const payload: GroupSavePayload = {
      groupType: groupForm.groupType,
      groupCode: groupForm.groupCode.trim().toUpperCase(),
      groupName: groupForm.groupName.trim(),
      matchMode: groupForm.matchMode,
      status: groupForm.status,
      remark: groupForm.remark?.trim() || undefined,
      members: groupForm.members
        .filter((m) => m.memberCode.trim())
        .map((m, idx) => ({
          memberCode: m.memberCode.trim().toUpperCase(),
          memberName: m.memberName?.trim() || undefined,
          memberMode: m.memberMode || 'INCLUDE',
          sortOrder: idx + 1,
        })),
    }
    if (editingGroupId.value) {
      await updatePricingGroup(editingGroupId.value, payload)
    } else {
      await createPricingGroup(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    groupDialogVisible.value = false
    await loadGroups()
  } finally {
    saving.value = false
  }
}

async function handleDeleteGroup(row: GroupDetailVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: row.groupCode }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deletePricingGroup(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadGroups()
}

function openMemberDrilldown(row: GroupDetailVO) {
  inspectingGroup.value = row
  memberDrawerVisible.value = true
}

// 重量等级与密度比操作
function openCreateWeightLevel() {
  editingWlId.value = null
  Object.assign(wlForm, {
    levelCode: '',
    levelName: '',
    levelType: 'WEIGHT',
    hasMinCharge: 1,
    di: 'I',
    status: 'ACTIVE',
    remark: '',
    items: [
      { breakCode: 'N', minWeight: '0.001', maxWeight: '44.999', sortOrder: 1 },
      { breakCode: 'Q45', minWeight: '45.000', maxWeight: '', sortOrder: 2 },
    ],
    scales: [{ scaleCode: '1:167', minDensity: '0.0000', maxDensity: '166.9999', sortOrder: 1 }],
  })
  wlDialogVisible.value = true
}

function openEditWeightLevel(row: WeightLevelDetailVO) {
  editingWlId.value = row.id
  Object.assign(wlForm, {
    levelCode: row.levelCode,
    levelName: row.levelName,
    levelType: row.levelType,
    hasMinCharge: row.hasMinCharge,
    di: row.di,
    status: row.status,
    remark: row.remark ?? '',
    items: (row.items ?? []).map((i, idx) => ({
      breakCode: i.breakCode,
      minWeight: String(i.minWeight),
      maxWeight: i.maxWeight ? String(i.maxWeight) : '',
      sortOrder: i.sortOrder ?? idx + 1,
    })),
    scales: (row.scales ?? []).map((s, idx) => ({
      scaleCode: s.scaleCode,
      minDensity: String(s.minDensity),
      maxDensity: s.maxDensity ? String(s.maxDensity) : '',
      sortOrder: s.sortOrder ?? idx + 1,
    })),
  })
  wlDialogVisible.value = true
}

async function submitWeightLevel() {
  saving.value = true
  try {
    const payload: WeightLevelSavePayload = {
      levelCode: wlForm.levelCode.trim().toUpperCase(),
      levelName: wlForm.levelName.trim(),
      levelType: wlForm.levelType,
      hasMinCharge: wlForm.hasMinCharge,
      di: wlForm.di,
      status: wlForm.status,
      remark: wlForm.remark?.trim() || undefined,
      items: wlForm.levelType === 'WEIGHT'
        ? (wlForm.items ?? []).filter((i) => i.breakCode.trim()).map((i, idx) => ({
          breakCode: i.breakCode.trim().toUpperCase(),
          minWeight: i.minWeight.trim(),
          maxWeight: i.maxWeight?.trim() || undefined,
          sortOrder: idx + 1,
        }))
        : [],
      scales: wlForm.levelType === 'DENSITY'
        ? (wlForm.scales ?? []).filter((s) => s.scaleCode.trim()).map((s, idx) => ({
          scaleCode: s.scaleCode.trim(),
          minDensity: s.minDensity.trim(),
          maxDensity: s.maxDensity?.trim() || undefined,
          sortOrder: idx + 1,
        }))
        : [],
    }
    if (editingWlId.value) {
      await updateWeightLevel(editingWlId.value, payload)
    } else {
      await createWeightLevel(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    wlDialogVisible.value = false
    await loadWeightLevels()
  } finally {
    saving.value = false
  }
}

async function handleDeleteWeightLevel(row: WeightLevelDetailVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: row.levelCode }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteWeightLevel(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadWeightLevels()
}

// ULD 基重操作
function openCreateUld() {
  editingUldId.value = null
  Object.assign(uldForm, {
    uldType: 'PMC',
    actype: 'ALL',
    di: 'I',
    pivotWeight: '2800.000',
    maxWeight: '5035.000',
    volumeCbm: '11.500',
    effectiveDate: new Date().toISOString().slice(0, 10),
    expireDate: '',
    status: 'ACTIVE',
    remark: '',
    changeReason: '',
  })
  uldDialogVisible.value = true
}

function openEditUld(row: UldBaseWeightVO) {
  editingUldId.value = row.id
  Object.assign(uldForm, {
    uldType: row.uldType,
    actype: row.actype,
    di: row.di,
    pivotWeight: row.pivotWeight,
    maxWeight: row.maxWeight,
    volumeCbm: row.volumeCbm,
    effectiveDate: row.effectiveDate,
    expireDate: row.expireDate ?? '',
    status: row.status,
    remark: row.remark ?? '',
    changeReason: '',
  })
  uldDialogVisible.value = true
}

async function submitUld() {
  saving.value = true
  try {
    const payload: UldBaseWeightSavePayload = {
      uldType: uldForm.uldType.trim().toUpperCase(),
      actype: uldForm.actype.trim().toUpperCase() || 'ALL',
      di: uldForm.di,
      pivotWeight: uldForm.pivotWeight.trim(),
      maxWeight: uldForm.maxWeight.trim(),
      volumeCbm: uldForm.volumeCbm?.trim() || '0.000',
      effectiveDate: uldForm.effectiveDate,
      expireDate: uldForm.expireDate || undefined,
      status: uldForm.status,
      remark: uldForm.remark?.trim() || undefined,
      changeReason: uldForm.changeReason?.trim() || undefined,
    }
    if (editingUldId.value) {
      await updateUldBaseWeight(editingUldId.value, payload)
    } else {
      await createUldBaseWeight(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    uldDialogVisible.value = false
    await loadUlds()
  } finally {
    saving.value = false
  }
}

async function handleDeleteUld(row: UldBaseWeightVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: `${row.uldType}/${row.actype}` }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteUldBaseWeight(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadUlds()
}

async function openUldLogs(row: UldBaseWeightVO) {
  const res = await listUldBaseWeightLogs(row.id)
  uldLogs.value = res.data.data
  uldLogsDrawerVisible.value = true
}

// 航线最低重 & 代理最低费
function openCreateLineMin() {
  editingLineId.value = null
  Object.assign(lineForm, {
    origin: 'PVG',
    dest: 'LAX',
    di: 'I',
    productCode: 'ALL',
    minChargeableWeight: '45.000',
    effectiveDate: new Date().toISOString().slice(0, 10),
    expireDate: '',
    status: 'ACTIVE',
    remark: '',
  })
  lineDialogVisible.value = true
}

function openEditLineMin(row: LineMinWeightVO) {
  editingLineId.value = row.id
  Object.assign(lineForm, {
    origin: row.origin,
    dest: row.dest,
    di: row.di,
    productCode: row.productCode,
    minChargeableWeight: String(row.minChargeableWeight),
    effectiveDate: row.effectiveDate,
    expireDate: row.expireDate ?? '',
    status: row.status,
    remark: row.remark ?? '',
  })
  lineDialogVisible.value = true
}

async function submitLineMin() {
  saving.value = true
  try {
    const payload: LineMinWeightSavePayload = {
      ...lineForm,
      origin: lineForm.origin.trim().toUpperCase(),
      dest: lineForm.dest.trim().toUpperCase(),
      productCode: lineForm.productCode.trim().toUpperCase() || 'ALL',
      expireDate: lineForm.expireDate || undefined,
      remark: lineForm.remark?.trim() || undefined,
    }
    if (editingLineId.value) {
      await updateLineMinWeight(editingLineId.value, payload)
    } else {
      await createLineMinWeight(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    lineDialogVisible.value = false
    await loadLimits()
  } finally {
    saving.value = false
  }
}

async function handleDeleteLineMin(row: LineMinWeightVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: `${row.origin}-${row.dest}` }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteLineMinWeight(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadLimits()
}

function openCreateAgentMin() {
  editingAgentMinId.value = null
  Object.assign(agentMinForm, {
    agentSixCode: 'AGT001',
    origin: 'PVG',
    dest: 'LAX',
    di: 'I',
    currencyCode: 'CNY',
    minChargeAmount: '420.0000',
    effectiveDate: new Date().toISOString().slice(0, 10),
    expireDate: '',
    status: 'ACTIVE',
    remark: '',
  })
  agentMinDialogVisible.value = true
}

function openEditAgentMin(row: AgentMinChargeVO) {
  editingAgentMinId.value = row.id
  Object.assign(agentMinForm, {
    agentSixCode: row.agentSixCode,
    origin: row.origin,
    dest: row.dest,
    di: row.di,
    currencyCode: row.currencyCode,
    minChargeAmount: String(row.minChargeAmount),
    effectiveDate: row.effectiveDate,
    expireDate: row.expireDate ?? '',
    status: row.status,
    remark: row.remark ?? '',
  })
  agentMinDialogVisible.value = true
}

async function submitAgentMin() {
  saving.value = true
  try {
    const payload: AgentMinChargeSavePayload = {
      ...agentMinForm,
      agentSixCode: agentMinForm.agentSixCode.trim().toUpperCase(),
      origin: agentMinForm.origin.trim().toUpperCase() || 'ALL',
      dest: agentMinForm.dest.trim().toUpperCase() || 'ALL',
      currencyCode: agentMinForm.currencyCode.trim().toUpperCase() || 'CNY',
      expireDate: agentMinForm.expireDate || undefined,
      remark: agentMinForm.remark?.trim() || undefined,
    }
    if (editingAgentMinId.value) {
      await updateAgentMinCharge(editingAgentMinId.value, payload)
    } else {
      await createAgentMinCharge(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    agentMinDialogVisible.value = false
    await loadLimits()
  } finally {
    saving.value = false
  }
}

async function handleDeleteAgentMin(row: AgentMinChargeVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: `${row.agentSixCode}/${row.origin}-${row.dest}` }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteAgentMinCharge(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadLimits()
}

// 区域精度
function openCreatePrecision() {
  editingPrecisionId.value = null
  Object.assign(precisionForm, {
    areaCode: 'CN',
    currencyCode: 'CNY',
    sceneType: 'CHARGE',
    decimalScale: 2,
    roundingMode: 'HALF_UP',
    status: 'ACTIVE',
    remark: '',
  })
  precisionDialogVisible.value = true
}

function openEditPrecision(row: AreaPrecisionVO) {
  editingPrecisionId.value = row.id
  Object.assign(precisionForm, {
    areaCode: row.areaCode,
    currencyCode: row.currencyCode,
    sceneType: row.sceneType,
    decimalScale: row.decimalScale,
    roundingMode: row.roundingMode,
    status: row.status,
    remark: row.remark ?? '',
  })
  precisionDialogVisible.value = true
}

async function submitPrecision() {
  saving.value = true
  try {
    const payload: AreaPrecisionSavePayload = {
      ...precisionForm,
      areaCode: precisionForm.areaCode.trim().toUpperCase(),
      currencyCode: precisionForm.currencyCode.trim().toUpperCase(),
      remark: precisionForm.remark?.trim() || undefined,
    }
    if (editingPrecisionId.value) {
      await updateAreaPrecision(editingPrecisionId.value, payload)
    } else {
      await createAreaPrecision(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    precisionDialogVisible.value = false
    await loadPrecisions()
  } finally {
    saving.value = false
  }
}

async function handleDeletePrecision(row: AreaPrecisionVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: `${row.areaCode}/${row.currencyCode}/${row.sceneType}` }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteAreaPrecision(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadPrecisions()
}

// 汇率与流水号
function openCreateFx() {
  editingFxId.value = null
  Object.assign(fxForm, {
    fromCurrency: 'USD',
    toCurrency: 'CNY',
    rateDate: new Date().toISOString().slice(0, 10),
    exchangeRate: '7.250000',
    sourceType: 'MANUAL',
    status: 'ACTIVE',
    remark: '',
  })
  fxDialogVisible.value = true
}

function openEditFx(row: FxRateVO) {
  editingFxId.value = row.id
  Object.assign(fxForm, {
    fromCurrency: row.fromCurrency,
    toCurrency: row.toCurrency,
    rateDate: row.rateDate,
    exchangeRate: String(row.exchangeRate),
    sourceType: row.sourceType,
    status: row.status,
    remark: row.remark ?? '',
  })
  fxDialogVisible.value = true
}

async function submitFx() {
  saving.value = true
  try {
    const payload: FxRateSavePayload = {
      ...fxForm,
      fromCurrency: fxForm.fromCurrency.trim().toUpperCase(),
      toCurrency: fxForm.toCurrency.trim().toUpperCase(),
      remark: fxForm.remark?.trim() || undefined,
    }
    if (editingFxId.value) {
      await updateFxRate(editingFxId.value, payload)
    } else {
      await createFxRate(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    fxDialogVisible.value = false
    await loadFxAndSerial()
  } finally {
    saving.value = false
  }
}

async function handleDeleteFx(row: FxRateVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: `${row.fromCurrency}->${row.toCurrency}` }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteFxRate(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadFxAndSerial()
}

async function runFxConvert() {
  const res = await convertFxRate({
    fromCurrency: fxConvertForm.fromCurrency.trim().toUpperCase(),
    toCurrency: fxConvertForm.toCurrency.trim().toUpperCase(),
    amount: fxConvertForm.amount.trim(),
    asOfDate: fxConvertForm.asOfDate,
  })
  fxConvertResult.value = res.data.data
}

async function handleNextSerial(row: SerialConfigVO) {
  const res = await nextSerialNumber(row.bizType)
  ElMessage.success(t('cargo.pricing.generatedSerial', { serial: res.data.data }))
  await loadFxAndSerial()
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.masterTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.masterDesc') }}</p>
      </div>
      <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <!-- 1. 多态分组 -->
        <el-tab-pane :label="t('cargo.pricing.tabGroups')" name="groups">
          <div class="cargo-toolbar">
            <el-form :inline="true" :model="groupQuery" class="cargo-filter-bar">
              <el-form-item :label="t('cargo.pricing.groupType')">
                <el-select v-model="groupQuery.groupType" clearable style="width: 135px">
                  <el-option v-for="gt in groupTypes" :key="gt" :label="gt" :value="gt" />
                </el-select>
              </el-form-item>
              <el-form-item :label="t('cargo.pricing.groupCode')">
                <el-input v-model="groupQuery.keyword" clearable style="width: 150px" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" @click="loadGroups">{{ t('cargo.common.search') }}</el-button>
              </el-form-item>
            </el-form>
            <el-button v-permission="'pricing:master:write'" type="primary" @click="openCreateGroup">
              {{ t('cargo.pricing.createGroup') }}
            </el-button>
          </div>

          <el-table :data="groups" stripe border>
            <el-table-column :label="t('cargo.pricing.groupType')" prop="groupType" width="110" />
            <el-table-column :label="t('cargo.pricing.groupCode')" prop="groupCode" width="160" />
            <el-table-column :label="t('cargo.pricing.groupName')" prop="groupName" min-width="180" />
            <el-table-column :label="t('cargo.pricing.matchMode')" width="110">
              <template #default="{ row }">
                <el-tag :type="row.matchMode === 'EXCLUDE' ? 'danger' : 'success'" size="small">
                  {{ row.matchMode }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.memberCount')" width="95">
              <template #default="{ row }">
                <el-button link type="primary" @click="openMemberDrilldown(row)">
                  {{ row.members?.length ?? 0 }}
                </el-button>
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.refCount')" prop="refCount" width="85" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
            <el-table-column :label="t('cargo.common.actions')" width="190" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openMemberDrilldown(row)">
                  {{ t('cargo.pricing.viewMembers') }}
                </el-button>
                <el-button v-permission="'pricing:master:write'" link type="primary" @click="openEditGroup(row)">
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button
                  v-permission="'pricing:master:write'"
                  link
                  type="danger"
                  :disabled="row.refCount > 0"
                  @click="handleDeleteGroup(row)"
                >
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- 2. 重量等级与密度比 -->
        <el-tab-pane :label="t('cargo.pricing.tabWeightLevels')" name="weightLevels">
          <div class="cargo-toolbar cargo-toolbar--end">
            <el-button v-permission="'pricing:master:write'" type="primary" @click="openCreateWeightLevel">
              {{ t('cargo.pricing.createWeightLevel') }}
            </el-button>
          </div>
          <el-table :data="weightLevels" stripe border>
            <el-table-column :label="t('cargo.pricing.levelCode')" prop="levelCode" width="150" />
            <el-table-column :label="t('cargo.pricing.levelName')" prop="levelName" min-width="180" />
            <el-table-column :label="t('cargo.pricing.levelType')" prop="levelType" width="110" />
            <el-table-column :label="t('cargo.common.di')" prop="di" width="80" />
            <el-table-column :label="t('cargo.pricing.hasMinCharge')" width="115">
              <template #default="{ row }">
                {{ row.hasMinCharge === 1 ? t('cargo.pricing.yes') : t('cargo.pricing.no') }}
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.breakpoints')" min-width="240">
              <template #default="{ row }">
                <span v-if="row.levelType === 'WEIGHT'">
                  {{ (row.items ?? []).map((i: { breakCode: string }) => i.breakCode).join(' / ') }}
                </span>
                <span v-else>
                  {{ (row.scales ?? []).map((s: { scaleCode: string }) => s.scaleCode).join(' / ') }}
                </span>
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'pricing:master:write'" link type="primary" @click="openEditWeightLevel(row)">
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button v-permission="'pricing:master:write'" link type="danger" @click="handleDeleteWeightLevel(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- 3. ULD 基重与变更历史 -->
        <el-tab-pane :label="t('cargo.pricing.tabUldWeights')" name="uld">
          <div class="cargo-toolbar cargo-toolbar--end">
            <el-button v-permission="'pricing:master:write'" type="primary" @click="openCreateUld">
              {{ t('cargo.pricing.createUldWeight') }}
            </el-button>
          </div>
          <el-table :data="uldWeights" stripe border>
            <el-table-column :label="t('cargo.pricing.uldType')" prop="uldType" width="100" />
            <el-table-column :label="t('cargo.common.actype')" prop="actype" width="95" />
            <el-table-column :label="t('cargo.common.di')" prop="di" width="75" />
            <el-table-column :label="t('cargo.pricing.pivotWeight')" prop="pivotWeight" width="125" />
            <el-table-column :label="t('cargo.pricing.maxUldWeight')" prop="maxWeight" width="125" />
            <el-table-column :label="t('cargo.pricing.volumeCbm')" prop="volumeCbm" width="125" />
            <el-table-column :label="t('cargo.common.startDate')" prop="effectiveDate" width="115" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
            <el-table-column :label="t('cargo.common.actions')" width="195" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openUldLogs(row)">
                  {{ t('cargo.pricing.changeHistory') }}
                </el-button>
                <el-button v-permission="'pricing:master:write'" link type="primary" @click="openEditUld(row)">
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button v-permission="'pricing:master:write'" link type="danger" @click="handleDeleteUld(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- 4. 航线最低重与代理最低费 -->
        <el-tab-pane :label="t('cargo.pricing.tabMinLimits')" name="limits">
          <div class="cargo-split-section">
            <div class="cargo-toolbar">
              <h3 class="cargo-sub-title">{{ t('cargo.pricing.lineMinWeights') }}</h3>
              <el-button v-permission="'pricing:master:write'" type="primary" size="small" @click="openCreateLineMin">
                {{ t('cargo.pricing.createLineMin') }}
              </el-button>
            </div>
            <el-table :data="lineMinWeights" stripe border>
              <el-table-column :label="t('cargo.common.origin')" prop="origin" width="100" />
              <el-table-column :label="t('cargo.common.dest')" prop="dest" width="100" />
              <el-table-column :label="t('cargo.common.di')" prop="di" width="80" />
              <el-table-column :label="t('cargo.common.productCode')" prop="productCode" width="110" />
              <el-table-column :label="t('cargo.pricing.minChargeableWeight')" prop="minChargeableWeight" width="150" />
              <el-table-column :label="t('cargo.common.startDate')" prop="effectiveDate" width="120" />
              <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
              <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
                <template #default="{ row }">
                  <el-button v-permission="'pricing:master:write'" link type="primary" @click="openEditLineMin(row)">
                    {{ t('cargo.common.edit') }}
                  </el-button>
                  <el-button v-permission="'pricing:master:write'" link type="danger" @click="handleDeleteLineMin(row)">
                    {{ t('cargo.common.delete') }}
                  </el-button>
                </template>
              </el-table-column>
            </el-table>

            <div class="cargo-toolbar" style="margin-top: 20px">
              <h3 class="cargo-sub-title">{{ t('cargo.pricing.agentMinCharges') }}</h3>
              <el-button v-permission="'pricing:master:write'" type="primary" size="small" @click="openCreateAgentMin">
                {{ t('cargo.pricing.createAgentMin') }}
              </el-button>
            </div>
            <el-table :data="agentMinCharges" stripe border>
              <el-table-column :label="t('cargo.common.accAgentCode')" prop="agentSixCode" width="120" />
              <el-table-column :label="t('cargo.common.origin')" prop="origin" width="95" />
              <el-table-column :label="t('cargo.common.dest')" prop="dest" width="95" />
              <el-table-column :label="t('cargo.common.di')" prop="di" width="75" />
              <el-table-column :label="t('cargo.pricing.minChargeAmount')" width="150">
                <template #default="{ row }">{{ row.minChargeAmount }} {{ row.currencyCode }}</template>
              </el-table-column>
              <el-table-column :label="t('cargo.common.startDate')" prop="effectiveDate" width="120" />
              <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
              <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
                <template #default="{ row }">
                  <el-button v-permission="'pricing:master:write'" link type="primary" @click="openEditAgentMin(row)">
                    {{ t('cargo.common.edit') }}
                  </el-button>
                  <el-button v-permission="'pricing:master:write'" link type="danger" @click="handleDeleteAgentMin(row)">
                    {{ t('cargo.common.delete') }}
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <!-- 5. 区域计费精度 -->
        <el-tab-pane :label="t('cargo.pricing.tabPrecisions')" name="precisions">
          <div class="cargo-toolbar cargo-toolbar--end">
            <el-button v-permission="'pricing:master:write'" type="primary" @click="openCreatePrecision">
              {{ t('cargo.pricing.createPrecision') }}
            </el-button>
          </div>
          <el-table :data="areaPrecisions" stripe border>
            <el-table-column :label="t('cargo.pricing.areaCode')" prop="areaCode" width="120" />
            <el-table-column :label="t('cargo.pricing.currencyCode')" prop="currencyCode" width="110" />
            <el-table-column :label="t('cargo.pricing.sceneType')" prop="sceneType" width="120" />
            <el-table-column :label="t('cargo.pricing.decimalScale')" prop="decimalScale" width="110" />
            <el-table-column :label="t('cargo.pricing.roundingMode')" prop="roundingMode" width="120" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
            <el-table-column :label="t('cargo.common.remark')" prop="remark" min-width="180" />
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'pricing:master:write'" link type="primary" @click="openEditPrecision(row)">
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button v-permission="'pricing:master:write'" link type="danger" @click="handleDeletePrecision(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- 6. 30 天三跳汇率与流水号 -->
        <el-tab-pane :label="t('cargo.pricing.tabFxSerial')" name="fxSerial">
          <el-card shadow="never" class="cargo-fx-box">
            <template #header>
              <span>{{ t('cargo.pricing.fxConverter') }}</span>
            </template>
            <el-form :inline="true" :model="fxConvertForm">
              <el-form-item :label="t('cargo.pricing.fromCurrency')">
                <el-input v-model="fxConvertForm.fromCurrency" style="width: 85px" />
              </el-form-item>
              <el-form-item :label="t('cargo.pricing.toCurrency')">
                <el-input v-model="fxConvertForm.toCurrency" style="width: 85px" />
              </el-form-item>
              <el-form-item :label="t('cargo.pricing.sourceAmount')">
                <el-input v-model="fxConvertForm.amount" style="width: 120px" />
              </el-form-item>
              <el-form-item :label="t('cargo.pricing.rateDate')">
                <el-date-picker
                  v-model="fxConvertForm.asOfDate"
                  type="date"
                  :value-format="CARGO_DATE_FORMAT"
                  style="width: 145px"
                />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" @click="runFxConvert">{{ t('cargo.pricing.convertNow') }}</el-button>
              </el-form-item>
            </el-form>
            <el-descriptions v-if="fxConvertResult" :column="4" border size="small">
              <el-descriptions-item :label="t('cargo.pricing.hopMode')">
                <el-tag size="small">{{ fxConvertResult.hopMode }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.exchangeRate')">
                {{ fxConvertResult.exchangeRate }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.convertedAmount')">
                {{ fxConvertResult.convertedAmount }} {{ fxConvertResult.toCurrency }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('cargo.pricing.rateDate')">
                {{ fxConvertResult.effectiveRateDate }}
              </el-descriptions-item>
            </el-descriptions>
          </el-card>

          <div class="cargo-toolbar" style="margin-top: 16px">
            <h3 class="cargo-sub-title">{{ t('cargo.pricing.tabFxSerial') }}</h3>
            <el-button v-permission="'pricing:master:write'" type="primary" size="small" @click="openCreateFx">
              {{ t('cargo.pricing.createFxRate') }}
            </el-button>
          </div>
          <el-table :data="fxRates" stripe border>
            <el-table-column :label="t('cargo.pricing.fromCurrency')" prop="fromCurrency" width="110" />
            <el-table-column :label="t('cargo.pricing.toCurrency')" prop="toCurrency" width="110" />
            <el-table-column :label="t('cargo.pricing.rateDate')" prop="rateDate" width="120" />
            <el-table-column :label="t('cargo.pricing.exchangeRate')" prop="exchangeRate" width="140" />
            <el-table-column :label="t('cargo.pricing.sourceType')" prop="sourceType" width="100" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'pricing:master:write'" link type="primary" @click="openEditFx(row)">
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button v-permission="'pricing:master:write'" link type="danger" @click="handleDeleteFx(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <h3 class="cargo-sub-title" style="margin: 20px 0 10px">{{ t('cargo.pricing.serialConfigs') }}</h3>
          <el-table :data="serialConfigs" stripe border>
            <el-table-column :label="t('cargo.pricing.bizType')" prop="bizType" width="150" />
            <el-table-column :label="t('cargo.pricing.prefix')" prop="prefix" width="100" />
            <el-table-column :label="t('cargo.pricing.datePattern')" prop="datePattern" width="120" />
            <el-table-column :label="t('cargo.pricing.seqLength')" prop="seqLength" width="85" />
            <el-table-column :label="t('cargo.pricing.currentSeq')" prop="currentSeq" width="100" />
            <el-table-column :label="t('cargo.common.actions')" width="150">
              <template #default="{ row }">
                <el-button v-permission="'pricing:master:write'" link type="primary" @click="handleNextSerial(row)">
                  {{ t('cargo.pricing.generatePreview') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 分组弹窗 -->
    <el-dialog
      v-model="groupDialogVisible"
      :title="editingGroupId ? t('cargo.pricing.editGroup') : t('cargo.pricing.createGroup')"
      width="680px"
    >
      <el-form :model="groupForm" label-width="115px">
        <div class="cargo-dialog-grid">
          <el-form-item :label="t('cargo.pricing.groupType')">
            <el-select v-model="groupForm.groupType" :disabled="editingGroupLocked" style="width: 100%">
              <el-option v-for="gt in groupTypes" :key="gt" :label="gt" :value="gt" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('cargo.pricing.groupCode')">
            <el-input v-model="groupForm.groupCode" :disabled="editingGroupLocked" />
          </el-form-item>
          <el-form-item :label="t('cargo.pricing.groupName')">
            <el-input v-model="groupForm.groupName" />
          </el-form-item>
          <el-form-item :label="t('cargo.pricing.matchMode')">
            <el-select v-model="groupForm.matchMode" :disabled="editingGroupLocked" style="width: 100%">
              <el-option label="INCLUDE" value="INCLUDE" />
              <el-option label="EXCLUDE" value="EXCLUDE" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item :label="t('cargo.pricing.memberList')">
          <div class="cargo-member-editor">
            <div v-for="(m, idx) in groupForm.members" :key="idx" class="cargo-member-row">
              <el-input v-model="m.memberCode" :placeholder="t('cargo.pricing.memberCode')" style="width: 130px" />
              <el-input v-model="m.memberName" :placeholder="t('cargo.pricing.memberName')" style="flex: 1" />
              <el-select v-model="m.memberMode" style="width: 115px">
                <el-option label="INCLUDE" value="INCLUDE" />
                <el-option label="EXCLUDE" value="EXCLUDE" />
              </el-select>
              <el-button link type="danger" @click="removeGroupMemberRow(idx)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </div>
            <el-button size="small" @click="addGroupMemberRow">{{ t('cargo.pricing.addMember') }}</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="groupDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitGroup">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 分组成员下钻抽屉 -->
    <el-drawer v-model="memberDrawerVisible" :title="inspectingGroup?.groupName || ''" size="460px">
      <el-table :data="inspectingGroup?.members ?? []" stripe border>
        <el-table-column :label="t('cargo.pricing.memberCode')" prop="memberCode" width="120" />
        <el-table-column :label="t('cargo.pricing.memberName')" prop="memberName" min-width="160" />
        <el-table-column :label="t('cargo.pricing.matchMode')" prop="memberMode" width="110" />
      </el-table>
    </el-drawer>

    <!-- 重量等级/密度比弹窗 -->
    <el-dialog
      v-model="wlDialogVisible"
      :title="editingWlId ? t('cargo.pricing.editWeightLevel') : t('cargo.pricing.createWeightLevel')"
      width="660px"
    >
      <el-form :model="wlForm" label-width="120px">
        <div class="cargo-dialog-grid">
          <el-form-item :label="t('cargo.pricing.levelCode')">
            <el-input v-model="wlForm.levelCode" />
          </el-form-item>
          <el-form-item :label="t('cargo.pricing.levelName')">
            <el-input v-model="wlForm.levelName" />
          </el-form-item>
          <el-form-item :label="t('cargo.pricing.levelType')">
            <el-select v-model="wlForm.levelType" style="width: 100%">
              <el-option label="WEIGHT" value="WEIGHT" />
              <el-option label="DENSITY" value="DENSITY" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('cargo.pricing.hasMinCharge')">
            <el-switch v-model="wlForm.hasMinCharge" :active-value="1" :inactive-value="0" />
          </el-form-item>
        </div>
        <el-form-item v-if="wlForm.levelType === 'WEIGHT'" :label="t('cargo.pricing.breakpoints')">
          <div class="cargo-member-editor">
            <div v-for="(item, idx) in wlForm.items" :key="idx" class="cargo-member-row">
              <el-input v-model="item.breakCode" style="width: 100px" />
              <el-input v-model="item.minWeight" style="width: 120px" />
              <el-input v-model="item.maxWeight" style="width: 120px" />
              <el-button link type="danger" @click="wlForm.items?.splice(idx, 1)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </div>
            <el-button
              size="small"
              @click="wlForm.items?.push({ breakCode: '', minWeight: '0.000', maxWeight: '' })"
            >
              {{ t('cargo.common.create') }}
            </el-button>
          </div>
        </el-form-item>
        <el-form-item v-else :label="t('cargo.pricing.breakpoints')">
          <div class="cargo-member-editor">
            <div v-for="(sc, idx) in wlForm.scales" :key="idx" class="cargo-member-row">
              <el-input v-model="sc.scaleCode" style="width: 110px" />
              <el-input v-model="sc.minDensity" style="width: 120px" />
              <el-input v-model="sc.maxDensity" style="width: 120px" />
              <el-button link type="danger" @click="wlForm.scales?.splice(idx, 1)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </div>
            <el-button
              size="small"
              @click="wlForm.scales?.push({ scaleCode: '', minDensity: '0.0000', maxDensity: '' })"
            >
              {{ t('cargo.common.create') }}
            </el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="wlDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitWeightLevel">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- ULD 基重弹窗与历史抽屉 -->
    <el-dialog
      v-model="uldDialogVisible"
      :title="editingUldId ? t('cargo.pricing.editUldWeight') : t('cargo.pricing.createUldWeight')"
      width="600px"
    >
      <el-form :model="uldForm" label-width="120px" class="cargo-dialog-grid">
        <el-form-item :label="t('cargo.pricing.uldType')">
          <el-input v-model="uldForm.uldType" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.actype')">
          <el-input v-model="uldForm.actype" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.pivotWeight')">
          <el-input v-model="uldForm.pivotWeight" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.maxUldWeight')">
          <el-input v-model="uldForm.maxWeight" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.volumeCbm')">
          <el-input v-model="uldForm.volumeCbm" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker v-model="uldForm.effectiveDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.changeReason')" style="grid-column: 1 / -1">
          <el-input v-model="uldForm.changeReason" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uldDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitUld">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="uldLogsDrawerVisible" :title="t('cargo.pricing.changeHistory')" size="560px">
      <el-table :data="uldLogs" stripe border>
        <el-table-column :label="t('cargo.pricing.beforeAfterPivot')" width="150">
          <template #default="{ row }">{{ row.beforePivotWeight || '-' }} → {{ row.afterPivotWeight }}</template>
        </el-table-column>
        <el-table-column :label="t('cargo.pricing.beforeAfterMax')" width="150">
          <template #default="{ row }">{{ row.beforeMaxWeight || '-' }} → {{ row.afterMaxWeight }}</template>
        </el-table-column>
        <el-table-column :label="t('cargo.pricing.changeReason')" prop="changeReason" min-width="140" />
        <el-table-column :label="t('cargo.pricing.operatorName')" prop="operatorName" width="90" />
        <el-table-column :label="t('cargo.pricing.operatedTime')" prop="operatedTime" width="160" />
      </el-table>
    </el-drawer>

    <!-- 航线最低重弹窗 -->
    <el-dialog
      v-model="lineDialogVisible"
      :title="editingLineId ? t('cargo.pricing.editLineMin') : t('cargo.pricing.createLineMin')"
      width="540px"
    >
      <el-form :model="lineForm" label-width="125px">
        <el-form-item :label="t('cargo.common.origin')"><el-input v-model="lineForm.origin" /></el-form-item>
        <el-form-item :label="t('cargo.common.dest')"><el-input v-model="lineForm.dest" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.minChargeableWeight')"><el-input v-model="lineForm.minChargeableWeight" /></el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker v-model="lineForm.effectiveDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="lineDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitLineMin">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 代理最低运费弹窗 -->
    <el-dialog
      v-model="agentMinDialogVisible"
      :title="editingAgentMinId ? t('cargo.pricing.editAgentMin') : t('cargo.pricing.createAgentMin')"
      width="540px"
    >
      <el-form :model="agentMinForm" label-width="125px">
        <el-form-item :label="t('cargo.common.accAgentCode')"><el-input v-model="agentMinForm.agentSixCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.origin')"><el-input v-model="agentMinForm.origin" /></el-form-item>
        <el-form-item :label="t('cargo.common.dest')"><el-input v-model="agentMinForm.dest" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.minChargeAmount')"><el-input v-model="agentMinForm.minChargeAmount" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.currencyCode')"><el-input v-model="agentMinForm.currencyCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker v-model="agentMinForm.effectiveDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="agentMinDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitAgentMin">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 区域精度弹窗 -->
    <el-dialog
      v-model="precisionDialogVisible"
      :title="editingPrecisionId ? t('cargo.pricing.editPrecision') : t('cargo.pricing.createPrecision')"
      width="520px"
    >
      <el-form :model="precisionForm" label-width="120px">
        <el-form-item :label="t('cargo.pricing.areaCode')"><el-input v-model="precisionForm.areaCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.currencyCode')"><el-input v-model="precisionForm.currencyCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.sceneType')">
          <el-select v-model="precisionForm.sceneType" style="width: 100%">
            <el-option v-for="sc in sceneTypes" :key="sc" :label="sc" :value="sc" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.decimalScale')">
          <el-input-number v-model="precisionForm.decimalScale" :min="0" :max="6" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.roundingMode')">
          <el-select v-model="precisionForm.roundingMode" style="width: 100%">
            <el-option v-for="rm in roundingModes" :key="rm" :label="rm" :value="rm" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="precisionDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitPrecision">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 汇率弹窗 -->
    <el-dialog
      v-model="fxDialogVisible"
      :title="editingFxId ? t('cargo.pricing.editFxRate') : t('cargo.pricing.createFxRate')"
      width="520px"
    >
      <el-form :model="fxForm" label-width="120px">
        <el-form-item :label="t('cargo.pricing.fromCurrency')"><el-input v-model="fxForm.fromCurrency" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.toCurrency')"><el-input v-model="fxForm.toCurrency" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.rateDate')">
          <el-date-picker v-model="fxForm.rateDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.exchangeRate')"><el-input v-model="fxForm.exchangeRate" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="fxDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitFx">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-toolbar {
  display: flex;
  align-items: center;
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
.cargo-sub-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}
.cargo-fx-box {
  background: var(--el-fill-color-lighter);
}
.cargo-dialog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
}
.cargo-member-editor {
  width: 100%;
  display: grid;
  gap: 8px;
}
.cargo-member-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
