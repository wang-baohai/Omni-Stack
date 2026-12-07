<script setup lang="ts">
import type { TaxSnapshot } from '@/api/tax'

defineProps<{ snapshot?: TaxSnapshot | null }>()
</script>

<template>
  <div v-if="snapshot">
    <div>{{ snapshot.configuration.taxCode }} · {{ snapshot.configuration.externalVersion }}</div>
    <div>{{ $t('financeTax.net') }} {{ snapshot.netAmount }}</div>
    <div>{{ $t('financeTax.estimatedTax') }} {{ snapshot.estimatedTaxAmount }}</div>
    <div>{{ $t('financeTax.gross') }} {{ snapshot.grossAmount }}</div>
  </div>
  <span v-else>—</span>
</template>
