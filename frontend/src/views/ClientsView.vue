<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { http, query } from '../api/http'
import type { Client, Page } from '../api/types'
import { fmtDate, fmtPhone } from '../utils/format'
import { useToast } from '../stores/toast'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'

const toast = useToast()
const router = useRouter()
const q = ref('')
const page = ref(0)
const data = ref<Page<Client>>({ items: [], page: 0, size: 30, total: 0 })
const creating = ref(false)
const form = reactive({ fullName: '', phone: '', email: '', city: '' })

async function load() {
  data.value = await http.get<Page<Client>>('/api/clients' + query({ q: q.value, page: page.value }))
}
async function create() {
  try {
    const c = await http.post<Client>('/api/clients', { ...form, email: form.email || undefined })
    router.push(`/clients/${c.id}`)
  } catch (e) { toast.error(e) }
}
let timer: number | undefined
function searchLater() { clearTimeout(timer); timer = window.setTimeout(() => { page.value = 0; load() }, 300) }
onMounted(load)
</script>

<template>
  <div class="row"><h1>Клиенты</h1><span class="spacer" /><button class="primary" @click="creating = true">+ Клиент</button></div>
  <div class="card">
    <input v-model="q" placeholder="Имя, телефон в любом формате или email" @input="searchLater" style="width: 100%; margin-bottom: 12px" />
    <table>
      <thead><tr><th>Клиент</th><th>Телефон</th><th>Город</th><th>Филиал</th><th>С нами с</th></tr></thead>
      <tr v-for="c in data.items" :key="c.id" class="clickable" @click="router.push(`/clients/${c.id}`)">
        <td><b>{{ c.fullName }}</b><div class="muted">{{ c.email }}</div></td>
        <td class="mono">{{ fmtPhone(c.phone) }}</td><td>{{ c.city ?? '—' }}</td><td>{{ c.branchName ?? '—' }}</td>
        <td class="muted">{{ fmtDate(c.createdAt) }}</td>
      </tr>
    </table>
    <div v-if="!data.items.length" class="empty">Никого не нашли</div>
    <Pager :page="data.page" :size="data.size" :total="data.total" @go="p => { page = p; load() }" />
  </div>

  <Modal v-if="creating" title="Новый клиент" @close="creating = false">
    <div class="grid" style="grid-template-columns: 1fr 1fr">
      <label class="field">Имя<input v-model="form.fullName" /></label>
      <label class="field">Телефон<input v-model="form.phone" /></label>
      <label class="field">Email<input v-model="form.email" /></label>
      <label class="field">Город<input v-model="form.city" /></label>
    </div>
    <div class="row" style="justify-content: flex-end; margin-top: 16px">
      <button @click="creating = false">Отмена</button>
      <button class="primary" :disabled="!form.fullName || !form.phone" @click="create">Создать</button>
    </div>
  </Modal>
</template>
