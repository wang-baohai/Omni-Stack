<script setup lang="ts">
/**
 * 统一客商 360 抽屉：基础工商与正交三态、绑定法人矩阵、地址/开票/银行/资质/外码维护、所属群组、变更审批时间线与字段级 Diff。
 * 由 master / finance / crm / srm 等客商相关页面唯一复用，禁止在业务页复制旧抽屉。
 */
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import type { MasterPartner } from '@/api/master'
import {
  bindPartnerLegalEntity,
  createPartnerAddress,
  createPartnerBankAccount,
  createPartnerExtCode,
  createPartnerQualification,
  createPartnerTaxProfile,
  getPartnerProfile,
  listPartnerAddresses,
  listPartnerBankAccounts,
  listPartnerBindings,
  listPartnerChanges,
  listPartnerExtCodes,
  listPartnerGroupsByPartner,
  listPartnerQualifications,
  listPartnerTaxProfiles,
  setDefaultPartnerAddress,
  setDefaultPartnerBankAccount,
  setDefaultPartnerTaxProfile,
  type EntityId,
  type PartnerAddress,
  type PartnerBankAccount,
  type PartnerBinding,
  type PartnerChangeRequest,
  type PartnerExtCode,
  type PartnerGroup,
  type PartnerQualification,
  type PartnerTaxProfile,
} from '@/api/partner-enterprise'
import { usePermissionStore } from '@/stores/permission'
import PartnerFieldDiffViewer from './PartnerFieldDiffViewer.vue'

const props = defineProps<{
  /** 抽屉是否可见。 */
  modelValue: boolean
  /** 伙伴 ID。 */
  partnerId?: EntityId | null
  /** 伙伴名称（列表兜底）。 */
  partnerName?: string
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
}>()

const { t } = useI18n()
const permissionStore = usePermissionStore()

const loading = ref(false)
const profile = ref<MasterPartner | null>(null)
const bindings = ref<PartnerBinding[]>([])
const addresses = ref<PartnerAddress[]>([])
const taxProfiles = ref<PartnerTaxProfile[]>([])
const bankAccounts = ref<PartnerBankAccount[]>([])
const qualifications = ref<PartnerQualification[]>([])
const extCodes = ref<PartnerExtCode[]>([])
const groups = ref<PartnerGroup[]>([])
const changes = ref<PartnerChangeRequest[]>([])
const selectedDiff = ref<string | null>(null)

const bindDialog = ref(false)
const bindForm = reactive({
  legalEntityCode: 'LE-PILOT-01',
  roleCode: 'CUSTOMER',
  settlementMode: 'CREDIT',
  paymentTermCode: 'NET30',
  creditPoolMode: 'ENTITY_SINGLE',
})

const addressDialog = ref(false)
const addressForm = reactive({ addressType: 'BILLING', detailAddress: '', defaultFlag: 1 })

const taxDialog = ref(false)
const taxForm = reactive({ invoiceTitle: '', taxNo: '', taxpayerType: 'GENERAL', defaultFlag: 1 })

const bankDialog = ref(false)
const bankForm = reactive({
  accountName: '',
  bankName: '',
  accountNo: '',
  currencyCode: 'CNY',
  accountUsage: 'BOTH',
  primaryFlag: 1,
})

const qualDialog = ref(false)
const qualForm = reactive({
  qualificationType: 'BUSINESS_LICENSE',
  qualificationName: '',
  qualificationNo: '',
  expiryDate: '',
})

const extDialog = ref(false)
const extForm = reactive({ extSystem: 'SAP', extCode: '' })

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

/** 重置抽屉状态，避免切换客商时展示旧数据。 */
function resetState() {
  profile.value = null
  bindings.value = []
  addresses.value = []
  taxProfiles.value = []
  bankAccounts.value = []
  qualifications.value = []
  extCodes.value = []
  groups.value = []
  changes.value = []
  selectedDiff.value = null
}

/** 按权限门控加载客商 360 数据。 */
async function load() {
  if (!props.partnerId) return
  resetState()
  loading.value = true
  const pid = props.partnerId
  const canProfile = permissionStore.hasPermission('master:partner:profile:list')
  const canChange = permissionStore.hasPermission('master:partner:change:list')
  const canGroup = permissionStore.hasPermission('master:partner:group:list')
  try {
    const [profileRes, bindingRes, addressRes, taxRes, bankRes, qualRes, extRes, groupRes, changeRes] =
      await Promise.all([
        getPartnerProfile(pid),
        listPartnerBindings(pid),
        canProfile ? listPartnerAddresses(pid) : Promise.resolve(null),
        canProfile ? listPartnerTaxProfiles(pid) : Promise.resolve(null),
        canProfile ? listPartnerBankAccounts(pid) : Promise.resolve(null),
        canProfile ? listPartnerQualifications(pid) : Promise.resolve(null),
        canProfile ? listPartnerExtCodes(pid) : Promise.resolve(null),
        canGroup ? listPartnerGroupsByPartner(pid) : Promise.resolve(null),
        canChange ? listPartnerChanges(pid) : Promise.resolve(null),
      ])
    profile.value = profileRes.data.data
    bindings.value = bindingRes.data.data ?? []
    addresses.value = addressRes?.data.data ?? []
    taxProfiles.value = taxRes?.data.data ?? []
    bankAccounts.value = bankRes?.data.data ?? []
    qualifications.value = qualRes?.data.data ?? []
    extCodes.value = extRes?.data.data ?? []
    groups.value = groupRes?.data.data ?? []
    changes.value = changeRes?.data.data ?? []
  } catch {
    ElMessage.error(t('partnerMdm.loadFailed'))
  } finally {
    loading.value = false
  }
}

/** 判断风险黑名单状态。 */
function isBlacklisted(): boolean {
  return profile.value?.blacklisted === 1
}

/** 提交绑定法人。 */
async function submitBind() {
  if (!props.partnerId) return
  await bindPartnerLegalEntity(props.partnerId, { ...bindForm })
  ElMessage.success(t('partnerMdm.savedSuccess'))
  bindDialog.value = false
  await load()
}

/** 提交新增地址。 */
async function submitAddress() {
  if (!props.partnerId) return
  await createPartnerAddress(props.partnerId, { ...addressForm })
  ElMessage.success(t('partnerMdm.savedSuccess'))
  addressDialog.value = false
  await load()
}

/** 设为默认地址。 */
async function markDefaultAddress(id: EntityId) {
  if (!props.partnerId) return
  await setDefaultPartnerAddress(props.partnerId, id)
  ElMessage.success(t('partnerMdm.savedSuccess'))
  await load()
}

/** 提交新增税务档案。 */
async function submitTax() {
  if (!props.partnerId) return
  await createPartnerTaxProfile(props.partnerId, { ...taxForm })
  ElMessage.success(t('partnerMdm.savedSuccess'))
  taxDialog.value = false
  await load()
}

/** 设为默认税务档案。 */
async function markDefaultTax(id: EntityId) {
  if (!props.partnerId) return
  await setDefaultPartnerTaxProfile(props.partnerId, id)
  ElMessage.success(t('partnerMdm.savedSuccess'))
  await load()
}

/** 提交新增银行账户。 */
async function submitBank() {
  if (!props.partnerId) return
  await createPartnerBankAccount(props.partnerId, { ...bankForm })
  ElMessage.success(t('partnerMdm.savedSuccess'))
  bankDialog.value = false
  await load()
}

/** 设为默认银行账户。 */
async function markDefaultBank(id: EntityId) {
  if (!props.partnerId) return
  await setDefaultPartnerBankAccount(props.partnerId, id)
  ElMessage.success(t('partnerMdm.savedSuccess'))
  await load()
}

/** 提交新增资质。 */
async function submitQual() {
  if (!props.partnerId) return
  await createPartnerQualification(props.partnerId, {
    qualificationType: qualForm.qualificationType,
    qualificationName: qualForm.qualificationName,
    qualificationNo: qualForm.qualificationNo || undefined,
    expiryDate: qualForm.expiryDate || undefined,
  })
  ElMessage.success(t('partnerMdm.savedSuccess'))
  qualDialog.value = false
  await load()
}

/** 提交新增外部编码。 */
async function submitExt() {
  if (!props.partnerId) return
  await createPartnerExtCode(props.partnerId, { ...extForm })
  ElMessage.success(t('partnerMdm.savedSuccess'))
  extDialog.value = false
  await load()
}

watch(
  () => [props.modelValue, props.partnerId] as const,
  ([open]) => {
    if (open) void load()
    else resetState()
  },
  { immediate: true },
)
</script>

<template>
  <el-drawer v-model="visible" :title="t('partnerMdm.overviewTitle')" size="800px" destroy-on-close>
    <div v-loading="loading" class="partner-overview">
      <el-descriptions :column="2" border>
        <el-descriptions-item :label="t('partnerMdm.partnerCode')">
          {{ profile?.partnerCode ?? '—' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('partnerMdm.partnerName')">
          {{ profile?.partnerName ?? partnerName ?? '—' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('partnerMdm.partnerType')">
          {{ profile?.partnerType === 'PERSON' ? t('partnerMdm.typePerson') : t('partnerMdm.typeCompany') }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('partnerMdm.domicileType')">
          {{ profile?.domicileType === 'OVERSEAS' ? t('partnerMdm.domicileOverseas') : t('partnerMdm.domicileDomestic') }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('partnerMdm.creditCode')">
          {{ profile?.creditCode ?? '—' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('partnerMdm.internalPartner')">
          <el-tag v-if="profile?.isInternal === 1" type="info">{{ t('partnerMdm.internalPartner') }}</el-tag>
          <span v-else>{{ t('partnerMdm.no') }}</span>
        </el-descriptions-item>
        <el-descriptions-item :label="t('partnerMdm.triState')">
          <el-tag type="primary">{{ t('partnerMdm.approvalPrefix') }} {{ profile?.approvalStatus ?? '—' }}</el-tag>
          <el-tag type="success" class="tag-gap">
            {{ t('partnerMdm.businessPrefix') }} {{ profile?.businessStatus ?? '—' }}
          </el-tag>
          <el-tag v-if="isBlacklisted()" type="danger" class="tag-gap">{{ t('partnerMdm.blacklisted') }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item :label="t('partnerMdm.role')">
          <el-tag v-for="role in profile?.roles ?? []" :key="role" class="tag-gap">{{ role }}</el-tag>
        </el-descriptions-item>
      </el-descriptions>

      <div class="section-header">
        <el-divider content-position="left">{{ t('partnerMdm.bindingMatrix') }}</el-divider>
        <el-button
          v-permission="'master:partner:legal-entity'"
          size="small"
          type="primary"
          @click="bindDialog = true"
        >
          {{ t('partnerMdm.addBinding') }}
        </el-button>
      </div>
      <el-table :data="bindings" size="small" border>
        <el-table-column prop="legalEntityCode" :label="t('partnerMdm.legalEntity')" min-width="120" />
        <el-table-column prop="roleCode" :label="t('partnerMdm.role')" width="100" />
        <el-table-column prop="cooperationStatus" :label="t('partnerMdm.cooperationStatus')" width="110" />
        <el-table-column prop="settlementMode" :label="t('partnerMdm.settlementMode')" width="110" />
        <el-table-column prop="creditPoolMode" :label="t('partnerMdm.creditPoolMode')" width="130" />
      </el-table>

      <el-divider content-position="left">{{ t('partnerMdm.profileMaintain') }}</el-divider>
      <el-tabs>
        <el-tab-pane :label="t('partnerMdm.tabAddress')">
          <div class="sub-toolbar">
            <el-button
              v-permission="'master:partner:profile:manage'"
              size="small"
              type="primary"
              @click="addressDialog = true"
            >
              {{ t('partnerMdm.addAddress') }}
            </el-button>
          </div>
          <el-table :data="addresses" size="small" border>
            <el-table-column prop="addressType" :label="t('partnerMdm.addressType')" width="110" />
            <el-table-column prop="detailAddress" :label="t('partnerMdm.detailAddress')" />
            <el-table-column :label="t('partnerMdm.isDefault')" width="80">
              <template #default="{ row }">{{ row.defaultFlag === 1 ? t('partnerMdm.yes') : t('partnerMdm.no') }}</template>
            </el-table-column>
            <el-table-column :label="t('common.actions')" width="100">
              <template #default="{ row }">
                <el-button
                  v-if="row.defaultFlag !== 1"
                  v-permission="'master:partner:profile:manage'"
                  link
                  type="primary"
                  @click="markDefaultAddress(row.id)"
                >
                  {{ t('partnerMdm.setDefault') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('partnerMdm.tabTax')">
          <div class="sub-toolbar">
            <el-button
              v-permission="'master:partner:profile:manage'"
              size="small"
              type="primary"
              @click="taxDialog = true"
            >
              {{ t('partnerMdm.addTaxProfile') }}
            </el-button>
          </div>
          <el-table :data="taxProfiles" size="small" border>
            <el-table-column prop="invoiceTitle" :label="t('partnerMdm.invoiceTitle')" />
            <el-table-column prop="taxNo" :label="t('partnerMdm.taxNo')" />
            <el-table-column prop="taxpayerType" :label="t('partnerMdm.taxpayerType')" width="130" />
            <el-table-column :label="t('common.actions')" width="100">
              <template #default="{ row }">
                <el-button
                  v-if="row.defaultFlag !== 1"
                  v-permission="'master:partner:profile:manage'"
                  link
                  type="primary"
                  @click="markDefaultTax(row.id)"
                >
                  {{ t('partnerMdm.setDefault') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('partnerMdm.tabBank')">
          <div class="sub-toolbar">
            <el-button
              v-permission="'master:partner:profile:manage'"
              size="small"
              type="primary"
              @click="bankDialog = true"
            >
              {{ t('partnerMdm.addBankAccount') }}
            </el-button>
          </div>
          <el-table :data="bankAccounts" size="small" border>
            <el-table-column prop="bankName" :label="t('partnerMdm.bankName')" />
            <el-table-column prop="accountNo" :label="t('partnerMdm.accountNo')" />
            <el-table-column prop="currencyCode" :label="t('partnerMdm.currency')" width="80" />
            <el-table-column :label="t('common.actions')" width="100">
              <template #default="{ row }">
                <el-button
                  v-if="row.primaryFlag !== 1"
                  v-permission="'master:partner:profile:manage'"
                  link
                  type="primary"
                  @click="markDefaultBank(row.id)"
                >
                  {{ t('partnerMdm.setDefault') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('partnerMdm.tabQualExt')">
          <div class="sub-toolbar">
            <el-button
              v-permission="'master:partner:profile:manage'"
              size="small"
              type="primary"
              @click="qualDialog = true"
            >
              {{ t('partnerMdm.addQualification') }}
            </el-button>
            <el-button
              v-permission="'master:partner:profile:manage'"
              size="small"
              @click="extDialog = true"
            >
              {{ t('partnerMdm.addExtCode') }}
            </el-button>
          </div>
          <el-table :data="qualifications" size="small" border>
            <el-table-column prop="qualificationName" :label="t('partnerMdm.qualName')" />
            <el-table-column prop="qualificationNo" :label="t('partnerMdm.qualNo')" />
            <el-table-column prop="expiryDate" :label="t('partnerMdm.expiryDate')" width="120" />
          </el-table>
          <el-table :data="extCodes" size="small" border class="section-gap">
            <el-table-column prop="extSystem" :label="t('partnerMdm.extSystem')" width="140" />
            <el-table-column prop="extCode" :label="t('partnerMdm.extCode')" />
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="t('partnerMdm.tabGroups')">
          <el-table :data="groups" size="small" border>
            <el-table-column prop="groupCode" :label="t('partnerMdm.groupCode')" width="140" />
            <el-table-column prop="groupName" :label="t('partnerMdm.groupName')" />
            <el-table-column prop="groupType" :label="t('partnerMdm.groupType')" width="150" />
          </el-table>
        </el-tab-pane>
      </el-tabs>

      <el-divider content-position="left">{{ t('partnerMdm.changeTimeline') }}</el-divider>
      <el-table :data="changes" size="small" border>
        <el-table-column prop="requestNo" :label="t('partnerMdm.requestNo')" min-width="150" />
        <el-table-column prop="changeType" :label="t('partnerMdm.changeType')" width="140" />
        <el-table-column prop="status" :label="t('partnerMdm.status')" width="100" />
        <el-table-column prop="submittedTime" :label="t('partnerMdm.submittedTime')" width="170" />
        <el-table-column :label="t('partnerMdm.diffColumn')" width="96">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :disabled="!row.diffJson"
              @click="selectedDiff = row.diffJson ?? null"
            >
              {{ t('partnerMdm.viewDiff') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <PartnerFieldDiffViewer v-if="selectedDiff" :diff-json="selectedDiff" class="section-gap" />
    </div>

    <el-dialog v-model="bindDialog" :title="t('partnerMdm.addBinding')" width="460px" append-to-body>
      <el-form label-width="120px">
        <el-form-item :label="t('partnerMdm.legalEntity')">
          <el-input v-model="bindForm.legalEntityCode" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.role')">
          <el-select v-model="bindForm.roleCode" style="width: 160px">
            <el-option :label="t('partnerMdm.roleCustomer')" value="CUSTOMER" />
            <el-option :label="t('partnerMdm.roleSupplier')" value="SUPPLIER" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.settlementMode')">
          <el-select v-model="bindForm.settlementMode" style="width: 160px">
            <el-option :label="t('financeCredit.modeCredit')" value="CREDIT" />
            <el-option :label="t('financeCredit.modePrepaid')" value="PREPAID" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.paymentTerm')">
          <el-input v-model="bindForm.paymentTermCode" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bindDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitBind">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="addressDialog" :title="t('partnerMdm.addAddress')" width="460px" append-to-body>
      <el-form label-width="110px">
        <el-form-item :label="t('partnerMdm.addressType')">
          <el-input v-model="addressForm.addressType" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.detailAddress')">
          <el-input v-model="addressForm.detailAddress" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addressDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitAddress">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="taxDialog" :title="t('partnerMdm.addTaxProfile')" width="460px" append-to-body>
      <el-form label-width="110px">
        <el-form-item :label="t('partnerMdm.invoiceTitle')">
          <el-input v-model="taxForm.invoiceTitle" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.taxNo')">
          <el-input v-model="taxForm.taxNo" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.taxpayerType')">
          <el-input v-model="taxForm.taxpayerType" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="taxDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitTax">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="bankDialog" :title="t('partnerMdm.addBankAccount')" width="460px" append-to-body>
      <el-form label-width="110px">
        <el-form-item :label="t('partnerMdm.accountName')">
          <el-input v-model="bankForm.accountName" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.bankName')">
          <el-input v-model="bankForm.bankName" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.accountNo')">
          <el-input v-model="bankForm.accountNo" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.currency')">
          <el-input v-model="bankForm.currencyCode" maxlength="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bankDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitBank">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="qualDialog" :title="t('partnerMdm.addQualification')" width="460px" append-to-body>
      <el-form label-width="110px">
        <el-form-item :label="t('partnerMdm.qualType')">
          <el-input v-model="qualForm.qualificationType" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.qualName')">
          <el-input v-model="qualForm.qualificationName" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.qualNo')">
          <el-input v-model="qualForm.qualificationNo" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.expiryDate')">
          <el-date-picker
            v-model="qualForm.expiryDate"
            type="date"
            value-format="YYYY-MM-DD"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="qualDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitQual">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="extDialog" :title="t('partnerMdm.addExtCode')" width="460px" append-to-body>
      <el-form label-width="110px">
        <el-form-item :label="t('partnerMdm.extSystem')">
          <el-input v-model="extForm.extSystem" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.extCode')">
          <el-input v-model="extForm.extCode" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="extDialog = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitExt">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>
  </el-drawer>
</template>

<style scoped lang="scss">
.partner-overview {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-header {
  display: flex;
  align-items: center;
  gap: 12px;
}

.sub-toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}

.tag-gap {
  margin-right: 6px;
}

.section-gap {
  margin-top: 12px;
}
</style>
