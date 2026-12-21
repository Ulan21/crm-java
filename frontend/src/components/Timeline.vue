<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { http } from '../api/http'
import type { Comment, HistoryEntry } from '../api/types'
import { fmtDate, historyLabel } from '../utils/format'
import { useToast } from '../stores/toast'

/** Комментарии и журнал действий: /api/{orders|leads|clients}/{id}/... */
const props = defineProps<{ type: 'orders' | 'leads' | 'clients'; id: number | string; tab: 'comments' | 'history' }>()
const toast = useToast()
const comments = ref<Comment[]>([])
const history = ref<HistoryEntry[]>([])
const text = ref('')

async function load() {
  const base = `/api/${props.type}/${props.id}`
  ;[comments.value, history.value] = await Promise.all([
    http.get<Comment[]>(`${base}/comments`), http.get<HistoryEntry[]>(`${base}/history`),
  ])
}
async function send() {
  if (!text.value.trim()) return
  try {
    await http.post(`/api/${props.type}/${props.id}/comments`, { text: text.value })
    text.value = ''
    await load()
  } catch (e) { toast.error(e) }
}
defineExpose({ load })
onMounted(load)
</script>

<template>
  <div v-if="tab === 'comments'">
    <div v-if="!comments.length" class="muted" style="padding: 8px 0">Комментариев пока нет</div>
    <div v-for="c in comments" :key="c.id" class="item">
      <div class="row"><b>{{ c.authorName }}</b><span class="muted">{{ fmtDate(c.createdAt) }}</span></div>
      <div>{{ c.text }}</div>
    </div>
    <form class="row" style="margin-top: 10px" @submit.prevent="send">
      <input v-model="text" placeholder="Комментарий…" style="flex: 1" />
      <button class="primary" :disabled="!text.trim()">Отправить</button>
    </form>
  </div>
  <div v-else>
    <div v-for="h in history" :key="h.id" class="item row">
      <span class="muted mono">{{ fmtDate(h.createdAt) }}</span>
      <b>{{ historyLabel[h.action] ?? h.action }}</b>
      <span>{{ h.details }}</span>
    </div>
  </div>
</template>

<style scoped>
.item { padding: 8px 0; border-bottom: 1px solid var(--border); }
</style>
