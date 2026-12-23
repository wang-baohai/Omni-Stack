<script setup lang="ts">
/**
 * 客商信控资金池：总览指标、额度/临时额度审批、预收充值、冻结开关、在途重算、池迁移、Append-Only 流水与前后快照、对账巡检与历史日志。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createCreditPool,
  listCreditLedgers,
  listCreditLimitRequests,
  listCreditPools,
  listCreditReconciliationLogs,
  migrateCreditPool,
  rechargeCreditPool,
  reconcileCredit,
  resetCreditPoolInTransit,
  submitCreditLimitRequest,
  toggleCreditPoolFreeze,
  type CreditLedger,
  type CreditLimitRequest,
  type CreditPool,
  type CreditReconciliationLog,
} from '@/api/finance-credit'

const { t } = useI18n()

const pageKey = 'finance-credit-pool'
const loading = ref(false)
const rows = ref<CreditPool[]>([])
const limitRequests = ref<CreditLimitRequest[]>([])

const createVisible = ref(false)
const createSaving = ref(false)
const createForm = reactive({
  partnerId: '',
  legalEntityCode: 'LE-PILOT-01',
  currencyCode: 'CNY',
  roleCode: 'CUSTOMER',
  creditLimit: '0.00',
  depositAmount: '0.00',
  guaranteeAmount: '0.00',
})

const rechargeVisible = ref(false)
const rechargeSaving = ref(false)
const rechargeTarget = ref<CreditPool | null>(null)
const rechargeAmount = ref('0.00')

const limitVisible = ref(false)
const limitSaving = ref(false)
const limitTarget = ref<CreditPool | null>(null)
const limitForm = reactive({
  adjustType: 'TEMP_LIMIT',
  deltaAmount: '0.00',
  targetAmount: '',
  expireTime: '',
  reason: '',
})

const ledgerVisible = ref(false)
const ledgerLoading = ref(false)
const ledgerRows = ref<CreditLedger[]>([])
const ledgerTarget = ref<CreditPool | null>(null)

const migrateVisible = ref(false)
const migrateTarget = ref<CreditPool | null>(null)
const migrateTargetId = ref('')

const reconVisible = ref(false)
const reconLoading = ref(false)
const reconLogs = ref<CreditReconciliationLog[]>([])

/** 总览统计指标。 */
const summary = computed(() => {
  const totalAvailable = rows.value.reduce((acc, item) => acc + Number(item.availableAmount || 0), 0)
  const totalOccupied = rows.value.reduce((acc, item) => acc + Number(item.occupiedAmount || 0), 0)
  const alertCount = rows.value.filter((item) => {
    const level = warningLevel(item)
    return level === 'L2' || level === 'L3'
  }).length
  return {
    totalPools: rows.value.length,
    totalAvailable: totalAvailable.toFixed(2),
    totalOccupied: totalOccupied.toFixed(2),
    alertCount,
  }
})

/** 加载资金池与额度审批单。 */
async function load() {
  loading.value = true
  try {
    const [poolRes, limitRes] = await Promise.all([listCreditPools(), listCreditLimitRequests()])
    rows.value = poolRes.data.data ?? []
    limitRequests.value = limitRes.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 构建展示用预警等级。 */
function warningLevel(pool: CreditPool): 'NORMAL' | 'L1' | 'L2' | 'L3' {
  const effective = Number(pool.effectiveLimit)
  const used = Number(pool.frozenAmount) + Number(pool.occupiedAmount)
  if (used <= 0) return 'NORMAL'
  if (effective <= 0) return 'L3'
  const ratio = used / effective
  if (ratio >= 1) return 'L3'
  if (ratio >= Number(pool.warningRatioL2)) return 'L2'
  if (ratio >= Number(pool.warningRatioL1)) return 'L1'
  return 'NORMAL'
}

/** 创建资金池。 */
async function submitCreate() {
  if (!createForm.partnerId.trim()) {
    ElMessage.warning(t('financeCredit.poolPartnerRequired'))
    return
  }
  createSaving.value = true
  try {
    await createCreditPool({
      partnerId: createForm.partnerId.trim(),
      legalEntityCode: createForm.legalEntityCode.trim(),
      currencyCode: createForm.currencyCode.trim().toUpperCase(),
      roleCode: createForm.roleCode,
      creditLimit: createForm.creditLimit.trim() || '0.00',
      depositAmount: createForm.depositAmount.trim() || '0.00',
      guaranteeAmount: createForm.guaranteeAmount.trim() || '0.00',
    })
    ElMessage.success(t('financeCredit.poolCreated'))
    createVisible.value = false
    await load()
  } finally {
    createSaving.value = false
  }
}

/** 打开充值弹窗。 */
function openRecharge(row: CreditPool) {
  rechargeTarget.value = row
  rechargeAmount.value = '0.00'
  rechargeVisible.value = true
}

/** 提交预收充值。 */
async function submitRecharge() {
  const numeric = Number(rechargeAmount.value)
  if (!rechargeTarget.value || !Number.isFinite(numeric) || numeric <= 0) {
    ElMessage.warning(t('financeCredit.rechargeAmountInvalid'))
    return
  }
  rechargeSaving.value = true
  try {
    await rechargeCreditPool(
      rechargeTarget.value.id,
      rechargeAmount.value.trim(),
      `RECHARGE-${Date.now()}`,
    )
    ElMessage.success(t('financeCredit.rechargeDone'))
    rechargeVisible.value = false
    await load()
  } finally {
    rechargeSaving.value = false
  }
}

/** 打开额度申请弹窗。 */
function openLimit(row: CreditPool) {
  limitTarget.value = row
  Object.assign(limitForm, {
    adjustType: 'TEMP_LIMIT',
    deltaAmount: '0.00',
    targetAmount: '',
    expireTime: '',
    reason: '',
  })
  limitVisible.value = true
}

/** 提交额度申请。 */
async function submitLimit() {
  if (!limitTarget.value) return
  limitSaving.value = true
  try {
    await submitCreditLimitRequest({
      poolId: limitTarget.value.id,
      adjustType: limitForm.adjustType,
      deltaAmount: limitForm.deltaAmount.trim() || undefined,
      targetAmount: limitForm.targetAmount.trim() || undefined,
      expireTime: limitForm.expireTime || undefined,
      reason: limitForm.reason || undefined,
    })
    ElMessage.success(t('financeCredit.limitSubmitted'))
    limitVisible.value = false
    await load()
  } finally {
    limitSaving.value = false
  }
}

/** 切换信控冻结开关。 */
async function toggleFreeze(row: CreditPool) {
  await toggleCreditPoolFreeze(row.id, row.frozenFlag === 1 ? 0 : 1)
  ElMessage.success(row.frozenFlag === 1 ? t('financeCredit.unfrozenSuccess') : t('financeCredit.frozenSuccess'))
  await load()
}

/** 在途重算。 */
async function resetTransit(row: CreditPool) {
  await resetCreditPoolInTransit(row.id)
  ElMessage.success(t('financeCredit.resetTransitDone'))
  await load()
}

/** 打开池迁移弹窗。 */
function openMigrate(row: CreditPool) {
  migrateTarget.value = row
  migrateTargetId.value = ''
  migrateVisible.value = true
}

/** 提交池迁移。 */
async function submitMigrate() {
  if (!migrateTarget.value || !migrateTargetId.value.trim()) {
    ElMessage.warning(t('financeCredit.targetPoolRequired'))
    return
  }
  await migrateCreditPool(migrateTarget.value.id, migrateTargetId.value.trim())
  ElMessage.success(t('financeCredit.migrateDone'))
  migrateVisible.value = false
  await load()
}

/** 打开 Append-Only 流水。 */
async function openLedger(row: CreditPool) {
  ledgerTarget.value = row
  ledgerVisible.value = true
  ledgerLoading.value = true
  try {
    const response = await listCreditLedgers(row.id)
    ledgerRows.value = response.data.data ?? []
  } finally {
    ledgerLoading.value = false
  }
}

/** 手工触发对账巡检。 */
async function openReconcile() {
  reconVisible.value = true
  reconLoading.value = true
  try {
    const response = await reconcileCredit()
    reconLogs.value = response.data.data ?? []
  } finally {
    reconLoading.value = false
  }
}

/** 查看历史对账巡检日志。 */
async function openReconcileHistory() {
  reconVisible.value = true
  reconLoading.value = true
  try {
    const response = await listCreditReconciliationLogs()
    reconLogs.value = response.data.data ?? []
  } finally {
    reconLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <el-card shadow="never" :data-page-key="pageKey">
    <template #header>
      <div class="page-header">
        <span>{{ t('financeCredit.creditPoolTitle') }}</span>
        <div class="toolbar">
          <el-button v-permission="'finance:credit:manage'" type="primary" @click="createVisible = true">
            {{ t('financeCredit.createPool') }}
          </el-button>
          <el-button v-permission="'finance:credit:reconcile'" @click="openReconcile">
            {{ t('financeCredit.reconcileNow') }}
          </el-button>
          <el-button v-permission="'finance:credit:list'" @click="openReconcileHistory">
            {{ t('financeCredit.reconcileLogs') }}
          </el-button>
        </div>
      </div>
    </template>

    <div class="summary-grid">
      <el-card shadow="never" class="summary-card">
        <div class="summary-label">{{ t('financeCredit.summaryPools') }}</div>
        <div class="summary-value">{{ summary.totalPools }}</div>
      </el-card>
      <el-card shadow="never" class="summary-card">
        <div class="summary-label">{{ t('financeCredit.summaryAvailable') }}</div>
        <div class="summary-value">{{ summary.totalAvailable }}</div>
      </el-card>
      <el-card shadow="never" class="summary-card">
        <div class="summary-label">{{ t('financeCredit.summaryOccupied') }}</div>
        <div class="summary-value">{{ summary.totalOccupied }}</div>
      </el-card>
      <el-card shadow="never" class="summary-card">
        <div class="summary-label">{{ t('financeCredit.summaryAlerts') }}</div>
        <div class="summary-value">{{ summary.alertCount }}</div>
      </el-card>
    </div>

    <el-tabs>
      <el-tab-pane :label="t('financeCredit.poolsTab')">
        <el-table v-loading="loading" :data="rows" border stripe>
          <el-table-column prop="poolCode" :label="t('financeCredit.poolCode')" min-width="170" />
          <el-table-column prop="poolScope" :label="t('financeCredit.poolScope')" width="130" />
          <el-table-column prop="legalEntityCode" :label="t('financeCredit.legalEntity')" width="115" />
          <el-table-column prop="partnerId" :label="t('partnerMdm.partnerId')" width="96" />
          <el-table-column prop="currencyCode" :label="t('financeCredit.currency')" width="70" />
          <el-table-column prop="creditLimit" :label="t('financeCredit.creditLimit')" width="105" />
          <el-table-column prop="depositAmount" :label="t('financeCredit.depositAmount')" width="96" />
          <el-table-column prop="guaranteeAmount" :label="t('financeCredit.guaranteeAmount')" width="96" />
          <el-table-column prop="tempLimit" :label="t('financeCredit.tempLimit')" width="100" />
          <el-table-column prop="tempLimitExpireTime" :label="t('financeCredit.tempLimitExpire')" width="160" />
          <el-table-column prop="prepaidBalance" :label="t('financeCredit.prepaidBalance')" width="105" />
          <el-table-column prop="frozenAmount" :label="t('financeCredit.frozenAmount')" width="105" />
          <el-table-column prop="occupiedAmount" :label="t('financeCredit.occupiedAmount')" width="105" />
          <el-table-column prop="availableAmount" :label="t('financeCredit.availableAmount')" width="105" />
          <el-table-column :label="t('financeCredit.frozenFlag')" width="90">
            <template #default="{ row }">
              <el-tag :type="row.frozenFlag === 1 ? 'danger' : 'success'" size="small">
                {{ row.frozenFlag === 1 ? t('financeCredit.frozenStatusYes') : t('financeCredit.frozenStatusNo') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('financeCredit.warning')" width="84">
            <template #default="{ row }">
              <el-tag
                :type="warningLevel(row) === 'NORMAL' ? 'success' : warningLevel(row) === 'L3' ? 'danger' : 'warning'"
                size="small"
              >
                {{ warningLevel(row) === 'NORMAL' ? t('financeCredit.warningNormal') : warningLevel(row) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('common.actions')" fixed="right" width="290">
            <template #default="{ row }">
              <el-button
                v-permission="'finance:credit:recharge'"
                size="small"
                @click="openRecharge(row)"
              >
                {{ t('financeCredit.recharge') }}
              </el-button>
              <el-button
                v-permission="'finance:credit:temp-limit'"
                size="small"
                @click="openLimit(row)"
              >
                {{ t('financeCredit.limitApply') }}
              </el-button>
              <el-dropdown trigger="click">
                <el-button size="small">{{ t('crmActivity.more') }}</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-permission="'finance:credit:list'" @click="openLedger(row)">
                      {{ t('financeCredit.ledgerBook') }}
                    </el-dropdown-item>
                    <el-dropdown-item
                      v-permission="'finance:credit:freeze-toggle'"
                      @click="toggleFreeze(row)"
                    >
                      {{ row.frozenFlag === 1 ? t('financeCredit.unfreezePool') : t('financeCredit.freezePool') }}
                    </el-dropdown-item>
                    <el-dropdown-item
                      v-permission="'finance:credit:reset-migrate'"
                      @click="resetTransit(row)"
                    >
                      {{ t('financeCredit.resetTransit') }}
                    </el-dropdown-item>
                    <el-dropdown-item
                      v-permission="'finance:credit:reset-migrate'"
                      @click="openMigrate(row)"
                    >
                      {{ t('financeCredit.migratePool') }}
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane :label="t('financeCredit.limitRequestsTab')">
        <el-table v-loading="loading" :data="limitRequests" border stripe>
          <el-table-column prop="requestNo" :label="t('partnerMdm.requestNo')" width="180" />
          <el-table-column prop="poolId" :label="t('financeCredit.poolId')" width="120" />
          <el-table-column prop="adjustType" :label="t('financeCredit.adjustType')" width="130" />
          <el-table-column prop="deltaAmount" :label="t('financeCredit.deltaAmount')" width="110" />
          <el-table-column prop="targetAmount" :label="t('financeCredit.targetAmount')" width="110" />
          <el-table-column prop="expireTime" :label="t('financeCredit.expireTime')" width="170" />
          <el-table-column prop="status" :label="t('partnerMdm.status')" width="110" />
          <el-table-column prop="reason" :label="t('financeCredit.reason')" min-width="160" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="createVisible" :title="t('financeCredit.createPool')" width="480px">
      <el-form label-width="110px">
        <el-form-item :label="t('partnerMdm.partnerId')" required>
          <el-input v-model="createForm.partnerId" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.legalEntity')" required>
          <el-input v-model="createForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.currency')" required>
          <el-input v-model="createForm.currencyCode" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.creditLimit')">
          <el-input v-model="createForm.creditLimit" inputmode="decimal" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.depositAmount')">
          <el-input v-model="createForm.depositAmount" inputmode="decimal" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.guaranteeAmount')">
          <el-input v-model="createForm.guaranteeAmount" inputmode="decimal" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="createSaving" @click="submitCreate">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="rechargeVisible" :title="t('financeCredit.rechargeTitle')" width="440px">
      <el-form label-width="110px">
        <el-form-item :label="t('financeCredit.rechargePool')">
          {{ rechargeTarget?.poolCode }}
        </el-form-item>
        <el-form-item :label="t('financeCredit.rechargeAmount')">
          <el-input v-model="rechargeAmount" inputmode="decimal" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rechargeVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="rechargeSaving" @click="submitRecharge">
          {{ t('financeCredit.recharge') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="limitVisible" :title="t('financeCredit.limitTitle')" width="540px">
      <el-form label-width="130px">
        <el-form-item :label="t('financeCredit.rechargePool')">
          {{ limitTarget?.poolCode }}
        </el-form-item>
        <el-form-item :label="t('financeCredit.adjustType')">
          <el-select v-model="limitForm.adjustType" style="width: 220px">
            <el-option :label="t('financeCredit.adjustTempLimit')" value="TEMP_LIMIT" />
            <el-option :label="t('financeCredit.adjustCreditLimit')" value="CREDIT_LIMIT" />
            <el-option :label="t('financeCredit.adjustDeposit')" value="DEPOSIT" />
            <el-option :label="t('financeCredit.adjustGuarantee')" value="GUARANTEE" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('financeCredit.deltaAmount')">
          <el-input v-model="limitForm.deltaAmount" inputmode="decimal" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.targetAmount')">
          <el-input v-model="limitForm.targetAmount" inputmode="decimal" />
        </el-form-item>
        <el-form-item :label="t('financeCredit.expireTime')">
          <el-date-picker
            v-model="limitForm.expireTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('financeCredit.reason')">
          <el-input v-model="limitForm.reason" type="textarea" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="limitVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="limitSaving" @click="submitLimit">
          {{ t('financeCredit.submitApproval') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="migrateVisible" :title="t('financeCredit.migrateTitle')" width="460px">
      <el-form label-width="120px">
        <el-form-item :label="t('financeCredit.sourcePool')">
          {{ migrateTarget?.poolCode }}
        </el-form-item>
        <el-form-item :label="t('financeCredit.targetPoolId')">
          <el-input v-model="migrateTargetId" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="migrateVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitMigrate">{{ t('financeCredit.migrateAction') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="ledgerVisible" :title="t('financeCredit.ledgerTitle')" width="960px">
      <el-table v-loading="ledgerLoading" :data="ledgerRows" border size="small">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="snapshot-grid">
              <div>
                <strong>{{ t('partnerMdm.diffOld') }}</strong>
                <pre class="snapshot-pre">{{ row.beforeSnapshotJson }}</pre>
              </div>
              <div>
                <strong>{{ t('partnerMdm.diffNew') }}</strong>
                <pre class="snapshot-pre">{{ row.afterSnapshotJson }}</pre>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="actionType" :label="t('financeCredit.actionType')" width="150" />
        <el-table-column prop="sourceType" :label="t('financeCredit.sourceType')" width="120" />
        <el-table-column prop="amount" :label="t('financeCredit.amount')" width="110" />
        <el-table-column prop="frozenDelta" :label="t('financeCredit.frozenDelta')" width="105" />
        <el-table-column prop="occupiedDelta" :label="t('financeCredit.occupiedDelta')" width="105" />
        <el-table-column prop="creditDelta" :label="t('financeCredit.creditDelta')" width="105" />
        <el-table-column prop="prepaidDelta" :label="t('financeCredit.prepaidDelta')" width="105" />
        <el-table-column prop="remark" :label="t('financeCredit.remark')" min-width="150" />
        <el-table-column prop="createTime" :label="t('financeCredit.createTime')" width="170" />
      </el-table>
    </el-dialog>

    <el-dialog v-model="reconVisible" :title="t('financeCredit.reconTitle')" width="920px">
      <el-table v-loading="reconLoading" :data="reconLogs" border size="small">
        <el-table-column prop="poolId" :label="t('financeCredit.poolId')" width="180" />
        <el-table-column prop="alertLevel" :label="t('financeCredit.alertLevel')" width="90" />
        <el-table-column prop="frozenDiff" :label="t('financeCredit.frozenDiff')" width="100" />
        <el-table-column prop="occupiedDiff" :label="t('financeCredit.occupiedDiff')" width="100" />
        <el-table-column prop="expectedFrozen" :label="t('financeCredit.expectedFrozen')" width="100" />
        <el-table-column prop="actualFrozen" :label="t('financeCredit.actualFrozen')" width="100" />
        <el-table-column prop="expectedOccupied" :label="t('financeCredit.expectedOccupied')" width="100" />
        <el-table-column prop="actualOccupied" :label="t('financeCredit.actualOccupied')" width="100" />
        <el-table-column prop="checkedTime" :label="t('financeCredit.checkedTime')" width="170" />
      </el-table>
    </el-dialog>
  </el-card>
</template>

<style scoped lang="scss">
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.toolbar {
  display: flex;
  gap: 8px;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.summary-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.summary-value {
  margin-top: 6px;
  font-size: 20px;
  font-weight: 600;
}

.snapshot-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  padding: 8px 12px;
}

.snapshot-pre {
  margin: 4px 0 0;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
}
</style>
