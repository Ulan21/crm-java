<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { http, query } from '../api/http'
import type { ItemRequest, Lead, LeadStatus, Page } from '../api/types'
import { channelLabel, fmtDate, fmtPhone, leadStatusLabel } from '../utils/format'
import { useAuth } from '../stores/auth'
import { useToast } from '../stores/toast'
import StatusBadge from '../components/StatusBadge.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import ItemsEditor from '../components/ItemsEditor.vue'
import Timeline from '../components/Timeline.vue'

const auth = useAuth()
const toast = useToast()
const router = useRouter()
const queue = ref(0)
const view = ref<'mine' | 'all'>('mine')
const status = ref<LeadStatus | ''>('')
const q = ref('')
const page = ref(0)
const data = ref<Page<Lead>>({ items: [], page: 0, size: 30, total: 0 })
const open = ref<Lead | null>(null)
const items = ref<ItemRequest[]>([])
const reason = ref('')
const mode = ref<'view' | 'convert' | 'reject'>('view')
const creating = ref(false)
const form = reactive({ name: '', phone: '', productName: '', message: '' })

async function load() {
  const [qi, list] = await Promise.all([
    http.get<{ waiting: number }>('/api/leads/queue'),
    http.get<Page<Lead>>('/api/leads' + query({
      mine: view.value === 'mine' || undefined, status: view.value === 'mine' ? 'IN_WORK' : status.value, q: q.value, page: page.value,
    })),
  ])
  queue.value = qi.waiting
  data.value = list
}
async function takeNext() {
  try {
    const lead = await http.post<Lead | undefined>('/api/leads/queue/next')
    if (!lead) { toast.show('Очередь пуста'); return }
    toast.show(`Заявка от ${lead.name ?? fmtPhone(lead.phone)} — ваша`)
    view.value = 'mine'
    await load()
    show(lead)
  } catch (e) { toast.error(e) }
}
function show(l: Lead) { open.value = l; mode.value = 'view'; items.value = []; reason.value = '' }
async function act(path: string, body?: unknown, ok?: string) {
  try {
    open.value = await http.post<Lead>(`/api/leads/${open.value!.id}/${path}`, body)
    if (ok) toast.show(ok)
    mode.value = 'view'
    await load()
  } catch (e) { toast.error(e) }
}
async function create() {
  try {
    await http.post('/api/leads', { ...form, source: 'PHONE' })
    creating.value = false
    Object.assign(form, { name: '', phone: '', productName: '', message: '' })
    toast.show('Заявка добавлена в очередь')
    await load()
  } catch (e) { toast.error(e) }
}
const mine = (l: Lead) => l.managerId === auth.user?.id || auth.isHead

let timer: number | undefined
function searchLater() { clearTimeout(timer); timer = window.setTimeout(() => { page.value = 0; load() }, 300) }
onMounted(load)
</script>

<template>
  <div class="row"><h1>Заявки</h1><span class="spacer" /><button @click="creating = true">+ Заявка со звонка</button></div>

  <div class="card queue row">
    <div>
      <div class="muted">В очереди вашего филиала</div>
      <div class="count">{{ queue }}</div>
    </div>
    <span class="spacer" />
    <button class="primary big" :disabled="!queue" @click="takeNext">Взять следующую</button>
  </div>

  <div class="card" style="margin-top: 16px">
    <div class="row" style="margin-bottom: 12px">
      <div class="row tabs">
        <button :class="{ on: view === 'mine' }" @click="view = 'mine'; page = 0; load()">Мои в работе</button>
        <button :class="{ on: view === 'all' }" @click="view = 'all'; page = 0; load()">Все</button>
      </div>
      <template v-if="view === 'all'">
        <input v-model="q" placeholder="Имя или телефон" @input="searchLater" />
        <select v-model="status" @change="page = 0; load()">
          <option value="">Все статусы</option>
          <option v-for="(label, s) in leadStatusLabel" :key="s" :value="s">{{ label }}</option>
        </select>
      </template>
    </div>
    <table>
      <thead><tr><th>Клиент</th><th>Интерес</th><th>Статус</th><th>Менеджер</th><th>Источник</th><th>Пришла</th></tr></thead>
      <tr v-for="l in data.items" :key="l.id" class="clickable" @click="show(l)">
        <td>{{ l.name ?? 'Без имени' }}<div class="muted">{{ fmtPhone(l.phone) }}</div></td>
        <td>{{ l.productName ?? l.formName ?? '—' }}</td>
        <td><StatusBadge :status="l.status" kind="lead" /></td>
        <td>{{ l.managerName ?? '—' }}</td>
        <td>{{ channelLabel[l.source] }}</td>
        <td class="muted">{{ fmtDate(l.createdAt) }}</td>
      </tr>
    </table>
    <div v-if="!data.items.length" class="empty">{{ view === 'mine' ? 'Нет заявок в работе — возьмите из очереди' : 'Заявок нет' }}</div>
    <Pager :page="data.page" :size="data.size" :total="data.total" @go="p => { page = p; load() }" />
  </div>

  <Modal v-if="open" :title="open.name ?? 'Заявка'" @close="open = null">
    <div class="row" style="margin-bottom: 12px">
      <StatusBadge :status="open.status" kind="lead" /><span class="muted">{{ fmtPhone(open.phone) }} · {{ channelLabel[open.source] }} · {{ fmtDate(open.createdAt) }}</span>
    </div>
    <div v-if="open.productName"><span class="muted">Интересует:</span> {{ open.productName }}</div>
    <div v-if="open.message" style="margin-top: 6px">{{ open.message }}</div>

    <template v-if="mode === 'view'">
      <div class="row" style="margin: 16px 0">
        <button v-if="open.status === 'NEW'" class="primary" @click="act('take', undefined, 'Взята в работу')">Взять в работу</button>
        <template v-if="open.status === 'IN_WORK' && mine(open)">
          <button class="primary" @click="mode = 'convert'">Оформить заказ</button>
          <button @click="act('release', undefined, 'Возвращена в очередь')">Вернуть в очередь</button>
        </template>
        <button v-if="(open.status === 'NEW' || open.status === 'IN_WORK') && mine(open)" class="danger" @click="mode = 'reject'">Отклонить</button>
        <button v-if="open.orderId" @click="router.push(`/orders/${open.orderId}`)">Открыть заказ →</button>
      </div>
      <Timeline type="leads" :id="open.id" tab="comments" />
    </template>
    <template v-else-if="mode === 'convert'">
      <h2 style="margin-top: 16px">Позиции заказа</h2>
      <ItemsEditor v-model="items" />
      <div class="row" style="justify-content: flex-end; margin-top: 12px">
        <button @click="mode = 'view'">Назад</button>
        <button class="primary" :disabled="!items.length" @click="act('convert', { items }, 'Заказ оформлен')">Создать заказ</button>
      </div>
    </template>
    <template v-else>
      <label class="field" style="margin-top: 16px">Причина<input v-model="reason" placeholder="Спам, дубль, передумал…" /></label>
      <div class="row" style="justify-content: flex-end; margin-top: 12px">
        <button @click="mode = 'view'">Назад</button>
        <button class="primary" :disabled="!reason.trim()" @click="act('reject', { reason }, 'Заявка отклонена')">Отклонить</button>
      </div>
    </template>
  </Modal>

  <Modal v-if="creating" title="Заявка со звонка" @close="creating = false">
    <div class="grid" style="grid-template-columns: 1fr 1fr">
      <label class="field">Имя<input v-model="form.name" /></label>
      <label class="field">Телефон<input v-model="form.phone" placeholder="8 701 123 45 67" /></label>
      <label class="field" style="grid-column: 1 / -1">Что интересует<input v-model="form.productName" /></label>
      <label class="field" style="grid-column: 1 / -1">Комментарий<textarea v-model="form.message" rows="2" /></label>
    </div>
    <div class="row" style="justify-content: flex-end; margin-top: 16px">
      <button @click="creating = false">Отмена</button>
      <button class="primary" :disabled="!form.phone" @click="create">Добавить в очередь</button>
    </div>
  </Modal>
</template>

<style scoped>
.queue .count { font-size: 32px; font-weight: 700; color: var(--brand); }
.big { padding: 12px 24px; font-size: 15px; }
.tabs { gap: 4px; }
.tabs button { border: none; background: none; color: var(--muted); }
.tabs button.on { background: var(--brand-soft); color: var(--brand); }
</style>
