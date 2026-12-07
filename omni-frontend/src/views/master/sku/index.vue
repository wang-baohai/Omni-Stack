<script setup lang="ts">
/** 物料与 SKU 主数据页：支持分页查询、新建、编辑、停用以及单位换算维护。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useDictOptions } from '@/composables/useDictOptions'
import {
  addSkuConversion,
  createSku,
  disableSku,
  listSkus,
  updateSku,
  type MasterSku,
} from '@/api/master'

const { t } = useI18n()
const { options: unitOptions } = useDictOptions('proc_material_unit')
const { options: skuCategoryOptions } = useDictOptions('md_sku_category')

/** 构造带历史值兼容回显的字典选项列表，避免编辑存量非标值时丢值。 */
function withLegacyOption(options: { value: string; label: string }[], current: string) {
  const value = current.trim()
  if (!value || options.some((item) => item.value === value)) {
    return options
  }
  return [...options, { value, label: value }]
}

/** 根据单位编码返回字典展示文本，未知历史值安全回退原编码。 */
function unitLabel(code?: string) {
  if (!code) return '—'
  const found = unitOptions.value.find((item) => item.value === code)
  return found ? `${found.value} (${found.label})` : code
}

/** 根据 SKU 品类编码返回字典展示文本，未知历史值安全回退原编码。 */
function skuCategoryLabel(code?: string) {
  if (!code) return '—'
  return skuCategoryOptions.value.find((item) => item.value === code)?.label ?? code
}

const formUnitOptions = computed(() => withLegacyOption(unitOptions.value, form.baseUnit))
const formCategoryOptions = computed(() => withLegacyOption(skuCategoryOptions.value, form.categoryCode))
const fromUnitOptions = computed(() => withLegacyOption(unitOptions.value, conversionForm.fromUnit))
const toUnitOptions = computed(() => withLegacyOption(unitOptions.value, conversionForm.toUnit))

const loading = ref(false)
const saving = ref(false)
const rows = ref<MasterSku[]>([])
const total = ref(0)
const query = reactive({
  page: 1,
  size: 20,
  keyword: '',
  status: undefined as number | undefined,
})

const dialogVisible = ref(false)
const editing = ref<MasterSku | null>(null)
const form = reactive({
  skuCode: '',
  skuName: '',
  baseUnit: 'EA',
  categoryCode: '',
  status: 1,
  version: 0,
})

const conversionDialogVisible = ref(false)
const conversionSaving = ref(false)
const conversionTarget = ref<MasterSku | null>(null)
const conversionForm = reactive({
  fromUnit: '',
  toUnit: '',
  factor: '1',
})

/** 加载 SKU 分页列表。 */
async function load() {
  loading.value = true
  try {
    const response = await listSkus({
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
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
  form.skuCode = ''
  form.skuName = ''
  form.baseUnit = 'EA'
  form.categoryCode = ''
  form.status = 1
  form.version = 0
  dialogVisible.value = true
}

function openEdit(row: MasterSku) {
  editing.value = row
  form.skuCode = row.skuCode
  form.skuName = row.skuName
  form.baseUnit = row.baseUnit
  form.categoryCode = row.categoryCode ?? ''
  form.status = row.status
  form.version = row.version
  dialogVisible.value = true
}

async function submit() {
  if (!form.skuName.trim() || !form.baseUnit.trim() || (!editing.value && !form.skuCode.trim())) {
    ElMessage.warning(t('master.requiredHint'))
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await updateSku(editing.value.id, {
        skuName: form.skuName.trim(),
        baseUnit: form.baseUnit.trim(),
        categoryCode: form.categoryCode.trim() || undefined,
        status: form.status,
        version: form.version,
      })
    } else {
      await createSku({
        skuCode: form.skuCode.trim(),
        skuName: form.skuName.trim(),
        baseUnit: form.baseUnit.trim(),
        categoryCode: form.categoryCode.trim() || undefined,
      })
    }
    ElMessage.success(t('common.success'))
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function handleDisable(row: MasterSku) {
  try {
    await ElMessageBox.confirm(t('master.disableConfirm'), t('common.confirm'), { type: 'warning' })
  } catch {
    return
  }
  await disableSku(row.id, row.version)
  ElMessage.success(t('common.success'))
  await load()
}

function openConversion(row: MasterSku) {
  conversionTarget.value = row
  conversionForm.fromUnit = ''
  conversionForm.toUnit = row.baseUnit
  conversionForm.factor = '1'
  conversionDialogVisible.value = true
}

async function submitConversion() {
  if (!conversionTarget.value) return
  if (
    !conversionForm.fromUnit.trim()
    || !conversionForm.toUnit.trim()
    || !/^\d+(\.\d{1,6})?$/.test(conversionForm.factor.trim())
  ) {
    ElMessage.warning(t('master.requiredHint'))
    return
  }
  conversionSaving.value = true
  try {
    await addSkuConversion(conversionTarget.value.id, {
      fromUnit: conversionForm.fromUnit.trim(),
      toUnit: conversionForm.toUnit.trim(),
      factor: conversionForm.factor.trim(),
    })
    ElMessage.success(t('common.success'))
    conversionDialogVisible.value = false
    await load()
  } finally {
    conversionSaving.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="master-sku-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('master.skuTitle') }}</h1>
      </div>
      <el-button v-permission="'master:sku:create'" type="primary" @click="openCreate">
        {{ t('master.createSku') }}
      </el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="search">
        <el-form-item>
          <el-input v-model="query.keyword" clearable :placeholder="t('master.keywordPlaceholder')" />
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
        <el-table-column prop="skuCode" :label="t('master.skuCode')" min-width="150" />
        <el-table-column prop="skuName" :label="t('master.skuName')" min-width="200" />
        <el-table-column prop="baseUnit" :label="t('master.baseUnit')" width="130">
          <template #default="{ row }">{{ unitLabel(row.baseUnit) }}</template>
        </el-table-column>
        <el-table-column prop="categoryCode" :label="t('master.categoryCode')" width="150">
          <template #default="{ row }">{{ skuCategoryLabel(row.categoryCode) }}</template>
        </el-table-column>
        <el-table-column :label="t('master.statusLabel')" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? t('master.enabled') : t('master.disabled') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('master.conversions')" min-width="220">
          <template #default="{ row }">
            <span v-if="!row.conversions || row.conversions.length === 0">—</span>
            <div v-else class="conversion-tags">
              <el-tag v-for="conv in row.conversions" :key="conv.id" size="small" effect="plain">
                1 {{ conv.fromUnit }} = {{ conv.factor }} {{ conv.toUnit }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="t('common.actions')" width="220" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'master:sku:update'" link type="primary" @click="openEdit(row)">
              {{ t('common.edit') }}
            </el-button>
            <el-button v-permission="'master:sku:conversion'" link type="primary" @click="openConversion(row)">
              {{ t('master.addConversion') }}
            </el-button>
            <el-button
              v-if="row.status === 1"
              v-permission="'master:sku:disable'"
              link
              type="danger"
              @click="handleDisable(row)"
            >
              {{ t('master.disabled') }}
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

    <el-dialog v-model="dialogVisible" :title="editing ? t('master.editSku') : t('master.createSku')" width="520px">
      <el-form label-width="96px">
        <el-form-item v-if="!editing" :label="t('master.skuCode')" required>
          <el-input v-model="form.skuCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('master.skuName')" required>
          <el-input v-model="form.skuName" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('master.baseUnit')" required>
          <el-select v-model="form.baseUnit" filterable style="width: 100%">
            <el-option
              v-for="option in formUnitOptions"
              :key="option.value"
              :label="`${option.value} · ${option.label}`"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('master.categoryCode')">
          <el-select v-model="form.categoryCode" filterable clearable style="width: 100%">
            <el-option
              v-for="option in formCategoryOptions"
              :key="option.value"
              :label="`${option.value} · ${option.label}`"
              :value="option.value"
            />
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

    <el-dialog v-model="conversionDialogVisible" :title="t('master.addConversion')" width="460px">
      <el-form label-width="96px">
        <el-form-item :label="t('master.fromUnit')" required>
          <el-select v-model="conversionForm.fromUnit" filterable style="width: 100%">
            <el-option
              v-for="option in fromUnitOptions"
              :key="option.value"
              :label="`${option.value} · ${option.label}`"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('master.toUnit')" required>
          <el-select v-model="conversionForm.toUnit" filterable style="width: 100%">
            <el-option
              v-for="option in toUnitOptions"
              :key="option.value"
              :label="`${option.value} · ${option.label}`"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('master.factor')" required>
          <el-input v-model="conversionForm.factor" inputmode="decimal" maxlength="24" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="conversionDialogVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="conversionSaving" @click="submitConversion">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.master-sku-page {
  display: grid;
  gap: 16px;
}

.conversion-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
