<script setup lang="ts">
/** 客商主数据页：支持按关键词/角色/状态查询、新建、编辑与追加业务角色。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  addPartnerRole,
  createPartner,
  listPartners,
  updatePartner,
  type MasterPartner,
} from '@/api/master'

const { t } = useI18n()

const loading = ref(false)
const saving = ref(false)
const rows = ref<MasterPartner[]>([])
const total = ref(0)
const query = reactive({
  page: 1,
  size: 20,
  keyword: '',
  roleCode: '',
  status: undefined as number | undefined,
})

const dialogVisible = ref(false)
const editing = ref<MasterPartner | null>(null)
const form = reactive({
  partnerCode: '',
  partnerName: '',
  partnerType: 'COMPANY',
  roles: ['CUSTOMER'] as string[],
  status: 1,
  version: 0,
})

const roleDialogVisible = ref(false)
const roleSaving = ref(false)
const roleTarget = ref<MasterPartner | null>(null)
const newRoleCode = ref('SUPPLIER')

function formatPartnerType(type: string) {
  if (type === 'COMPANY') return t('master.partnerCompany')
  if (type === 'PERSON') return t('master.partnerPerson')
  return type
}

function formatRole(role: string) {
  if (role === 'CUSTOMER') return t('master.roleCustomer')
  if (role === 'SUPPLIER') return t('master.roleSupplier')
  return role
}

/** 加载客商分页列表。 */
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

function search() {
  query.page = 1
  void load()
}

function openCreate() {
  editing.value = null
  form.partnerCode = ''
  form.partnerName = ''
  form.partnerType = 'COMPANY'
  form.roles = ['CUSTOMER']
  form.status = 1
  form.version = 0
  dialogVisible.value = true
}

function openEdit(row: MasterPartner) {
  editing.value = row
  form.partnerCode = row.partnerCode
  form.partnerName = row.partnerName
  form.partnerType = row.partnerType
  form.roles = [...(row.roles || [])]
  form.status = row.status
  form.version = row.version
  dialogVisible.value = true
}

async function submit() {
  if (!form.partnerName.trim() || (!editing.value && !form.partnerCode.trim())) {
    ElMessage.warning(t('master.requiredHint'))
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await updatePartner(editing.value.id, {
        partnerName: form.partnerName.trim(),
        partnerType: form.partnerType,
        status: form.status,
        version: form.version,
      })
    } else {
      await createPartner({
        partnerCode: form.partnerCode.trim(),
        partnerName: form.partnerName.trim(),
        partnerType: form.partnerType,
        roles: form.roles,
      })
    }
    ElMessage.success(t('common.success'))
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

function openAddRole(row: MasterPartner) {
  roleTarget.value = row
  newRoleCode.value = row.roles.includes('CUSTOMER') ? 'SUPPLIER' : 'CUSTOMER'
  roleDialogVisible.value = true
}

async function submitRole() {
  if (!roleTarget.value || !newRoleCode.value) return
  roleSaving.value = true
  try {
    await addPartnerRole(roleTarget.value.id, newRoleCode.value)
    ElMessage.success(t('common.success'))
    roleDialogVisible.value = false
    await load()
  } finally {
    roleSaving.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="master-partner-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('master.partnerTitle') }}</h1>
      </div>
      <el-button v-permission="'master:partner:create'" type="primary" @click="openCreate">
        {{ t('master.createPartner') }}
      </el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="search">
        <el-form-item>
          <el-input v-model="query.keyword" clearable :placeholder="t('master.keywordPlaceholder')" />
        </el-form-item>
        <el-form-item>
          <el-select v-model="query.roleCode" clearable :placeholder="t('master.partnerRoles')" style="width: 150px">
            <el-option :label="t('master.roleCustomer')" value="CUSTOMER" />
            <el-option :label="t('master.roleSupplier')" value="SUPPLIER" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-select v-model="query.status" clearable :placeholder="t('master.statusLabel')" style="width: 140px">
            <el-option :label="t('master.enabled')" :value="1" />
            <el-option :label="t('master.disabled')" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">{{ t('common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" row-key="id" border>
        <el-table-column prop="partnerCode" :label="t('master.partnerCode')" min-width="150" />
        <el-table-column prop="partnerName" :label="t('master.partnerName')" min-width="220" />
        <el-table-column :label="t('master.partnerType')" width="120">
          <template #default="{ row }">{{ formatPartnerType(row.partnerType) }}</template>
        </el-table-column>
        <el-table-column :label="t('master.partnerRoles')" min-width="180">
          <template #default="{ row }">
            <div class="role-tags">
              <el-tag v-for="role in row.roles || []" :key="role" size="small" effect="plain">
                {{ formatRole(role) }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="t('master.statusLabel')" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? t('master.enabled') : t('master.disabled') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('common.actions')" width="180" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'master:partner:update'" link type="primary" @click="openEdit(row)">
              {{ t('common.edit') }}
            </el-button>
            <el-button v-permission="'master:partner:role'" link type="primary" @click="openAddRole(row)">
              {{ t('master.addRole') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        class="pager"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="load"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="editing ? t('master.editPartner') : t('master.createPartner')" width="520px">
      <el-form label-width="96px">
        <el-form-item v-if="!editing" :label="t('master.partnerCode')" required>
          <el-input v-model="form.partnerCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('master.partnerName')" required>
          <el-input v-model="form.partnerName" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('master.partnerType')">
          <el-select v-model="form.partnerType" style="width: 100%">
            <el-option :label="t('master.partnerCompany')" value="COMPANY" />
            <el-option :label="t('master.partnerPerson')" value="PERSON" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!editing" :label="t('master.partnerRoles')">
          <el-select v-model="form.roles" multiple style="width: 100%">
            <el-option :label="t('master.roleCustomer')" value="CUSTOMER" />
            <el-option :label="t('master.roleSupplier')" value="SUPPLIER" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="editing" :label="t('master.statusLabel')">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submit">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="roleDialogVisible" :title="t('master.addRole')" width="420px">
      <el-form label-width="96px">
        <el-form-item :label="t('master.partnerRoles')" required>
          <el-select v-model="newRoleCode" style="width: 100%">
            <el-option :label="t('master.roleCustomer')" value="CUSTOMER" />
            <el-option :label="t('master.roleSupplier')" value="SUPPLIER" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleDialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="roleSaving" @click="submitRole">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.master-partner-page {
  display: grid;
  gap: 16px;
}

.role-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
