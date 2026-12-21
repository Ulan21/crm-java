<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { http } from '../api/http'
import type { Branch, Manager, Role } from '../api/types'
import { fmtDate } from '../utils/format'
import { useToast } from '../stores/toast'
import Modal from '../components/Modal.vue'

const toast = useToast()
const list = ref<Manager[]>([])
const roles = ref<Role[]>([])
const branches = ref<Branch[]>([])
const creating = ref(false)
const form = reactive({ login: '', password: '', fullName: '', phone: '', roleCode: 'MANAGER', branchId: '' as number | '' })

async function load() {
  ;[list.value, roles.value, branches.value] = await Promise.all([
    http.get<Manager[]>('/api/managers'), http.get<Role[]>('/api/managers/roles'), http.get<Branch[]>('/api/branches'),
  ])
}
async function create() {
  try {
    await http.post('/api/managers', { ...form, branchId: form.branchId || undefined, phone: form.phone || undefined })
    creating.value = false
    toast.show('Сотрудник добавлен')
    await load()
  } catch (e) { toast.error(e) }
}
async function toggle(m: Manager) {
  try {
    await http.put(`/api/managers/${m.id}`, { fullName: m.fullName, phone: m.phone, branchId: m.branchId, roleCode: m.roleCode, active: !m.active })
    toast.show(m.active ? 'Доступ закрыт — все сессии сотрудника завершены' : 'Доступ открыт')
    await load()
  } catch (e) { toast.error(e) }
}
onMounted(load)
</script>

<template>
  <div class="row"><h1>Сотрудники</h1><span class="spacer" /><button class="primary" @click="creating = true">+ Сотрудник</button></div>
  <div class="card">
    <table>
      <thead><tr><th>Сотрудник</th><th>Роль</th><th>Филиал</th><th>Был в сети</th><th /></tr></thead>
      <tr v-for="m in list" :key="m.id" :class="{ off: !m.active }">
        <td><b>{{ m.fullName }}</b><div class="muted mono">{{ m.login }}</div></td>
        <td>{{ m.roleName }}</td><td>{{ m.branchName ?? 'Все' }}</td><td class="muted">{{ fmtDate(m.lastSeenAt) }}</td>
        <td><button class="small" :class="{ danger: m.active }" @click="toggle(m)">{{ m.active ? 'Отключить' : 'Включить' }}</button></td>
      </tr>
    </table>
  </div>

  <Modal v-if="creating" title="Новый сотрудник" @close="creating = false">
    <div class="grid" style="grid-template-columns: 1fr 1fr">
      <label class="field">ФИО<input v-model="form.fullName" /></label>
      <label class="field">Телефон<input v-model="form.phone" /></label>
      <label class="field">Логин<input v-model="form.login" /></label>
      <label class="field">Пароль (от 8 символов)<input v-model="form.password" type="password" /></label>
      <label class="field">Роль<select v-model="form.roleCode"><option v-for="r in roles" :key="r.code" :value="r.code">{{ r.name }}</option></select></label>
      <label class="field">Филиал<select v-model="form.branchId"><option value="">—</option><option v-for="b in branches" :key="b.id" :value="b.id">{{ b.name }}</option></select></label>
    </div>
    <div class="row" style="justify-content: flex-end; margin-top: 16px">
      <button @click="creating = false">Отмена</button>
      <button class="primary" @click="create">Добавить</button>
    </div>
  </Modal>
</template>

<style scoped>tr.off td { color: var(--muted); }</style>
