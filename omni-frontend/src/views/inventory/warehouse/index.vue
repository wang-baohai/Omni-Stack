<script setup lang="ts">
/** 仓库与库位参照数据治理页：维护租户仓库主数据及其下属库位。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createWarehouse,
  createWarehouseLocation,
  listWarehouseLocations,
  listWarehouses,
  updateWarehouse,
  type WarehouseLocationView,
  type WarehouseView,
} from '@/api/inventory'

const { t } = useI18n()

const loading = ref(false)
const submitting = ref(false)
const rows = ref<WarehouseView[]>([])
const total = ref(0)

const query = reactive<{
  keyword: string
  status: number | ''
  page: number
  size: number
}>({
  keyword: '',
  status: '',
  page: 1,
  size: 20,
})

const createVisible = ref(false)
const createForm = reactive({
  warehouseCode: '',
  warehouseName: '',
  legalEntityCode: 'LE-PILOT-01',
})

const editVisible = ref(false)
const editingWarehouse = ref<WarehouseView | null>(null)
const editForm = reactive({
  warehouseName: '',
  status: 1,
})

const locationDrawerVisible = ref(false)
const activeWarehouse = ref<WarehouseView | null>(null)
const locationsLoading = ref(false)
const locationSubmitting = ref(false)
const locations = ref<WarehouseLocationView[]>([])
const locationForm = reactive({
  locationCode: '',
  locationName: '',
})

/** 加载仓库列表（按前端状态筛选并分页展示）。 */
async function loadWarehouses() {
  loading.value = true
  try {
    const response = await listWarehouses({
      keyword: query.keyword.trim() || undefined,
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
  void loadWarehouses()
}

/** 打开新建仓库弹窗。 */
function openCreateDialog() {
  createForm.warehouseCode = ''
  createForm.warehouseName = ''
  createForm.legalEntityCode = 'LE-PILOT-01'
  createVisible.value = true
}

/** 提交新建仓库。 */
async function submitCreate() {
  if (!createForm.warehouseCode.trim() || !createForm.warehouseName.trim() || !createForm.legalEntityCode.trim()) {
    ElMessage.warning(t('inventory.warehousePage.requiredFields'))
    return
  }
  submitting.value = true
  try {
    await createWarehouse({
      warehouseCode: createForm.warehouseCode.trim().toUpperCase(),
      warehouseName: createForm.warehouseName.trim(),
      legalEntityCode: createForm.legalEntityCode.trim().toUpperCase(),
    })
    ElMessage.success(t('inventory.warehousePage.warehouseCreated'))
    createVisible.value = false
    await loadWarehouses()
  } finally {
    submitting.value = false
  }
}

/** 打开编辑仓库弹窗。 */
function openEditDialog(row: WarehouseView) {
  editingWarehouse.value = row
  editForm.warehouseName = row.warehouseName
  editForm.status = row.status
  editVisible.value = true
}

/** 提交仓库名称与状态更新。 */
async function submitEdit() {
  if (!editingWarehouse.value || !editForm.warehouseName.trim()) {
    ElMessage.warning(t('inventory.warehousePage.requiredFields'))
    return
  }
  submitting.value = true
  try {
    await updateWarehouse(editingWarehouse.value.id, {
      warehouseName: editForm.warehouseName.trim(),
      status: editForm.status,
      version: editingWarehouse.value.version,
    })
    ElMessage.success(t('inventory.warehousePage.warehouseUpdated'))
    editVisible.value = false
    await loadWarehouses()
  } finally {
    submitting.value = false
  }
}

/** 快捷切换仓库启停状态。 */
async function toggleWarehouseStatus(row: WarehouseView) {
  await updateWarehouse(row.id, {
    warehouseName: row.warehouseName,
    status: row.status === 1 ? 0 : 1,
    version: row.version,
  })
  ElMessage.success(t('inventory.warehousePage.warehouseUpdated'))
  await loadWarehouses()
}

/** 打开库位管理抽屉并加载该仓库下库位。 */
async function openLocationsDrawer(row: WarehouseView) {
  activeWarehouse.value = row
  locationForm.locationCode = ''
  locationForm.locationName = ''
  locationDrawerVisible.value = true
  await loadLocations(row.id)
}

/** 查询指定仓库下的库位列表。 */
async function loadLocations(warehouseId: number) {
  locationsLoading.value = true
  try {
    const response = await listWarehouseLocations(warehouseId)
    locations.value = response.data.data ?? []
  } finally {
    locationsLoading.value = false
  }
}

/** 在当前仓库下新增库位。 */
async function submitLocation() {
  if (!activeWarehouse.value || !locationForm.locationCode.trim() || !locationForm.locationName.trim()) {
    ElMessage.warning(t('inventory.warehousePage.requiredFields'))
    return
  }
  locationSubmitting.value = true
  try {
    await createWarehouseLocation(activeWarehouse.value.id, {
      locationCode: locationForm.locationCode.trim().toUpperCase(),
      locationName: locationForm.locationName.trim(),
    })
    ElMessage.success(t('inventory.warehousePage.locationCreated'))
    locationForm.locationCode = ''
    locationForm.locationName = ''
    await loadLocations(activeWarehouse.value.id)
  } finally {
    locationSubmitting.value = false
  }
}

onMounted(() => {
  void loadWarehouses()
})
</script>

<template>
  <div class="inventory-warehouse-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('inventory.warehousePage.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('inventory.warehousePage.desc') }}</p>
      </div>
      <div class="omni-page-header__actions">
        <el-button
          v-permission="'inventory:warehouse:manage'"
          type="primary"
          @click="openCreateDialog"
        >
          {{ t('inventory.warehousePage.createWarehouse') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-form inline @submit.prevent="handleSearch">
        <el-form-item>
          <el-input
            v-model="query.keyword"
            :placeholder="t('inventory.warehousePage.keywordPlaceholder')"
            clearable
            maxlength="64"
          />
        </el-form-item>
        <el-form-item>
          <el-select v-model="query.status" style="width: 140px">
            <el-option :label="t('inventory.warehousePage.statusAll')" value="" />
            <el-option :label="t('inventory.warehousePage.statusEnabled')" :value="1" />
            <el-option :label="t('inventory.warehousePage.statusDisabled')" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">
            {{ t('common.search') }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="warehouseCode" :label="t('inventory.warehousePage.warehouseCode')" min-width="150" />
        <el-table-column prop="warehouseName" :label="t('inventory.warehousePage.warehouseName')" min-width="180" />
        <el-table-column prop="legalEntityCode" :label="t('inventory.warehousePage.legalEntityCode')" min-width="140" />
        <el-table-column :label="t('inventory.warehousePage.status')" width="110">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? t('inventory.warehousePage.statusEnabled') : t('inventory.warehousePage.statusDisabled') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('inventory.warehousePage.actions')" width="260" fixed="right">
          <template #default="{ row }">
            <el-space>
              <el-button link type="primary" @click="openLocationsDrawer(row)">
                {{ t('inventory.warehousePage.manageLocations') }}
              </el-button>
              <el-button
                v-permission="'inventory:warehouse:manage'"
                link
                type="primary"
                @click="openEditDialog(row)"
              >
                {{ t('common.edit') }}
              </el-button>
              <el-button
                v-permission="'inventory:warehouse:manage'"
                link
                :type="row.status === 1 ? 'warning' : 'success'"
                @click="toggleWarehouseStatus(row)"
              >
                {{ t('inventory.warehousePage.toggleStatus') }}
              </el-button>
            </el-space>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-row">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          layout="total, prev, pager, next"
          :total="total"
          @current-change="loadWarehouses"
        />
      </div>
    </el-card>

    <el-dialog v-model="createVisible" :title="t('inventory.warehousePage.createWarehouse')" width="480px">
      <el-form label-width="120px">
        <el-form-item :label="t('inventory.warehousePage.warehouseCode')" required>
          <el-input v-model="createForm.warehouseCode" maxlength="64" />
        </el-form-item>
        <el-form-item :label="t('inventory.warehousePage.warehouseName')" required>
          <el-input v-model="createForm.warehouseName" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('inventory.warehousePage.legalEntityCode')" required>
          <el-input v-model="createForm.legalEntityCode" maxlength="64" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" :title="t('inventory.warehousePage.editWarehouse')" width="480px">
      <el-form label-width="120px">
        <el-form-item :label="t('inventory.warehousePage.warehouseCode')">
          <el-input :model-value="editingWarehouse?.warehouseCode ?? ''" disabled />
        </el-form-item>
        <el-form-item :label="t('inventory.warehousePage.warehouseName')" required>
          <el-input v-model="editForm.warehouseName" maxlength="200" />
        </el-form-item>
        <el-form-item :label="t('inventory.warehousePage.status')">
          <el-select v-model="editForm.status" style="width: 100%">
            <el-option :label="t('inventory.warehousePage.statusEnabled')" :value="1" />
            <el-option :label="t('inventory.warehousePage.statusDisabled')" :value="0" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitEdit">{{ t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="locationDrawerVisible"
      :title="`${t('inventory.warehousePage.locationsTitle')} - ${activeWarehouse?.warehouseCode ?? ''}`"
      size="520px"
    >
      <el-form
        v-permission="'inventory:warehouse:manage'"
        inline
        class="location-form"
        @submit.prevent="submitLocation"
      >
        <el-form-item :label="t('inventory.warehousePage.locationCode')">
          <el-input v-model="locationForm.locationCode" maxlength="64" style="width: 140px" />
        </el-form-item>
        <el-form-item :label="t('inventory.warehousePage.locationName')">
          <el-input v-model="locationForm.locationName" maxlength="200" style="width: 160px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="locationSubmitting">
            {{ t('inventory.warehousePage.addLocation') }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="locationsLoading" :data="locations" border stripe>
        <el-table-column prop="locationCode" :label="t('inventory.warehousePage.locationCode')" min-width="140" />
        <el-table-column prop="locationName" :label="t('inventory.warehousePage.locationName')" min-width="180" />
        <el-table-column :label="t('inventory.warehousePage.status')" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? t('inventory.warehousePage.statusEnabled') : t('inventory.warehousePage.statusDisabled') }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<style scoped lang="scss">
.inventory-warehouse-page {
  display: grid;
  gap: 16px;
}

.pagination-row {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.location-form {
  margin-bottom: 12px;
}
</style>
