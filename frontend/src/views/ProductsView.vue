<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { http, query } from '../api/http'
import type { Page, Product } from '../api/types'
import { fmtMoney } from '../utils/format'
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
let timer: number | undefined
function searchLater() { clearTimeout(timer); timer = window.setTimeout(() => { page.value = 0; load() }, 300) }
onMounted(load)
</script>

<template>
  <div class="row"><h1>Каталог</h1><span class="spacer" />
    <button v-if="auth.isHead" class="primary" @click="editing = { unit: 'шт', active: true }">+ Товар</button></div>
  <div class="card">
    <div class="row" style="margin-bottom: 12px">
      <input v-model="q" placeholder="Название или артикул" @input="searchLater" style="flex: 1" />
      <label class="row"><input type="checkbox" v-model="onlyActive" @change="load" /> Только в продаже</label>
    </div>
    <table>
      <thead><tr><th>Артикул</th><th>Название</th><th>Цена</th><th>Ед.</th><th /></tr></thead>
      <tr v-for="p in data.items" :key="p.id" :class="{ off: !p.active }">
        <td class="mono">{{ p.sku }}</td><td>{{ p.name }}</td><td><b>{{ fmtMoney(p.price) }}</b></td><td>{{ p.unit }}</td>
        <td><button v-if="auth.isHead" class="small" @click="editing = { ...p }">Изменить</button></td>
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

<style scoped>tr.off td { color: var(--muted); }</style>
