<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { http, query } from '../api/http'
import type { Page, Product, SyncRun } from '../api/types'
import { fmtDate, fmtMoney } from '../utils/format'
import { useAuth } from '../stores/auth'
import { useToast } from '../stores/toast'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'

const auth = useAuth()
const toast = useToast()
const q = ref('')
const page = ref(0)
const onlyActive = ref(true)
const data = ref<Page<Product>>({ items: [], page: 0, size: 50, total: 0 })
const editing = ref<Partial<Product> | null>(null)

async function load() {
  data.value = await http.get<Page<Product>>('/api/products' + query({ q: q.value, page: page.value, onlyActive: onlyActive.value }))
}
async function save() {
  const p = editing.value!
  try {
    if (p.id) await http.put(`/api/products/${p.id}`, p)
    else await http.post('/api/products', p)
    editing.value = null
    toast.show('Сохранено')
    await load()
  } catch (e) { toast.error(e) }
}
// ---------- Обмен с 1С (integration-service) ----------
const runs = ref<SyncRun[]>([])
const busy = ref('')
const kindLabel: Record<string, string> = { ONEC_CATALOG: 'Каталог и цены из 1С', ONEC_STOCK: 'Остатки из 1С', SITE_RECONCILE: 'Заказы и заявки сайта' }
async function loadRuns() {
  try { runs.value = await http.get<SyncRun[]>('/api/exchange/runs?limit=8') } catch { runs.value = [] }
}
async function runSync(path: string, label: string) {
  busy.value = path
  try {
    await http.post(path)
    toast.show(`${label}: готово`)
    await Promise.all([load(), loadRuns()])
  } catch (e) { toast.error(e); await loadRuns() } finally { busy.value = '' }
}
const stats = (r: SyncRun) => {
  if (!r.stats) return ''
  const s = JSON.parse(r.stats) as Record<string, unknown>
  const names: Record<string, string> = { from1c: 'из 1С', created: 'новых', updated: 'изменено', deactivated: 'снято', unchanged: 'без изменений', inStock: 'в наличии', rowsRead: 'строк', crmProducts: 'товаров' }
  return Object.entries(s).filter(([k]) => names[k]).map(([k, v]) => `${names[k]} ${v}`).join(', ')
}
async function exclude(p: Product, excluded: boolean) {
  try {
    await http.post('/api/exchange/1c/exclude', { guids: [p.externalId], excluded })
    toast.show(excluded ? 'Убрано из каталога' : 'Возвращено в каталог')
    await load()
  } catch (e) { toast.error(e) }
}
const stockLabel = (p: Product) => (p.stock == null ? '—' : Number(p.stock) > 0 ? `${Number(p.stock)} ${p.unit}` : 'нет')

let timer: number | undefined
function searchLater() { clearTimeout(timer); timer = window.setTimeout(() => { page.value = 0; load() }, 300) }
onMounted(() => { load(); if (auth.can('PRODUCTS')) loadRuns() })
</script>

<template>
  <div class="row"><h1>Каталог</h1><span class="spacer" />
    <button v-if="auth.isHead" class="primary" @click="editing = { unit: 'шт', active: true }">+ Товар</button></div>
  <div v-if="runs.length || auth.user?.roleCode === 'ADMIN'" class="card" style="margin-bottom: 16px">
    <div class="row">
      <h2 style="margin: 0">Обмен с 1С</h2><span class="spacer" />
      <template v-if="auth.user?.roleCode === 'ADMIN'">
        <button class="small" :disabled="!!busy" @click="runSync('/api/exchange/1c/catalog/sync', 'Каталог')">{{ busy.includes('catalog') ? 'Загружаю…' : 'Обновить каталог и цены' }}</button>
        <button class="small" :disabled="!!busy" @click="runSync('/api/exchange/1c/stock/sync', 'Остатки')">{{ busy.includes('stock') ? 'Загружаю…' : 'Обновить остатки' }}</button>
      </template>
    </div>
    <p class="muted" style="margin: 6px 0 10px">Номенклатура, розничные цены и остатки складов Алматы (Братская, Промбаза) — из базы 1С головного офиса.</p>
    <table v-if="runs.length">
      <tr v-for="r in runs" :key="r.id">
        <td class="muted">{{ fmtDate(r.startedAt) }}</td><td>{{ kindLabel[r.kind] ?? r.kind }}</td>
        <td><span class="badge" :class="r.status.toLowerCase()">{{ r.status === 'OK' ? 'готово' : r.status === 'FAILED' ? 'ошибка' : 'идёт' }}</span></td>
        <td class="muted">{{ r.status === 'FAILED' ? r.error : stats(r) }}</td>
      </tr>
    </table>
  </div>

  <div class="card">
    <div class="row" style="margin-bottom: 12px">
      <input v-model="q" placeholder="Название или артикул" @input="searchLater" style="flex: 1" />
      <label class="row"><input type="checkbox" v-model="onlyActive" @change="load" /> Только в продаже</label>
    </div>
    <table>
      <thead><tr><th>Артикул</th><th>Название</th><th>Раздел</th><th>Цена</th><th>Остаток</th><th /></tr></thead>
      <tr v-for="p in data.items" :key="p.id" :class="{ off: !p.active }">
        <td class="mono">{{ p.sku }}</td>
        <td>{{ p.name }}<span v-if="p.externalId" class="badge onec" title="Товар из 1С: название и цену меняют в 1С">1С</span></td>
        <td class="muted">{{ p.groupName ?? '—' }}</td>
        <td><b>{{ fmtMoney(p.price) }}</b></td>
        <td :class="{ muted: !p.stock }" :title="p.stockAt ? 'на ' + fmtDate(p.stockAt) : ''">{{ stockLabel(p) }}</td>
        <td>
          <button v-if="auth.isHead && !p.externalId" class="small" @click="editing = { ...p }">Изменить</button>
          <button v-if="auth.isHead && p.externalId" class="small" :title="p.active ? 'Не показывать в каталоге (в 1С позиция остаётся)' : ''"
            @click="exclude(p, p.active)">{{ p.active ? 'Убрать' : 'Вернуть' }}</button>
        </td>
      </tr>
    </table>
    <div v-if="!data.items.length" class="empty">Товаров нет</div>
    <Pager :page="data.page" :size="data.size" :total="data.total" @go="p => { page = p; load() }" />
  </div>

  <Modal v-if="editing" :title="editing.id ? 'Товар' : 'Новый товар'" @close="editing = null">
    <div class="grid" style="grid-template-columns: 1fr 1fr">
      <label class="field">Артикул<input v-model="editing.sku" :disabled="!!editing.id" /></label>
      <label class="field">Цена, ₸<input v-model.number="editing.price" type="number" min="0" /></label>
      <label class="field" style="grid-column: 1 / -1">Название<input v-model="editing.name" /></label>
      <label class="field">Единица<input v-model="editing.unit" /></label>
      <label class="row" style="align-self: end"><input type="checkbox" v-model="editing.active" /> В продаже</label>
    </div>
    <div class="row" style="justify-content: flex-end; margin-top: 16px">
      <button @click="editing = null">Отмена</button>
      <button class="primary" :disabled="!editing.sku || !editing.name" @click="save">Сохранить</button>
    </div>
  </Modal>
</template>

<style scoped>
tr.off td { color: var(--muted); }
.badge.onec { background: #fef3c7; color: var(--warn); margin-left: 6px; font-size: 11px; }
.badge.ok { background: #dcfce7; color: var(--ok); }
.badge.failed { background: var(--brand-soft); color: var(--brand); }
.badge.running { background: #dbeafe; color: var(--info); }
</style>
