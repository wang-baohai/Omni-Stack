<script setup lang="ts">
/**
 * 3 段式航空运单号输入组件（3 位前缀 - 7 位流水号 - 1 位 Mod7 校验位）。
 * 支持直接粘贴 `112-1000-0012` / `112 10000012` / `10000012` 等格式自动清洗拆分，并实时校验 Mod7。
 */
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { isValidAwbMod7 } from '@/composables/useCargoValidation'
import { computeAwbMod7CheckDigit, parseAwbPaste } from '@/utils/awb-input'

const props = withDefaults(
  defineProps<{
    awbPrefix: string
    awbNo: string
    disabled?: boolean
  }>(),
  {
    disabled: false,
  },
)

const emit = defineEmits<{
  'update:awbPrefix': [value: string]
  'update:awbNo': [value: string]
}>()

const { t } = useI18n()

const prefixPart = ref(props.awbPrefix || '112')
const serialPart = ref((props.awbNo || '').slice(0, 7))
const checkPart = ref((props.awbNo || '').slice(7, 8))

watch(
  () => props.awbPrefix,
  (val) => {
    const clean = (val || '').replace(/\D/g, '').slice(0, 3)
    if (clean !== prefixPart.value) prefixPart.value = clean
  },
)

watch(
  () => props.awbNo,
  (val) => {
    const clean = (val || '').replace(/\D/g, '').slice(0, 8)
    const nextSerial = clean.slice(0, 7)
    const nextCheck = clean.slice(7, 8)
    if (nextSerial !== serialPart.value) serialPart.value = nextSerial
    if (nextCheck !== checkPart.value) checkPart.value = nextCheck
  },
)

const fullAwbNo = computed(() => `${serialPart.value}${checkPart.value}`)
const mod7State = computed<'empty' | 'valid' | 'invalid'>(() => {
  if (!fullAwbNo.value) return 'empty'
  if (fullAwbNo.value.length < 8) return 'invalid'
  return isValidAwbMod7(fullAwbNo.value) ? 'valid' : 'invalid'
})

function syncEmit() {
  emit('update:awbPrefix', prefixPart.value)
  emit('update:awbNo', fullAwbNo.value)
}

function handlePrefixInput(val: string) {
  prefixPart.value = val.replace(/\D/g, '').slice(0, 3)
  syncEmit()
}

function handleSerialInput(val: string) {
  const digits = val.replace(/\D/g, '').slice(0, 7)
  serialPart.value = digits
  if (digits.length === 7 && !checkPart.value) {
    checkPart.value = computeAwbMod7CheckDigit(digits) ?? ''
  }
  syncEmit()
}

function handleCheckInput(val: string) {
  checkPart.value = val.replace(/\D/g, '').slice(0, 1)
  syncEmit()
}

function handlePaste(event: ClipboardEvent) {
  const raw = event.clipboardData?.getData('text')
  if (!raw) return
  const digits = raw.replace(/\D/g, '')
  if (digits.length >= 7) {
    event.preventDefault()
    const parsed = parseAwbPaste(raw, prefixPart.value || '112')
    prefixPart.value = parsed.prefix
    serialPart.value = parsed.serial7
    checkPart.value = parsed.checkDigit
    syncEmit()
  }
}
</script>

<template>
  <div class="awb-three-part" @paste="handlePaste">
    <el-input
      :model-value="prefixPart"
      :disabled="disabled"
      maxlength="3"
      placeholder="112"
      class="awb-three-part__prefix"
      @update:model-value="handlePrefixInput"
    />
    <span class="awb-three-part__sep">-</span>
    <el-input
      :model-value="serialPart"
      :disabled="disabled"
      maxlength="7"
      placeholder="1000001"
      class="awb-three-part__serial"
      @update:model-value="handleSerialInput"
    />
    <span class="awb-three-part__sep">-</span>
    <el-input
      :model-value="checkPart"
      :disabled="disabled"
      maxlength="1"
      placeholder="2"
      class="awb-three-part__check"
      @update:model-value="handleCheckInput"
    />
    <el-tag
      v-if="mod7State !== 'empty'"
      :type="mod7State === 'valid' ? 'success' : 'danger'"
      size="small"
      effect="plain"
    >
      {{ mod7State === 'valid' ? t('cargo.pricing.mod7Ok') : t('cargo.pricing.mod7Fail') }}
    </el-tag>
  </div>
</template>

<style scoped>
.awb-three-part {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.awb-three-part__prefix {
  width: 68px;
}
.awb-three-part__serial {
  width: 112px;
}
.awb-three-part__check {
  width: 48px;
}
.awb-three-part__sep {
  color: var(--el-text-color-secondary);
  font-weight: 600;
}
</style>
