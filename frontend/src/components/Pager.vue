<script setup lang="ts">
const props = defineProps<{ page: number; size: number; total: number }>()
const emit = defineEmits<{ go: [page: number] }>()
const pages = () => Math.max(1, Math.ceil(props.total / props.size))
</script>

<template>
  <div class="row pager" v-if="total > size">
    <button class="small" :disabled="page === 0" @click="emit('go', page - 1)">←</button>
    <span class="muted">{{ page + 1 }} из {{ pages() }}</span>
    <button class="small" :disabled="page + 1 >= pages()" @click="emit('go', page + 1)">→</button>
    <span class="muted">· всего {{ total }}</span>
  </div>
</template>

<style scoped>.pager { margin-top: 12px; }</style>
