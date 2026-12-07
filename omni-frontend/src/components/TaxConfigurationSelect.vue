<script setup lang="ts">
import type { TaxConfiguration } from '@/api/tax'

defineProps<{ configurations: TaxConfiguration[] }>()
const selected = defineModel<string>()
</script>

<template>
  <el-select v-model="selected" filterable clearable :placeholder="$t('financeTax.selection')">
    <el-option
      v-for="version in configurations" :key="version.id" :value="version.id"
      :label="`${version.invoiceType} · ${version.taxCode} · ${version.externalVersion}`"
    />
  </el-select>
</template>
