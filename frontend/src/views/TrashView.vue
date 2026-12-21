<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { http } from '../api/http'
import type { Lead, OrderSummary, Page } from '../api/types'
import { fmtMoney, fmtPhone } from '../utils/format'
import { useToast } from '../stores/toast'

const toast = useToast()
const orders = ref<OrderSummary[]>([])
const leads = ref<Lead[]>([])
async function load() {
  ;[orders.value, leads.value] = await Promise.all([
    http.get<Page<OrderSummary>>('/api/trash/orders').then(p => p.items),
    http.get<Page<Lead>>('/api/trash/leads').then(p => p.items),
  ])
}
async function restore(kind: 'orders' | 'leads', id: number) {
  try { await http.post(`/api/trash/${kind}/${id}/restore`); toast.show('Восстановлено'); await load() }
  catch (e) { toast.error(e) }
}
onMounted(load)
</script>

<template>
  <h1>Корзина</h1>
  <div class="grid cols-2">
    <div class="card">
      <h2>Заказы</h2>
      <div v-for="o in orders" :key="o.id" class="row line">
        <span class="mono">{{ o.number }}</span><span>{{ o.clientName }}</span><span class="spacer" /><b>{{ fmtMoney(o.total) }}</b>
        <button class="small" @click="restore('orders', o.id)">Восстановить</button>
      </div>
      <div v-if="!orders.length" class="empty">Пусто</div>
    </div>
    <div class="card">
      <h2>Заявки</h2>
      <div v-for="l in leads" :key="l.id" class="row line">
        <span>{{ l.name ?? fmtPhone(l.phone) }}</span><span class="spacer" />
        <button class="small" @click="restore('leads', l.id)">Восстановить</button>
      </div>
      <div v-if="!leads.length" class="empty">Пусто</div>
    </div>
  </div>
</template>

<style scoped>.line { padding: 8px 0; border-bottom: 1px solid var(--border); }</style>
