<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { http, query } from '../api/http'
import type { Branch, Dashboard } from '../api/types'
import { fmtMoney } from '../utils/format'
import { useAuth } from '../stores/auth'
import { useToast } from '../stores/toast'
import StatusBadge from '../components/StatusBadge.vue'

const auth = useAuth()
const toast = useToast()
const today = new Date().toISOString().slice(0, 10)
const from = ref(today.slice(0, 8) + '01')
const to = ref(today)
const branchId = ref<number | ''>('')
const branches = ref<Branch[]>([])
const data = ref<Dashboard | null>(null)

const maxCount = computed(() => Math.max(1, ...(data.value?.byStatus.map(s => s.count) ?? [1])))

async function load() {
  try {
    data.value = await http.get<Dashboard>('/api/dashboard' + query({ from: from.value, to: to.value, branchId: branchId.value }))
  } catch (e) { toast.error(e) }
}
onMounted(async () => {
  branches.value = await http.get<Branch[]>('/api/branches')
  await load()
})
</script>

<template>
  <div class="row"><h1>Сводка</h1><span class="spacer" />
    <input type="date" v-model="from" @change="load" />
    <input type="date" v-model="to" @change="load" />
    <select v-if="auth.isHead" v-model="branchId" @change="load">
      <option value="">Все филиалы</option>
      <option v-for="b in branches" :key="b.id" :value="b.id">{{ b.name }}</option>
    </select>
  </div>

  <template v-if="data">
    <div class="grid cols-4">
      <div class="card stat"><div class="label">Выручка</div><div class="value">{{ fmtMoney(data.revenue) }}</div></div>
      <div class="card stat"><div class="label">Заказов</div><div class="value">{{ data.ordersTotal }}</div></div>
      <div class="card stat"><div class="label">Выполнено</div><div class="value">{{ data.ordersDone }}</div>
        <div class="muted">средний чек {{ fmtMoney(data.averageCheck) }}</div></div>
      <router-link to="/leads" class="card stat"><div class="label">Заявок в очереди</div><div class="value" :style="{ color: data.leadsInQueue ? 'var(--brand)' : '' }">{{ data.leadsInQueue }}</div></router-link>
    </div>

    <div class="grid cols-2" style="margin-top: 16px">
      <div class="card">
        <h2>Заказы по статусам</h2>
        <div v-if="!data.byStatus.length" class="empty">За период заказов нет</div>
        <div v-for="s in data.byStatus" :key="s.status" class="bar-row">
          <StatusBadge :status="s.status" />
          <div class="bar"><div :style="{ width: (s.count / maxCount) * 100 + '%' }" /></div>
          <span class="mono">{{ s.count }}</span>
          <span class="muted sum">{{ fmtMoney(s.total) }}</span>
        </div>
      </div>
      <div class="card">
        <h2>Лучшие менеджеры</h2>
        <div v-if="!data.topManagers.length" class="empty">Нет выполненных заказов</div>
        <div v-for="(m, i) in data.topManagers" :key="m.managerId" class="row top">
          <span class="place">{{ i + 1 }}</span><span>{{ m.managerName }}</span><span class="spacer" />
          <span class="muted">{{ m.doneCount }} шт.</span><b>{{ fmtMoney(m.doneTotal) }}</b>
        </div>
      </div>
    </div>
  </template>
</template>

<style scoped>
.bar-row { display: grid; grid-template-columns: 120px 1fr 40px 110px; gap: 10px; align-items: center; padding: 6px 0; }
.bar { background: var(--hover); border-radius: 6px; height: 10px; overflow: hidden; }
.bar div { background: var(--brand); height: 100%; border-radius: 6px; }
.sum { text-align: right; }
.top { padding: 8px 0; border-bottom: 1px solid var(--border); }
.place { width: 24px; height: 24px; border-radius: 50%; background: var(--brand-soft); color: var(--brand); display: grid; place-items: center; font-weight: 600; font-size: 12px; }
</style>
