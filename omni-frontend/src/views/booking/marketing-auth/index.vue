<script setup lang="ts">
/** 营销域航线权限与舱控主数据配置页（营销部、营业部、航线控制权、特货分组、BUP 授权）。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createAirRouteControl,
  createLicenseAgreement,
  createMarketingDept,
  createSplGroup,
  listAirRouteControls,
  listLicenseAgreements,
  listMarketingDepts,
  listMarketingOffices,
  listSplGroups,
  type AirRouteControlVO,
  type LicenseAgreementVO,
  type MarketingDeptVO,
  type MarketingOfficeVO,
  type SplGroupVO,
} from '@/api/booking-execution'

const { t } = useI18n()
const loading = ref(false)
const activeTab = ref('depts')

const depts = ref<MarketingDeptVO[]>([])
const offices = ref<MarketingOfficeVO[]>([])
const routeControls = ref<AirRouteControlVO[]>([])
const splGroups = ref<SplGroupVO[]>([])
const licenses = ref<LicenseAgreementVO[]>([])

const deptDialog = ref(false)
const deptForm = reactive({ deptCode: '', deptName: '', status: 'ACTIVE' })

const routeDialog = ref(false)
const routeForm = reactive({ deptCode: '', depAirportCode: 'PVG', arrAirportCode: 'LAX', carrierCode: 'MU', di: 'I' })

const splDialog = ref(false)
const splForm = reactive({ groupCode: '', groupName: '', splCodes: 'PER,COL' })

const licenseDialog = ref(false)
const licenseForm = reactive({ participantCode: '', carrierCode: 'MU', depAirportCode: 'PVG', arrAirportCode: 'LAX', licenseType: 'BUP' })

async function loadAll() {
  loading.value = true
  try {
    const [d, o, r, s, l] = await Promise.all([
      listMarketingDepts(),
      listMarketingOffices(),
      listAirRouteControls(),
      listSplGroups(),
      listLicenseAgreements(),
    ])
    depts.value = d.data.data
    offices.value = o.data.data
    routeControls.value = r.data.data
    splGroups.value = s.data.data
    licenses.value = l.data.data
  } finally {
    loading.value = false
  }
}

async function submitDept() {
  await createMarketingDept({ ...deptForm })
  deptDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function submitRouteControl() {
  await createAirRouteControl({ ...routeForm })
  routeDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function submitSplGroup() {
  await createSplGroup({ ...splForm })
  splDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function submitLicense() {
  await createLicenseAgreement({ ...licenseForm })
  licenseDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.marketingAuthTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.marketingAuthDesc') }}</p>
      </div>
      <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.booking.tabMarketingOrg')" name="depts">
          <div class="cargo-toolbar">
            <el-button v-permission="'booking:marketing:write'" type="primary" @click="deptDialog = true">
              {{ t('cargo.common.create') }}
            </el-button>
          </div>
          <el-table :data="depts" stripe border>
            <el-table-column :label="t('cargo.booking.deptCode')" prop="deptCode" width="150" />
            <el-table-column :label="t('cargo.booking.deptName')" prop="deptName" min-width="200" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
          </el-table>
          <el-table :data="offices" size="small" border class="cargo-subtable">
            <el-table-column :label="t('cargo.booking.officeCode')" prop="officeCode" width="150" />
            <el-table-column :label="t('cargo.booking.officeName')" prop="officeName" min-width="180" />
            <el-table-column :label="t('cargo.booking.deptCode')" prop="deptCode" width="130" />
            <el-table-column :label="t('cargo.flight.airportCode')" prop="airportCode" width="100" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabRouteControl')" name="routes">
          <div class="cargo-toolbar">
            <el-button v-permission="'booking:marketing:write'" type="primary" @click="routeDialog = true">
              {{ t('cargo.common.create') }}
            </el-button>
          </div>
          <el-table :data="routeControls" stripe border>
            <el-table-column :label="t('cargo.booking.deptCode')" prop="deptCode" width="130" />
            <el-table-column :label="t('cargo.common.carrier')" prop="carrierCode" width="85" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="95" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="95" />
            <el-table-column :label="t('cargo.common.di')" prop="di" width="85" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabSplGroup')" name="spl">
          <div class="cargo-toolbar">
            <el-button v-permission="'booking:marketing:write'" type="primary" @click="splDialog = true">
              {{ t('cargo.common.create') }}
            </el-button>
          </div>
          <el-table :data="splGroups" stripe border>
            <el-table-column :label="t('cargo.pricing.groupCode')" prop="groupCode" width="150" />
            <el-table-column :label="t('cargo.pricing.groupName')" prop="groupName" width="180" />
            <el-table-column :label="t('cargo.common.sphcd')" prop="splCodes" min-width="200" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabBupLicense')" name="licenses">
          <div class="cargo-toolbar">
            <el-button v-permission="'booking:marketing:write'" type="primary" @click="licenseDialog = true">
              {{ t('cargo.common.create') }}
            </el-button>
          </div>
          <el-table :data="licenses" stripe border>
            <el-table-column :label="t('cargo.common.agentCode')" prop="participantCode" width="150" />
            <el-table-column :label="t('cargo.common.carrier')" prop="carrierCode" width="85" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="95" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="95" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="deptDialog" :title="t('cargo.booking.tabMarketingOrg')" width="420px">
      <el-form :model="deptForm" label-width="110px">
        <el-form-item :label="t('cargo.booking.deptCode')"><el-input v-model="deptForm.deptCode" /></el-form-item>
        <el-form-item :label="t('cargo.booking.deptName')"><el-input v-model="deptForm.deptName" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deptDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitDept">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="routeDialog" :title="t('cargo.booking.tabRouteControl')" width="440px">
      <el-form :model="routeForm" label-width="110px">
        <el-form-item :label="t('cargo.booking.deptCode')"><el-input v-model="routeForm.deptCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.carrier')"><el-input v-model="routeForm.carrierCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')"><el-input v-model="routeForm.depAirportCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')"><el-input v-model="routeForm.arrAirportCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.di')"><el-input v-model="routeForm.di" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="routeDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitRouteControl">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="splDialog" :title="t('cargo.booking.tabSplGroup')" width="440px">
      <el-form :model="splForm" label-width="110px">
        <el-form-item :label="t('cargo.pricing.groupCode')"><el-input v-model="splForm.groupCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.groupName')"><el-input v-model="splForm.groupName" /></el-form-item>
        <el-form-item :label="t('cargo.common.sphcd')"><el-input v-model="splForm.splCodes" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="splDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitSplGroup">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="licenseDialog" :title="t('cargo.booking.tabBupLicense')" width="440px">
      <el-form :model="licenseForm" label-width="110px">
        <el-form-item :label="t('cargo.common.agentCode')"><el-input v-model="licenseForm.participantCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.carrier')"><el-input v-model="licenseForm.carrierCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')"><el-input v-model="licenseForm.depAirportCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')"><el-input v-model="licenseForm.arrAirportCode" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="licenseDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitLicense">{{ t('cargo.common.save') }}</el-button>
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
  margin-bottom: 12px;
}
.cargo-subtable {
  margin-top: 14px;
}
</style>
