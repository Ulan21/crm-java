import { createRouter, createWebHistory } from 'vue-router'
import type { Section } from './api/types'
import { useAuth } from './stores/auth'

declare module 'vue-router' {
  interface RouteMeta { section?: Section; public?: boolean }
}

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: () => import('./views/LoginView.vue'), meta: { public: true } },
    { path: '/', component: () => import('./views/DashboardView.vue'), meta: { section: 'DASHBOARD' } },
    { path: '/orders', component: () => import('./views/OrdersView.vue'), meta: { section: 'ORDERS' } },
    { path: '/orders/:id', component: () => import('./views/OrderView.vue'), meta: { section: 'ORDERS' }, props: true },
    { path: '/leads', component: () => import('./views/LeadsView.vue'), meta: { section: 'LEADS' } },
    { path: '/chats', component: () => import('./views/ChatsView.vue'), meta: { section: 'CHATS' } },
    { path: '/clients', component: () => import('./views/ClientsView.vue'), meta: { section: 'CLIENTS' } },
    { path: '/clients/:id', component: () => import('./views/ClientView.vue'), meta: { section: 'CLIENTS' }, props: true },
    { path: '/products', component: () => import('./views/ProductsView.vue'), meta: { section: 'PRODUCTS' } },
    { path: '/managers', component: () => import('./views/ManagersView.vue'), meta: { section: 'MANAGERS' } },
    { path: '/notifications', component: () => import('./views/NotificationsView.vue'), meta: { section: 'MANAGERS' } },
    { path: '/trash', component: () => import('./views/TrashView.vue'), meta: { section: 'TRASH' } },
    { path: '/:rest(.*)*', redirect: '/' },
  ],
})

/** Без входа — на страницу входа; раздел не в роли — на первый доступный. */
router.beforeEach(to => {
  const auth = useAuth()
  if (to.meta.public) return auth.user ? '/' : true
  if (!auth.user) return { path: '/login', query: { next: to.fullPath } }
  if (to.meta.section && !auth.can(to.meta.section)) {
    return auth.can('ORDERS') ? '/orders' : auth.can('LEADS') ? '/leads' : '/login'
  }
  return true
})
