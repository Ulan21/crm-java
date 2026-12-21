<script setup lang="ts">
import { computed, ref } from 'vue'
import { http, query } from '../api/http'
import type { ItemRequest, Page, Product } from '../api/types'
import { fmtMoney } from '../utils/format'

/** Редактор позиций: товар из каталога (с поиском) или произвольная строка. */
const items = defineModel<(ItemRequest & { label?: string })[]>({ required: true })
const q = ref('')
const found = ref<Product[]>([])

const total = computed(() => items.value.reduce((s, i) => s + (Number(i.price) || 0) * (Number(i.quantity) || 0), 0))

let timer: number | undefined
function search() {
  clearTimeout(timer)
  timer = window.setTimeout(async () => {
    found.value = q.value.length < 2 ? [] : (await http.get<Page<Product>>('/api/products' + query({ q: q.value, size: 8 }))).items
  }, 250)
}
function add(p: Product) {
  items.value.push({ productId: p.id, label: p.name, price: p.price, quantity: 1 })
  q.value = ''
  found.value = []
}
function addCustom() {
  items.value.push({ name: '', price: 0, quantity: 1 })
}
</script>

<template>
  <div>
    <div class="search">
      <input v-model="q" placeholder="Найти товар по названию или артикулу…" @input="search" style="width: 100%" />
      <div v-if="found.length" class="dropdown card">
        <div v-for="p in found" :key="p.id" class="opt" @click="add(p)">
          <span>{{ p.name }} <span class="muted mono">{{ p.sku }}</span></span><b>{{ fmtMoney(p.price) }}</b>
        </div>
      </div>
    </div>
    <table style="margin-top: 8px">
      <tr v-for="(it, i) in items" :key="i">
        <td style="width: 50%">
          <span v-if="it.productId">{{ it.label }}</span>
          <input v-else v-model="it.name" placeholder="Название (например, «Доставка»)" style="width: 100%" />
        </td>
        <td><input v-model.number="it.price" type="number" min="0" style="width: 110px" title="Цена" /></td>
        <td><input v-model.number="it.quantity" type="number" min="0.001" step="any" style="width: 70px" title="Кол-во" /></td>
        <td><button class="small danger" @click="items.splice(i, 1)">✕</button></td>
      </tr>
    </table>
    <div class="row" style="margin-top: 8px">
      <button class="small" @click="addCustom">+ Строка не из каталога</button>
      <span class="spacer" /><b>Итого: {{ fmtMoney(total) }}</b>
    </div>
  </div>
</template>

<style scoped>
.search { position: relative; }
.dropdown { position: absolute; left: 0; right: 0; top: 42px; z-index: 5; padding: 4px; }
.opt { display: flex; justify-content: space-between; gap: 12px; padding: 8px 10px; border-radius: 8px; cursor: pointer; }
.opt:hover { background: var(--hover); }
td { padding: 6px 4px; border: none; }
</style>
