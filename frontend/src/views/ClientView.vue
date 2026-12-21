<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { http, query } from '../api/http'
import type { ClientCard, OrderSummary, Page } from '../api/types'
import { fmtDate, fmtMoney, fmtPhone } from '../utils/format'
import StatusBadge from '../components/StatusBadge.vue'
import Timeline from '../components/Timeline.vue'

const props = defineProps<{ id: string }>()
const router = useRouter()
const card = ref<ClientCard | null>(null)
const orders = ref<OrderSummary[]>([])

onMounted(async () => {
  card.value = await http.get<ClientCard>(`/api/clients/${props.id}`)
  orders.value = (await http.get<Page<OrderSummary>>('/api/orders' + query({ clientId: props.id, size: 50 }))).items
})
</script>

<template>
  <template v-if="card">
    <router-link to="/clients" class="muted">← Клиенты</router-link>
    <h1 style="margin-top: 8px">{{ card.client.fullName }}</h1>
    <div class="grid cols-4">
      <div class="card stat"><div class="label">Телефон</div><div class="value mono" style="font-size: 17px">{{ fmtPhone(card.client.phone) }}</div></div>
      <div class="card stat"><div class="label">Заказов</div><div class="value">{{ card.ordersCount }}</div></div>
      <div class="card stat"><div class="label">Купил на</div><div class="value">{{ fmtMoney(card.doneTotal) }}</div></div>
      <div class="card stat"><div class="label">Последний заказ</div><div class="value" style="font-size: 17px">{{ fmtDate(card.lastOrderAt) }}</div></div>
    </div>
    <div class="grid cols-2" style="margin-top: 16px">
      <div class="card">
        <h2>Заказы</h2>
        <table>
          <tr v-for="o in orders" :key="o.id" class="clickable" @click="router.push(`/orders/${o.id}`)">
            <td class="mono">{{ o.number }}</td><td><StatusBadge :status="o.status" /></td>
            <td><b>{{ fmtMoney(o.total) }}</b></td><td class="muted">{{ fmtDate(o.createdAt) }}</td>
          </tr>
        </table>
        <div v-if="!orders.length" class="empty">Заказов нет</div>
      </div>
      <div class="card">
        <h2>Комментарии</h2>
        <Timeline type="clients" :id="props.id" tab="comments" />
      </div>
    </div>
  </template>
</template>
