<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuth } from './stores/auth'
import Toasts from './components/Toasts.vue'
import type { Section } from './api/types'

const auth = useAuth()
const route = useRoute()
const router = useRouter()
const dark = ref(document.documentElement.classList.contains('dark'))
const menuOpen = ref(false)

const nav: { to: string; label: string; section: Section; icon: string }[] = [
  { to: '/', label: 'Сводка', section: 'DASHBOARD', icon: 'M3 13h8V3H3zm10 8h8V11h-8zM3 21h8v-6H3zm10-18v6h8V3z' },
  { to: '/orders', label: 'Заказы', section: 'ORDERS', icon: 'M7 4h10l1 4H6zM5 8h14l-1 12H6z' },
  { to: '/leads', label: 'Заявки', section: 'LEADS', icon: 'M4 5h16v11H8l-4 4z' },
  { to: '/chats', label: 'Чаты', section: 'CHATS', icon: 'M21 12a8 8 0 0 1-11.6 7.1L4 20l1-4.6A8 8 0 1 1 21 12z' },
  { to: '/clients', label: 'Клиенты', section: 'CLIENTS', icon: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zm-8 8a8 8 0 0 1 16 0z' },
  { to: '/products', label: 'Каталог', section: 'PRODUCTS', icon: 'M4 7l8-4 8 4v10l-8 4-8-4z' },
  { to: '/managers', label: 'Сотрудники', section: 'MANAGERS', icon: 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm8 0a3 3 0 1 0 0-6M2 20a7 7 0 0 1 14 0m2 0a6 6 0 0 0-3-5' },
  { to: '/notifications', label: 'Уведомления', section: 'MANAGERS', icon: 'M6 16V11a6 6 0 1 1 12 0v5l2 2H4zm4 4h4' },
  { to: '/trash', label: 'Корзина', section: 'TRASH', icon: 'M5 7h14M9 7V4h6v3m-8 0 1 13h8l1-13' },
]
const visibleNav = computed(() => nav.filter(n => auth.can(n.section)))
const isActive = (to: string) => (to === '/' ? route.path === '/' : route.path.startsWith(to))

function toggleTheme() {
  dark.value = !dark.value
  document.documentElement.classList.toggle('dark', dark.value)
  localStorage.setItem('crm.theme', dark.value ? 'dark' : 'light')
}
async function logout() {
  await auth.logout()
  router.push('/login')
}
</script>

<template>
  <router-view v-if="!auth.user" />
  <div v-else class="layout">
    <aside :class="{ open: menuOpen }" @click="menuOpen = false">
      <div class="logo"><span class="mark">ST</span> CRM</div>
      <nav>
        <router-link v-for="n in visibleNav" :key="n.to" :to="n.to" :class="{ active: isActive(n.to) }">
          <svg viewBox="0 0 24 24"><path :d="n.icon" /></svg>{{ n.label }}
        </router-link>
      </nav>
      <div class="me">
        <div class="name">{{ auth.user.fullName }}</div>
        <div class="muted">{{ auth.user.roleName }}<template v-if="auth.user.branchName"> · {{ auth.user.branchName }}</template></div>
        <div class="row" style="margin-top: 10px">
          <button class="small" @click.stop="toggleTheme">{{ dark ? 'Светлая' : 'Тёмная' }}</button>
          <button class="small danger" @click.stop="logout">Выйти</button>
        </div>
      </div>
    </aside>
    <main>
      <button class="burger small" @click="menuOpen = !menuOpen">☰ Меню</button>
      <!-- ключ по пути без ?query: смена параметров (выбранный чат) не пересоздаёт страницу -->
      <router-view :key="route.path" />
    </main>
  </div>
  <Toasts />
</template>

<style scoped>
.layout { display: flex; min-height: 100vh; }
aside {
  width: 232px; flex-shrink: 0; background: var(--panel); border-right: 1px solid var(--border);
  display: flex; flex-direction: column; padding: 16px 12px; position: sticky; top: 0; height: 100vh;
}
.logo { font-weight: 700; font-size: 18px; display: flex; align-items: center; gap: 10px; padding: 4px 8px 20px; }
.mark { background: var(--brand); color: #fff; border-radius: 8px; padding: 4px 7px; font-size: 13px; }
nav { display: flex; flex-direction: column; gap: 2px; flex: 1; }
nav a { display: flex; gap: 10px; align-items: center; padding: 9px 10px; border-radius: 10px; color: var(--muted); font-weight: 500; }
nav a:hover { background: var(--hover); color: var(--text); }
nav a.active { background: var(--brand-soft); color: var(--brand); }
nav svg { width: 18px; height: 18px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linejoin: round; stroke-linecap: round; }
.me { border-top: 1px solid var(--border); padding: 12px 8px 0; font-size: 13px; }
.me .name { font-weight: 600; }
main { flex: 1; padding: 24px 28px; min-width: 0; }
.burger { display: none; margin-bottom: 12px; }
@media (max-width: 900px) {
  aside { position: fixed; z-index: 20; left: -260px; transition: left .2s; }
  aside.open { left: 0; }
  .burger { display: inline-block; }
  main { padding: 16px; }
}
</style>
