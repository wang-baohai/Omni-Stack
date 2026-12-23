<script setup lang="ts">
/**
 * 客商主数据列表：展示境内外标识、信用代码、正交三态与内部客商标记，接入统一 CreateWizard / OverviewDrawer。
 */
import { onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  addPartnerRole,
  listPartners,
  updatePartner,
  type MasterPartner,
} from '@/api/master'
import { blacklistPartner, restorePartnerBlacklist, type EntityId } from '@/api/partner-enterprise'
import PartnerCreateWizard from '@/components/partner/PartnerCreateWizard.vue'
import PartnerOverviewDrawer from '@/components/partner/PartnerOverviewDrawer.vue'

const { t } = useI18n()
const route = useRoute()

const pageKey = 'master-partner-list'
const loading = ref(false)
const rows = ref<MasterPartner[]>([])
const total = ref(0)
const query = reactive({
  page: 1,
  size: 20,
  keyword: typeof route.query.keyword === 'string' ? route.query.keyword : '',
  roleCode: '',
  status: undefined as number | undefined,
})

const wizardVisible = ref(false)
const drawerVisible = ref(false)
const drawerPartnerId = ref<EntityId | null>(null)
const drawerPartnerName = ref('')

const editVisible = ref(false)
const editSaving = ref(false)
const editTarget = ref<MasterPartner | null>(null)
const editForm = reactive({
  partnerName: '',
  shortName: '',
  creditCode: '',
  partnerType: 'COMPANY',
  domicileType: 'DOMESTIC',
  status: 1,
  version: 0,
})

const roleVisible = ref(false)
const roleSaving = ref(false)
const roleTarget = ref<MasterPartner | null>(null)
const newRoleCode = ref('SUPPLIER')

const blacklistVisible = ref(false)
const blacklistSaving = ref(false)
const blacklistTarget = ref<MasterPartner | null>(null)
const blacklistReason = ref('')

/** 加载客商分页。 */
async function load() {
  loading.value = true
  try {
    const response = await listPartners({
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
      roleCode: query.roleCode || undefined,
      status: query.status,
    })
    rows.value = response.data.data.records
    total.value = response.data.data.total
  } finally {
    loading.value = false
  }
}

/** 查询条件变化时回到第一页。 */
function search() {
  query.page = 1
  void load()
}

/** 打开统一客商 360 抽屉。 */
function openOverview(row: MasterPartner) {
  drawerPartnerId.value = row.id
  drawerPartnerName.value = row.partnerName
  drawerVisible.value = true
}

/** 打开编辑客商弹窗。 */
function openEdit(row: MasterPartner) {
  editTarget.value = row
  Object.assign(editForm, {
    partnerName: row.partnerName,
    shortName: row.shortName ?? '',
    creditCode: row.creditCode ?? '',
    partnerType: row.partnerType ?? 'COMPANY',
    domicileType: row.domicileType ?? 'DOMESTIC',
    status: row.status,
    version: row.version,
  })
  editVisible.value = true
}

/** 保存客商编辑。 */
async function submitEdit() {
  if (!editTarget.value) return
  editSaving.value = true
  try {
    await updatePartner(editTarget.value.id, {
      partnerName: editForm.partnerName.trim(),
      shortName: editForm.shortName.trim() || undefined,
      creditCode: editForm.creditCode.trim() || undefined,
      partnerType: editForm.partnerType,
      domicileType: editForm.domicileType,
      status: editForm.status,
      version: editForm.version,
    })
    ElMessage.success(t('partnerMdm.updatedSuccess'))
    editVisible.value = false
    await load()
  } finally {
    editSaving.value = false
  }
}

/** 打开追加角色弹窗。 */
function openAddRole(row: MasterPartner) {
  roleTarget.value = row
  newRoleCode.value = row.roles.includes('CUSTOMER') ? 'SUPPLIER' : 'CUSTOMER'
  roleVisible.value = true
}

/** 提交追加角色。 */
async function submitAddRole() {
  if (!roleTarget.value) return
  roleSaving.value = true
  try {
    await addPartnerRole(roleTarget.value.id, newRoleCode.value)
    ElMessage.success(t('partnerMdm.roleAddedSuccess'))
    roleVisible.value = false
    await load()
  } finally {
    roleSaving.value = false
  }
}

/** 打开拉黑弹窗。 */
function openBlacklist(row: MasterPartner) {
  blacklistTarget.value = row
  blacklistReason.value = ''
  blacklistVisible.value = true
}

/** 提交拉黑。 */
async function submitBlacklist() {
  if (!blacklistTarget.value) return
  if (!blacklistReason.value.trim()) {
    ElMessage.warning(t('partnerMdm.blacklistReasonRequired'))
    return
  }
  blacklistSaving.value = true
  try {
    await blacklistPartner(blacklistTarget.value.id, {
      version: blacklistTarget.value.version,
      reason: blacklistReason.value.trim(),
    })
    ElMessage.success(t('partnerMdm.blacklistedSuccess'))
    blacklistVisible.value = false
    await load()
  } finally {
    blacklistSaving.value = false
  }
}

/** 解禁客商。 */
async function restore(row: MasterPartner) {
  await restorePartnerBlacklist(row.id, row.version)
  ElMessage.success(t('partnerMdm.restoredSuccess'))
  await load()
}

watch(
  () => route.query.keyword,
  (kw) => {
    if (typeof kw === 'string' && kw !== query.keyword) {
      query.keyword = kw
      search()
    }
  },
)

onMounted(load)
</script>

<template>
  <el-card shadow="never" :data-page-key="pageKey">
    <template #header>
      <div class="page-header">
        <span>{{ t('partnerMdm.pageTitle') }}</span>
        <el-button v-permission="'master:partner:create'" type="primary" @click="wizardVisible = true">
          {{ t('partnerMdm.createPartner') }}
        </el-button>
      </div>
    </template>

    <el-form :inline="true" @submit.prevent>
      <el-form-item :label="t('partnerMdm.keyword')">
        <el-input
          v-model="query.keyword"
          clearable
          :placeholder="t('partnerMdm.keywordPlaceholder')"
          @keyup.enter="search"
        />
      </el-form-item>
      <el-form-item :label="t('partnerMdm.role')">
        <el-select v-model="query.roleCode" clearable style="width: 140px">
          <el-option :label="t('partnerMdm.roleCustomer')" value="CUSTOMER" />
          <el-option :label="t('partnerMdm.roleSupplier')" value="SUPPLIER" />
        </el-select>
      </el-form-item>
      <el-form-item :label="t('partnerMdm.status')">
        <el-select v-model="query.status" clearable style="width: 120px">
          <el-option :label="t('partnerMdm.statusEnabled')" :value="1" />
          <el-option :label="t('partnerMdm.statusDisabled')" :value="0" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="search">{{ t('common.search') }}</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="partnerCode" :label="t('partnerMdm.partnerCode')" width="140" />
      <el-table-column prop="partnerName" :label="t('partnerMdm.partnerName')" min-width="170">
        <template #default="{ row }">
          <el-link type="primary" @click="openOverview(row)">{{ row.partnerName }}</el-link>
        </template>
      </el-table-column>
      <el-table-column prop="creditCode" :label="t('partnerMdm.creditCode')" width="185" />
      <el-table-column :label="t('partnerMdm.domicileType')" width="84">
        <template #default="{ row }">
          {{ row.domicileType === 'OVERSEAS' ? t('partnerMdm.domicileOverseas') : t('partnerMdm.domicileDomestic') }}
        </template>
      </el-table-column>
      <el-table-column :label="t('partnerMdm.triState')" min-width="240">
        <template #default="{ row }">
          <div class="tri-state-tags">
            <el-tag type="primary" size="small">
              {{ t('partnerMdm.approvalPrefix') }} {{ row.approvalStatus ?? '—' }}
            </el-tag>
            <el-tag type="success" size="small">
              {{ t('partnerMdm.businessPrefix') }} {{ row.businessStatus ?? '—' }}
            </el-tag>
            <el-tag v-if="row.blacklisted === 1" type="danger" size="small">
              {{ t('partnerMdm.blacklisted') }}
            </el-tag>
            <el-tag v-if="row.isInternal === 1" type="info" size="small">
              {{ t('partnerMdm.internalTag') }}
            </el-tag>
          </div>
        </template>
      </el-table-column>
      <el-table-column :label="t('partnerMdm.role')" width="130">
        <template #default="{ row }">
          <el-tag v-for="role in row.roles" :key="role" size="small" class="tag-gap">{{ role }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column :label="t('common.actions')" fixed="right" width="300">
        <template #default="{ row }">
          <el-button size="small" @click="openOverview(row)">{{ t('partnerMdm.view360') }}</el-button>
          <el-button v-permission="'master:partner:update'" size="small" @click="openEdit(row)">
            {{ t('common.edit') }}
          </el-button>
          <el-button v-permission="'master:partner:update'" size="small" @click="openAddRole(row)">
            {{ t('partnerMdm.addRole') }}
          </el-button>
          <el-button
            v-if="row.blacklisted !== 1"
            v-permission="'master:partner:blacklist'"
            size="small"
            type="danger"
            @click="openBlacklist(row)"
          >
            {{ t('partnerMdm.blacklist') }}
          </el-button>
          <el-button
            v-else
            v-permission="'master:partner:blacklist'"
            size="small"
            type="success"
            @click="restore(row)"
          >
            {{ t('partnerMdm.restoreBlacklist') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="query.page"
      v-model:page-size="query.size"
      :total="total"
      :page-sizes="[10, 20, 50]"
      layout="total, sizes, prev, pager, next"
      class="pager"
      @change="load"
    />

    <PartnerCreateWizard v-model="wizardVisible" @created="load" />
    <PartnerOverviewDrawer
      v-model="drawerVisible"
      :partner-id="drawerPartnerId"
      :partner-name="drawerPartnerName"
    />

    <el-dialog v-model="editVisible" :title="t('partnerMdm.editPartner')" width="520px">
      <el-form label-width="120px">
        <el-form-item :label="t('partnerMdm.partnerName')">
          <el-input v-model="editForm.partnerName" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.shortName')">
          <el-input v-model="editForm.shortName" maxlength="100" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.creditCode')">
          <el-input v-model="editForm.creditCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.domicileType')">
          <el-select v-model="editForm.domicileType" style="width: 180px">
            <el-option :label="t('partnerMdm.domicileDomestic')" value="DOMESTIC" />
            <el-option :label="t('partnerMdm.domicileOverseas')" value="OVERSEAS" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.status')">
          <el-select v-model="editForm.status" style="width: 180px">
            <el-option :label="t('partnerMdm.statusEnabled')" :value="1" />
            <el-option :label="t('partnerMdm.statusDisabled')" :value="0" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="editSaving" @click="submitEdit">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="roleVisible" :title="t('partnerMdm.addRole')" width="420px">
      <el-form label-width="100px">
        <el-form-item :label="t('partnerMdm.blacklistPartner')">
          {{ roleTarget?.partnerName }}
        </el-form-item>
        <el-form-item :label="t('partnerMdm.role')">
          <el-select v-model="newRoleCode" style="width: 180px">
            <el-option :label="t('partnerMdm.roleCustomer')" value="CUSTOMER" />
            <el-option :label="t('partnerMdm.roleSupplier')" value="SUPPLIER" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="roleSaving" @click="submitAddRole">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="blacklistVisible" :title="t('partnerMdm.blacklistTitle')" width="460px">
      <el-form label-width="100px">
        <el-form-item :label="t('partnerMdm.blacklistPartner')">
          {{ blacklistTarget?.partnerName }}
        </el-form-item>
        <el-form-item :label="t('partnerMdm.blacklistReason')" required>
          <el-input v-model="blacklistReason" type="textarea" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="blacklistVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="danger" :loading="blacklistSaving" @click="submitBlacklist">
          {{ t('partnerMdm.confirmBlacklist') }}
        </el-button>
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

.tri-state-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.tag-gap {
  margin-right: 6px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
