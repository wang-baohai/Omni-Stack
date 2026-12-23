<script setup lang="ts">
/**
 * 关联客商群组管理：维护集团/关联群组与成员绑定关系。
 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  addPartnerGroupMember,
  createPartnerGroup,
  listPartnerGroups,
  removePartnerGroupMember,
  type EntityId,
  type PartnerGroup,
} from '@/api/partner-enterprise'

const { t } = useI18n()

const pageKey = 'master-partner-group'
const loading = ref(false)
const rows = ref<PartnerGroup[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 20, keyword: '' })

const createVisible = ref(false)
const createSaving = ref(false)
const createForm = reactive({
  groupCode: '',
  groupName: '',
  groupType: 'CORPORATE_GROUP',
  parentPartnerId: '',
})

const memberVisible = ref(false)
const memberTarget = ref<PartnerGroup | null>(null)
const memberPartnerId = ref('')

/** 加载群组分页。 */
async function load() {
  loading.value = true
  try {
    const response = await listPartnerGroups({
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
    })
    rows.value = response.data.data.records
    total.value = response.data.data.total
  } finally {
    loading.value = false
  }
}

/** 新建群组。 */
async function submitCreate() {
  if (!createForm.groupName.trim()) {
    ElMessage.warning(t('partnerMdm.groupNameRequired'))
    return
  }
  createSaving.value = true
  try {
    await createPartnerGroup({
      groupCode: createForm.groupCode.trim() || undefined,
      groupName: createForm.groupName.trim(),
      groupType: createForm.groupType,
      parentPartnerId: createForm.parentPartnerId.trim() || undefined,
      status: 1,
    })
    ElMessage.success(t('partnerMdm.groupCreated'))
    createVisible.value = false
    Object.assign(createForm, {
      groupCode: '',
      groupName: '',
      groupType: 'CORPORATE_GROUP',
      parentPartnerId: '',
    })
    await load()
  } finally {
    createSaving.value = false
  }
}

/** 打开成员维护弹窗。 */
function openMembers(row: PartnerGroup) {
  memberTarget.value = row
  memberPartnerId.value = ''
  memberVisible.value = true
}

/** 加入群组成员。 */
async function addMember() {
  const pid = memberPartnerId.value.trim()
  if (!memberTarget.value || !pid) {
    ElMessage.warning(t('partnerMdm.memberPartnerIdRequired'))
    return
  }
  await addPartnerGroupMember(memberTarget.value.id, pid)
  ElMessage.success(t('partnerMdm.memberAdded'))
  memberVisible.value = false
  await load()
}

/** 移除群组成员。 */
async function removeMember(row: PartnerGroup, partnerId: EntityId) {
  await removePartnerGroupMember(row.id, partnerId)
  ElMessage.success(t('partnerMdm.memberRemoved'))
  await load()
}

onMounted(load)
</script>

<template>
  <el-card shadow="never" :data-page-key="pageKey">
    <template #header>
      <div class="page-header">
        <span>{{ t('partnerMdm.groupTitle') }}</span>
        <el-button v-permission="'master:partner:group:manage'" type="primary" @click="createVisible = true">
          {{ t('partnerMdm.createGroup') }}
        </el-button>
      </div>
    </template>

    <el-form :inline="true" @submit.prevent>
      <el-form-item :label="t('partnerMdm.keyword')">
        <el-input
          v-model="query.keyword"
          clearable
          :placeholder="t('partnerMdm.groupSearchPlaceholder')"
          @keyup.enter="query.page = 1; void load()"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="query.page = 1; void load()">{{ t('common.search') }}</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="groupCode" :label="t('partnerMdm.groupCode')" width="160" />
      <el-table-column prop="groupName" :label="t('partnerMdm.groupName')" min-width="180" />
      <el-table-column prop="groupType" :label="t('partnerMdm.groupType')" width="160" />
      <el-table-column prop="parentPartnerId" :label="t('partnerMdm.parentPartnerId')" width="140" />
      <el-table-column :label="t('partnerMdm.members')" min-width="220">
        <template #default="{ row }">
          <el-tag v-for="member in row.members ?? []" :key="member.partnerId" size="small" class="tag-gap">
            {{ member.partnerName ?? member.partnerId }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column :label="t('common.actions')" width="160" fixed="right">
        <template #default="{ row }">
          <el-button
            v-permission="'master:partner:group:manage'"
            size="small"
            type="primary"
            link
            @click="openMembers(row)"
          >
            {{ t('partnerMdm.manageMembers') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="query.page"
      v-model:page-size="query.size"
      :total="total"
      layout="total, prev, pager, next"
      class="pager"
      @change="load"
    />

    <el-dialog v-model="createVisible" :title="t('partnerMdm.createGroup')" width="480px">
      <el-form label-width="110px">
        <el-form-item :label="t('partnerMdm.groupCode')">
          <el-input v-model="createForm.groupCode" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.groupName')" required>
          <el-input v-model="createForm.groupName" />
        </el-form-item>
        <el-form-item :label="t('partnerMdm.groupType')">
          <el-select v-model="createForm.groupType" style="width: 220px">
            <el-option :label="t('partnerMdm.groupCorporate')" value="CORPORATE_GROUP" />
            <el-option :label="t('partnerMdm.groupCreditSharing')" value="CREDIT_SHARING" />
            <el-option :label="t('partnerMdm.groupAffiliated')" value="AFFILIATED" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.parentPartnerId')">
          <el-input v-model="createForm.parentPartnerId" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="createSaving" @click="submitCreate">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="memberVisible" :title="t('partnerMdm.manageMembers')" width="560px">
      <el-form label-width="120px">
        <el-form-item :label="t('partnerMdm.groupName')">
          {{ memberTarget?.groupName }}
        </el-form-item>
        <el-form-item :label="t('partnerMdm.memberPartnerId')">
          <el-input v-model="memberPartnerId" style="width: 220px" />
          <el-button type="primary" class="member-add" @click="addMember">{{ t('partnerMdm.addMember') }}</el-button>
        </el-form-item>
        <el-form-item :label="t('partnerMdm.currentMembers')">
          <el-tag
            v-for="member in memberTarget?.members ?? []"
            :key="member.partnerId"
            closable
            class="tag-gap"
            @close="removeMember(memberTarget as PartnerGroup, member.partnerId)"
          >
            {{ member.partnerName ?? member.partnerId }}
          </el-tag>
        </el-form-item>
      </el-form>
    </el-dialog>
  </el-card>
</template>

<style scoped lang="scss">
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.tag-gap {
  margin: 0 6px 6px 0;
}

.member-add {
  margin-left: 8px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
