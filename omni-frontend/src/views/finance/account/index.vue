<script setup lang="ts">
/** 会计科目参照数据治理页：维护总账会计科目表的新建与停启用。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createFinanceAccount,
  listFinanceAccounts,
  updateFinanceAccountStatus,
  type FinanceAccountView,
} from '@/api/finance'

const { t } = useI18n()

const ACCOUNT_TYPES = ['ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'EXPENSE'] as const

const loading = ref(false)
const submitting = ref(false)
const rows = ref<FinanceAccountView[]>([])
const total = ref(0)

const query = reactive<{
  keyword: string
  accountType: string
  status: number | ''
  page: number
  size: number
}>({
  keyword: '',
  accountType: '',
  status: '',
  page: 1,
  size: 20,
})

const createVisible = ref(false)
const createForm = reactive<{
  accountCode: string
  accountName: string
  accountType: FinanceAccountView['accountType']
}>({
  accountCode: '',
  accountName: '',
  accountType: 'ASSET',
})

/** 加载会计科目列表（按前端状态筛选并分页展示）。 */
async function loadAccounts() {
  loading.value = true
  try {
    const response = await listFinanceAccounts({
      keyword: query.keyword.trim() || undefined,
      accountType: query.accountType || undefined,
    })
    const all = Array.isArray(response.data.data) ? response.data.data : []
    const filtered = query.status === '' ? all : all.filter((item) => item.status === query.status)
    total.value = filtered.length
    const start = (query.page - 1) * query.size
    rows.value = filtered.slice(start, start + query.size)
  } finally {
    loading.value = false
  }
}

/** 触发检索并重置到第一页。 */
function handleSearch() {
  query.page = 1
  void loadAccounts()
}

/** 打开新建会计科目弹窗。 */
function openCreateDialog() {
  createForm.accountCode = ''
  createForm.accountName = ''
  createForm.accountType = 'ASSET'
  createVisible.value = true
}

/** 提交新建会计科目。 */
async function submitCreate() {
  if (!createForm.accountCode.trim() || !createForm.accountName.trim()) {
    ElMessage.warning(t('finance.accountPage.requiredFields'))
    return
  }
  submitting.value = true
  try {
    await createFinanceAccount({
      accountCode: createForm.accountCode.trim().toUpperCase(),
      accountName: createForm.accountName.trim(),
      accountType: createForm.accountType,
    })
    ElMessage.success(t('finance.accountPage.accountCreated'))
    createVisible.value = false
    await loadAccounts()
  } finally {
    submitting.value = false
  }
}

/** 切换会计科目启停状态。 */
async function toggleStatus(row: FinanceAccountView) {
  await updateFinanceAccountStatus(row.id, {
    status: row.status === 1 ? 0 : 1,
    version: row.version,
  })
  ElMessage.success(t('finance.accountPage.statusUpdated'))
  await loadAccounts()
}

onMounted(() => {
  void loadAccounts()
})
</script>

<template>
  <div class="finance-account-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('finance.accountPage.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('finance.accountPage.desc') }}</p>
      </div>
      <div class="omni-page-header__actions">
        <el-button
          v-permission="'finance:account:manage'"
          type="primary"
          @click="openCreateDialog"
        >
          {{ t('finance.accountPage.createAccount') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="handleSearch">
        <el-form-item>
          <el-input
            v-model="query.keyword"
            :placeholder="t('finance.accountPage.keywordPlaceholder')"
            clearable
            maxlength="64"
          />
        </el-form-item>
        <el-form-item>
          <el-select v-model="query.accountType" style="width: 150px">
            <el-option :label="t('finance.accountPage.allTypes')" value="" />
            <el-option
              v-for="typeCode in ACCOUNT_TYPES"
              :key="typeCode"
              :label="t(`finance.accountPage.types.${typeCode}`)"
              :value="typeCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-select v-model="query.status" style="width: 140px">
            <el-option :label="t('finance.accountPage.allStatus')" value="" />
            <el-option :label="t('finance.accountPage.statusEnabled')" :value="1" />
            <el-option :label="t('finance.accountPage.statusDisabled')" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">
            {{ t('common.search') }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="accountCode" :label="t('finance.accountPage.accountCode')" min-width="140" />
        <el-table-column prop="accountName" :label="t('finance.accountPage.accountName')" min-width="200" />
        <el-table-column :label="t('finance.accountPage.accountType')" width="140">
          <template #default="{ row }">
            <el-tag size="small">{{ t(`finance.accountPage.types.${row.accountType}`) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="ledgerId" :label="t('finance.accountPage.ledgerId')" width="110" />
        <el-table-column :label="t('finance.accountPage.status')" width="110">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? t('finance.accountPage.statusEnabled') : t('finance.accountPage.statusDisabled') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('finance.accountPage.actions')" width="140" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'finance:account:manage'"
              link
              :type="row.status === 1 ? 'warning' : 'success'"
              @click="toggleStatus(row)"
            >
              {{ row.status === 1 ? t('finance.accountPage.disable') : t('finance.accountPage.enable') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-row">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          layout="total, prev, pager, next"
          :total="total"
          @current-change="loadAccounts"
        />
      </div>
    </el-card>

    <el-dialog v-model="createVisible" :title="t('finance.accountPage.createAccount')" width="480px">
      <el-form label-width="110px">
        <el-form-item :label="t('finance.accountPage.accountCode')" required>
          <el-input v-model="createForm.accountCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('finance.accountPage.accountName')" required>
          <el-input v-model="createForm.accountName" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('finance.accountPage.accountType')" required>
          <el-select v-model="createForm.accountType" style="width: 100%">
            <el-option
              v-for="typeCode in ACCOUNT_TYPES"
              :key="typeCode"
              :label="t(`finance.accountPage.types.${typeCode}`)"
              :value="typeCode"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.finance-account-page {
  display: grid;
  gap: 16px;
}

.pagination-row {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
