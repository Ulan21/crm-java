<script setup lang="ts">
import { computed } from 'vue'
import { leadStatusLabel, orderStatusLabel } from '../utils/format'
import type { LeadStatus, OrderStatus } from '../api/types'

const props = defineProps<{ status: OrderStatus | LeadStatus; kind?: 'order' | 'lead' }>()
const colors: Record<string, [string, string]> = {
  NEW: ['#dbeafe', '#1d4ed8'], PROCESSING: ['#fef3c7', '#b45309'], AWAITING_PAYMENT: ['#fde68a', '#92400e'],
  ASSEMBLING: ['#e0e7ff', '#4338ca'], SHIPPING: ['#cffafe', '#0e7490'], DONE: ['#dcfce7', '#15803d'],
  CANCELLED: ['#f3f4f6', '#6b7280'], IN_WORK: ['#fef3c7', '#b45309'], CONVERTED: ['#dcfce7', '#15803d'],
  REJECTED: ['#f3f4f6', '#6b7280'],
}
const label = computed(() =>
  props.kind === 'lead' ? leadStatusLabel[props.status as LeadStatus] : orderStatusLabel[props.status as OrderStatus])
const style = computed(() => {
  const [bg, fg] = colors[props.status] ?? ['#f3f4f6', '#374151']
  return { background: bg, color: fg }
})
</script>

<template><span class="badge" :style="style">{{ label }}</span></template>
