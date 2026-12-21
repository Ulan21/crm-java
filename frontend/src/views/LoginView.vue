<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuth } from '../stores/auth'
import { ApiError } from '../api/http'

const auth = useAuth()
const router = useRouter()
const route = useRoute()
const login = ref('')
const password = ref('')
const error = ref('')
const loading = ref(false)

async function submit() {
  error.value = ''
  loading.value = true
  try {
    await auth.login(login.value, password.value)
    router.push((route.query.next as string) || '/')
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Сервер недоступен'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="wrap">
    <form class="card box" @submit.prevent="submit">
      <div class="logo"><span class="mark">ST</span> CRM</div>
      <label class="field">Логин<input v-model="login" autocomplete="username" autofocus required /></label>
      <label class="field">Пароль<input v-model="password" type="password" autocomplete="current-password" required /></label>
      <div v-if="error" class="error-text">{{ error }}</div>
      <button class="primary" :disabled="loading">{{ loading ? 'Входим…' : 'Войти' }}</button>
    </form>
  </div>
</template>

<style scoped>
.wrap { min-height: 100vh; display: grid; place-items: center; padding: 16px; }
.box { width: 340px; display: flex; flex-direction: column; gap: 14px; padding: 28px; }
.logo { font-weight: 700; font-size: 20px; display: flex; gap: 10px; align-items: center; margin-bottom: 8px; }
.mark { background: var(--brand); color: #fff; border-radius: 8px; padding: 4px 7px; font-size: 13px; }
</style>
