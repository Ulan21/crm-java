<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { http, query } from '../api/http'
import type { Notification, Page } from '../api/types'
import { fmtDate } from '../utils/format'
import { useToast } from '../stores/toast'
import Pager from '../components/Pager.vue'

/** Журнал из отдельного микросервиса notification-service (через gateway). */
const toast = useToast()
const page = ref(0)
const data = ref<Page<Notification>>({ items: [], page: 0, size: 50, total: 0 })
async function load() {
  try { data.value = await http.get<Page<Notification>>('/api/notifications' + query({ page: page.value })) }
  catch (e) { toast.error(e) }
}
onMounted(load)
</script>

<template>
  <div class="row"><h1>Уведомления</h1><span class="spacer" /><button @click="load">Обновить</button></div>
  <p class="muted">События CRM → Kafka → notification-service → Telegram. Здесь журнал отправленного.</p>
  <div class="card">
    <table>
      <thead><tr><th>Когда</th><th>Событие</th><th>Текст</th><th>Канал</th></tr></thead>
      <tr v-for="n in data.items" :key="n.id">
        <td class="muted">{{ fmtDate(n.createdAt) }}</td><td class="mono">{{ n.eventType }}</td><td>{{ n.text }}</td><td>{{ n.channel }}</td>
      </tr>
    </table>
    <div v-if="!data.items.length" class="empty">Пока ничего не отправлено</div>
    <Pager :page="data.page" :size="data.size" :total="data.total" @go="p => { page = p; load() }" />
  </div>
</template>
