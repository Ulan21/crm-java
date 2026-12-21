import { defineStore } from 'pinia'
import { http, setSessionLostHandler, tokens } from '../api/http'
import type { Manager, Section, TokenResponse } from '../api/types'

export const useAuth = defineStore('auth', {
  state: () => ({ user: null as Manager | null, ready: false }),
  getters: {
    can: state => (s: Section) => !!state.user?.sections.includes(s),
    isHead: state => state.user?.roleCode === 'ADMIN' || state.user?.roleCode === 'HEAD',
  },
  actions: {
    async init() {
      setSessionLostHandler(() => {
        this.user = null
        if (location.pathname !== '/login') location.assign('/login')
      })
      if (tokens.access || tokens.refresh) {
        try { this.user = await http.get<Manager>('/api/auth/me') } catch { this.user = null }
      }
      this.ready = true
    },
    async login(login: string, password: string) {
      const res = await http.post<TokenResponse>('/api/auth/login', { login, password })
      tokens.save(res)
      this.user = res.user
    },
    async logout() {
      const refreshToken = tokens.refresh
      tokens.clear()
      this.user = null
      if (refreshToken) await http.post('/api/auth/logout', { refreshToken }).catch(() => {})
    },
  },
})
