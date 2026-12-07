<script setup lang="ts">
/** 法人管理页：列表、创建、修改与当前用户授权范围。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createLegalEntity,
  listAuthorizedLegalEntities,
  listLegalEntities,
  updateLegalEntity,
  type MasterAuthorizedEntity,
  type MasterLegalEntity,
} from '@/api/master'

const { t } = useI18n()

const loading = ref(false)
const saving = ref(false)
const entities = ref<MasterLegalEntity[]>([])
const authorized = ref<MasterAuthorizedEntity[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 20, keyword: '', status: undefined as number | undefined })
const dialogVisible = ref(false)
const editing = ref<MasterLegalEntity | null>(null)
const form = reactive({ entityCode: '', entityName: '', baseCurrency: 'CNY', status: 1, version: 0 })

async function load() {
  loading.value = true
  try {
    const response = await listLegalEntities({
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      status: query.status,
    })
    entities.value = response.data.data.records
    total.value = response.data.data.total
    const authorizedResponse = await listAuthorizedLegalEntities()
    authorized.value = authorizedResponse.data.data
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  form.entityCode = ''
  form.entityName = ''
  form.baseCurrency = 'CNY'
  form.status = 1
  form.version = 0
  dialogVisible.value = true
}

function openEdit(row: MasterLegalEntity) {
  editing.value = row
  form.entityCode = row.entityCode
  form.entityName = row.entityName
  form.baseCurrency = row.baseCurrency
  form.status = row.status
  form.version = row.version
  dialogVisible.value = true
}

async function submit() {
  if (!form.entityName.trim() || (!editing.value && !form.entityCode.trim())) {
    ElMessage.warning(t('master.requiredHint'))
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await updateLegalEntity(editing.value.id, {
        entityName: form.entityName,
        baseCurrency: form.baseCurrency,
        status: form.status,
        version: form.version,
      })
      ElMessage.success(t('master.updateSuccess'))
    } else {
      await createLegalEntity({
        entityCode: form.entityCode,
        entityName: form.entityName,
        baseCurrency: form.baseCurrency,
      })
      ElMessage.success(t('master.createSuccess'))
    }
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="master-legal-entity">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('master.legalEntityTitle') }}</h1>
      </div>
      <el-button v-permission="'master:legal-entity:create'" type="primary" @click="openCreate">
        {{ t('master.create') }}
      </el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent>
        <el-form-item>
          <el-input v-model="query.keyword" clearable :placeholder="t('master.keywordPlaceholder')" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="query.page = 1; load()">{{ t('common.search') }}</el-button>
        </el-form-item>
      </el-form>
      <el-table v-loading="loading" :data="entities" border>
        <el-table-column prop="entityCode" :label="t('master.entityCode')" min-width="140" />
        <el-table-column prop="entityName" :label="t('master.entityName')" min-width="220" />
        <el-table-column prop="baseCurrency" :label="t('master.baseCurrency')" width="110" />
        <el-table-column :label="t('master.statusLabel')" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? t('master.enabled') : t('master.disabled') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('master.scopes')" min-width="180">
          <template #default="{ row }">
            {{ (row.scopes || []).map((scope: { scopeName: string }) => scope.scopeName).join('、') }}
          </template>
        </el-table-column>
        <el-table-column :label="t('common.actions')" width="120" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'master:legal-entity:update'" link type="primary" @click="openEdit(row)">
              {{ t('common.edit') }}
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

    <el-card shadow="never" class="authorized-card">
      <template #header>{{ t('master.authorizedTitle') }}</template>
      <el-empty v-if="authorized.length === 0" :description="t('master.noAuthorized')" />
      <el-table v-else :data="authorized" border>
        <el-table-column prop="entityCode" :label="t('master.entityCode')" min-width="140" />
        <el-table-column prop="entityName" :label="t('master.entityName')" min-width="220" />
        <el-table-column :label="t('master.orgUnits')" min-width="160">
          <template #default="{ row }">{{ row.orgUnitIds.join(', ') }}</template>
        </el-table-column>
        <el-table-column :label="t('master.scopes')" min-width="180">
          <template #default="{ row }">
            {{ row.scopes.map((scope: { scopeName: string }) => scope.scopeName).join('、') }}
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="editing ? t('master.edit') : t('master.create')" width="520px">
      <el-form label-width="96px">
        <el-form-item v-if="!editing" :label="t('master.entityCode')" required>
          <el-input v-model="form.entityCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('master.entityName')" required>
          <el-input v-model="form.entityName" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('master.baseCurrency')">
          <el-input v-model="form.baseCurrency" maxlength="3" />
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
  </div>
</template>

<style scoped lang="scss">
.master-legal-entity {
  display: grid;
  gap: 16px;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
