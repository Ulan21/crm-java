<script setup lang="ts">
defineProps<{ title: string }>()
const emit = defineEmits<{ close: [] }>()
</script>

<template>
  <div class="overlay" @mousedown.self="emit('close')">
    <div class="modal card">
      <div class="row head"><h2>{{ title }}</h2><span class="spacer" /><button class="small" @click="emit('close')">✕</button></div>
      <slot />
    </div>
  </div>
</template>

<style scoped>
.overlay { position: fixed; inset: 0; background: rgba(0,0,0,.4); display: grid; place-items: center; z-index: 50; padding: 16px; }
.modal { width: min(640px, 100%); max-height: 90vh; overflow: auto; }
.head h2 { margin: 0; }
.head { margin-bottom: 16px; }
</style>
