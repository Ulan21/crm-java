<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { http, query } from '../api/http'
import type { Branch, DeliveryType, ItemRequest, Order, OrderStatus, OrderSummary, Page } from '../api/types'
import { channelLabel, fmtDate, fmtMoney, fmtPhone, orderStatusLabel } from '../utils/format'
import { useAuth } from '../stores/auth'
import { useToast } from '../stores/toast'
import StatusBadge from '../components/StatusBadge.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import ItemsEditor from '../components/ItemsEditor.vue'

const auth = useAuth()
const toast = useToast()
const router = useRouter()
const statuses = Object.keys(orderStatusLabel) as OrderStatus[]

const filter = reactive({ q: '', status: '' as OrderStatus | '', branchId: '' as number | '', mine: false, unassigned: false, page: 0 })
const data = ref<Page<OrderSummary>>({ items: [], page: 0, size: 30, total: 0 })
const branches = ref<Branch[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    data.value = await http.get<Page<OrderSummary>>('/api/orders' + query({
      q: filter.q, status: filter.status, branchId: filter.branchId, page: filter.page,
      managerId: filter.mine ? auth.user?.id : undefined, unassigned: filter.unassigned || undefined,
    }))
  } catch (e) { toast.error(e) } finally { loading.value = false }
}
let timer: number | undefined
function searchLater() { clearTimeout(timer); timer = window.setTimeout(() => { filter.page = 0; load() }, 300) }

// --- новый заказ ---
const creating = ref(false)
const form = reactive({ name: '', phone: '', branchId: '' as number | '', deliveryType: 'PICKUP' as DeliveryType, address: '', comment: '', items: [] as ItemRequest[] })
async function create() {
  try {
    const o = await http.post<Order>('/api/orders', {
      client: { name: form.name, phone: form.phone }, branchId: form.branchId || undefined,
      deliveryType: form.deliveryType, address: form.address, customerComment: form.comment,
      items: form.items.map(({ productId, name, price, quantity }) => ({ productId, name, price, quantity })),
    })
    toast.show(`Заказ ${o.number} создан`)
    router.push(`/orders/${o.id}`)
  } catch (e) { toast.error(e) }
}

onMounted(async () => {
  branches.value = await http.get<Branch[]>('/api/branches')
  load()
})
</script>

<template>
  <div class="row"><h1>Заказы</h1><span class="spacer" /><button class="primary" @click="creating = true">+ Новый заказ</button></div>

  <div class="card">
    <div class="row filters">
      <input v-model="filter.q" placeholder="Номер, имя или телефон" @input="searchLater" style="flex: 1; min-width: 200px" />
      <select v-model="filter.status" @change="filter.page = 0; load()">
        <option value="">Все статусы</option>
        <option v-for="s in statuses" :key="s" :value="s">{{ orderStatusLabel[s] }}</option>
      </select>
      <select v-if="auth.isHead" v-model="filter.branchId" @change="filter.page = 0; load()">
        <option value="">Все филиалы</option>
        <option v-for="b in branches" :key="b.id" :value="b.id">{{ b.name }}</option>
      </select>
      <label class="row"><input type="checkbox" v-model="filter.mine" @change="load" /> Мои</label>
      <label class="row"><input type="checkbox" v-model="filter.unassigned" @change="load" /> Свободные</label>
    </div>

    <div class="table-wrap">
      <table>
        <thead><tr><th>№</th><th>Клиент</th><th>Статус</th><th>Сумма</th><th>Менеджер</th><th>Филиал</th><th>Источник</th><th>Создан</th></tr></thead>
        <tbody>
          <tr v-for="o in data.items" :key="o.id" class="clickable" @click="router.push(`/orders/${o.id}`)">
            <td class="mono">{{ o.number }}</td>
            <td>{{ o.clientName }}<div class="muted">{{ fmtPhone(o.clientPhone) }}</div></td>
            <td><StatusBadge :status="o.status" /></td>
            <td><b>{{ fmtMoney(o.total) }}</b><div v-if="o.paid" class="paid">оплачен</div></td>
            <td>{{ o.managerName ?? '—' }}</td>
            <td>{{ o.branchName ?? '—' }}</td>
            <td>{{ channelLabel[o.source] }}</td>
            <td class="muted">{{ fmtDate(o.createdAt) }}</td>
          </tr>
        </tbody>
      </table>
      <div v-if="!loading && !data.items.length" class="empty">Заказов не найдено</div>
    </div>
    <Pager :page="data.page" :size="data.size" :total="data.total" @go="p => { filter.page = p; load() }" />
  </div>

  <Modal v-if="creating" title="Новый заказ" @close="creating = false">
    <div class="grid" style="grid-template-columns: 1fr 1fr">
      <label class="field">Имя клиента<input v-model="form.name" /></label>
      <label class="field">Телефон<input v-model="form.phone" placeholder="8 701 123 45 67" /></label>
      <label class="field">Доставка
        <select v-model="form.deliveryType"><option value="PICKUP">Самовывоз</option><option value="COURIER">Курьер</option><option value="TRANSPORT_COMPANY">Транспортная компания</option></select>
      </label>
      <label v-if="auth.isHead" class="field">Филиал
        <select v-model="form.branchId"><option value="">—</option><option v-for="b in branches" :key="b.id" :value="b.id">{{ b.name }}</option></select>
      </label>
      <label v-if="form.deliveryType !== 'PICKUP'" class="field" style="grid-column: 1 / -1">Адрес<input v-model="form.address" /></label>
    </div>
    <h2 style="margin-top: 16px">Позиции</h2>
    <ItemsEditor v-model="form.items" />
    <label class="field" style="margin-top: 12px">Комментарий клиента<textarea v-model="form.comment" rows="2" /></label>
    <div class="row" style="margin-top: 16px; justify-content: flex-end">
      <button @click="creating = false">Отмена</button>
      <button class="primary" :disabled="!form.phone || !form.items.length" @click="create">Создать заказ</button>
    </div>
  </Modal>
</template>

<style scoped>
.filters { margin-bottom: 12px; }
.paid { color: var(--ok); font-size: 12px; }
</style>
