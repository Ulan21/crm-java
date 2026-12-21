<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { http } from '../api/http'
import type { ItemRequest, Order, OrderStatus, Revision } from '../api/types'
import { channelLabel, deliveryLabel, fmtDate, fmtMoney, fmtPhone, orderStatusLabel } from '../utils/format'
import { useAuth } from '../stores/auth'
import { useToast } from '../stores/toast'
import StatusBadge from '../components/StatusBadge.vue'
import Timeline from '../components/Timeline.vue'
import ItemsEditor from '../components/ItemsEditor.vue'
import Modal from '../components/Modal.vue'

const props = defineProps<{ id: string }>()
const auth = useAuth()
const toast = useToast()
const router = useRouter()
const order = ref<Order | null>(null)
const tab = ref<'comments' | 'history' | 'revisions'>('comments')
const revisions = ref<Revision[]>([])
const timeline = ref<InstanceType<typeof Timeline>>()
const editingItems = ref(false)
const items = ref<(ItemRequest & { label?: string })[]>([])
const cancelReason = ref<string | null>(null)

const editable = computed(() => order.value && ['NEW', 'PROCESSING', 'AWAITING_PAYMENT'].includes(order.value.status))
const forward = computed(() => order.value?.allowedTransitions.filter(s => s !== 'CANCELLED') ?? [])
const canCancel = computed(() => order.value?.allowedTransitions.includes('CANCELLED'))

async function load() {
  order.value = await http.get<Order>(`/api/orders/${props.id}`)
  if (tab.value === 'revisions') await loadRevisions()
  timeline.value?.load()
}
async function loadRevisions() {
  revisions.value = (await http.get<Revision[]>(`/api/orders/${props.id}/revisions`)).reverse()
}
/** expectedVersion — защита от одновременной правки: если заказ уже изменили, сервер ответит 409. */
async function act(fn: () => Promise<Order>, ok?: string) {
  try {
    order.value = await fn()
    if (ok) toast.show(ok)
    timeline.value?.load()
    if (tab.value === 'revisions') await loadRevisions()
  } catch (e) {
    toast.error(e)
    await load()
  }
}
const move = (status: OrderStatus, reason?: string) =>
  act(() => http.post<Order>(`/api/orders/${props.id}/status`, { status, reason, expectedVersion: order.value!.version }),
    `Статус: ${orderStatusLabel[status]}`)
const setPaid = (paid: boolean) => act(() => http.post<Order>(`/api/orders/${props.id}/paid`, { paid }))
const takeMine = () => act(() => http.post<Order>(`/api/orders/${props.id}/assign`, { managerId: auth.user!.id }), 'Заказ ваш')

function startEditItems() {
  items.value = order.value!.items.map(i => ({ productId: i.productId, label: i.name, name: i.name, price: i.price, quantity: i.quantity }))
  editingItems.value = true
}
async function saveItems() {
  await act(() => http.put<Order>(`/api/orders/${props.id}/items`, {
    items: items.value.map(({ productId, name, price, quantity }) => ({ productId, name: productId ? undefined : name, price, quantity })),
    expectedVersion: order.value!.version,
  }), 'Состав сохранён')
  editingItems.value = false
}
async function remove() {
  try {
    await http.del(`/api/orders/${props.id}`)
    toast.show('Заказ перенесён в корзину')
    router.push('/orders')
  } catch (e) { toast.error(e) }
}
async function openTab(t: typeof tab.value) {
  tab.value = t
  if (t === 'revisions') await loadRevisions()
}

onMounted(() => load().catch(e => { toast.error(e); router.push('/orders') }))
</script>

<template>
  <template v-if="order">
    <div class="row">
      <router-link to="/orders" class="muted">← Заказы</router-link>
    </div>
    <div class="row head">
      <h1 class="mono">{{ order.number }}</h1>
      <StatusBadge :status="order.status" />
      <span v-if="order.paid" class="badge paid">Оплачен</span>
      <span class="spacer" />
      <button v-for="s in forward" :key="s" class="primary" @click="move(s)">→ {{ orderStatusLabel[s] }}</button>
      <button v-if="canCancel" class="danger" @click="cancelReason = ''">Отменить</button>
    </div>

    <div class="grid cols-2">
      <div class="grid" style="align-content: start">
        <div class="card">
          <div class="row"><h2>Состав</h2><span class="spacer" />
            <button v-if="editable && !editingItems" class="small" @click="startEditItems">Изменить</button>
          </div>
          <template v-if="!editingItems">
            <table>
              <thead><tr><th>Позиция</th><th>Цена</th><th>Кол-во</th><th>Сумма</th></tr></thead>
              <tr v-for="i in order.items" :key="i.id">
                <td>{{ i.name }}</td><td>{{ fmtMoney(i.price) }}</td><td>{{ i.quantity }}</td><td><b>{{ fmtMoney(i.lineTotal) }}</b></td>
              </tr>
            </table>
            <div class="row total"><span class="spacer" />Итого <b>{{ fmtMoney(order.total) }}</b></div>
          </template>
          <template v-else>
            <ItemsEditor v-model="items" />
            <div class="row" style="justify-content: flex-end; margin-top: 10px">
              <button @click="editingItems = false">Отмена</button>
              <button class="primary" :disabled="!items.length" @click="saveItems">Сохранить</button>
            </div>
          </template>
        </div>

        <div class="card">
          <div class="row tabs">
            <button :class="{ on: tab === 'comments' }" @click="openTab('comments')">Комментарии</button>
            <button :class="{ on: tab === 'history' }" @click="openTab('history')">Журнал</button>
            <button :class="{ on: tab === 'revisions' }" @click="openTab('revisions')">Версии</button>
          </div>
          <Timeline v-if="tab !== 'revisions'" ref="timeline" type="orders" :id="order.id" :tab="tab" />
          <div v-else>
            <div class="muted" style="margin-bottom: 8px">Hibernate Envers: заказ целиком на каждой версии</div>
            <div v-for="r in revisions" :key="r.revision" class="rev">
              <div class="row">
                <span class="mono">#{{ r.revision }}</span><b>{{ fmtDate(r.at) }}</b>
                <span class="muted">{{ r.authorName ?? 'сайт / система' }}</span>
                <span class="spacer" /><StatusBadge :status="r.snapshot.status" /><b>{{ fmtMoney(r.snapshot.total) }}</b>
              </div>
              <ul><li v-for="c in r.changes" :key="c">{{ c }}</li></ul>
            </div>
          </div>
        </div>
      </div>

      <div class="grid" style="align-content: start">
        <div class="card">
          <h2>Клиент</h2>
          <router-link :to="`/clients/${order.clientId}`"><b>{{ order.clientName }}</b></router-link>
          <div class="muted">{{ fmtPhone(order.clientPhone) }}</div>
        </div>
        <div class="card info">
          <div><span class="muted">Ответственный</span>{{ order.managerName ?? '—' }}
            <button v-if="!order.managerId" class="small" @click="takeMine">Взять себе</button></div>
          <div><span class="muted">Филиал</span>{{ order.branchName ?? '—' }}</div>
          <div><span class="muted">Источник</span>{{ channelLabel[order.source] }}</div>
          <div><span class="muted">Доставка</span>{{ deliveryLabel[order.deliveryType] }}</div>
          <div v-if="order.address"><span class="muted">Адрес</span>{{ order.address }}</div>
          <div v-if="order.customerComment"><span class="muted">Комментарий клиента</span>{{ order.customerComment }}</div>
          <div><span class="muted">Создан</span>{{ fmtDate(order.createdAt) }}</div>
          <div><span class="muted">Оплата</span>
            <label class="row"><input type="checkbox" :checked="order.paid" :disabled="order.status === 'CANCELLED'"
              @change="setPaid(($event.target as HTMLInputElement).checked)" /> оплачен</label></div>
        </div>
        <button v-if="auth.can('TRASH')" class="danger" @click="remove">В корзину</button>
      </div>
    </div>

    <Modal v-if="cancelReason !== null" title="Отмена заказа" @close="cancelReason = null">
      <label class="field">Причина<input v-model="cancelReason" placeholder="Клиент передумал…" /></label>
      <div class="row" style="justify-content: flex-end; margin-top: 16px">
        <button @click="cancelReason = null">Назад</button>
        <button class="primary" @click="move('CANCELLED', cancelReason!); cancelReason = null">Отменить заказ</button>
      </div>
    </Modal>
  </template>
</template>

<style scoped>
.head { margin: 8px 0 16px; }
.head h1 { margin: 0; font-size: 22px; }
.paid { background: #dcfce7; color: #15803d; }
.total { padding-top: 12px; gap: 12px; font-size: 16px; }
.info > div { display: flex; flex-direction: column; gap: 2px; padding: 6px 0; border-bottom: 1px solid var(--border); }
.info > div:last-child { border: none; }
.info .muted { font-size: 12px; }
.tabs { margin-bottom: 12px; gap: 4px; }
.tabs button { border: none; background: none; color: var(--muted); }
.tabs button.on { background: var(--brand-soft); color: var(--brand); }
.rev { padding: 10px 0; border-bottom: 1px solid var(--border); }
.rev ul { margin: 6px 0 0; padding-left: 20px; color: var(--muted); }
</style>
