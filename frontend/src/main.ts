import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { router } from './router'
import { useAuth } from './stores/auth'
import './style.css'

if (localStorage.getItem('crm.theme') === 'dark') document.documentElement.classList.add('dark')

const app = createApp(App).use(createPinia())
await useAuth().init()
app.use(router).mount('#app')
