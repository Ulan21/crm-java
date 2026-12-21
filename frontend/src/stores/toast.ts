import { defineStore } from 'pinia'
import { ApiError } from '../api/http'

interface Toast { id: number; text: string; kind: 'ok' | 'error' }

/** Всплывающие сообщения вместо alert(). */
export const useToast = defineStore('toast', {
  state: () => ({ list: [] as Toast[] }),
  actions: {
    show(text: string, kind: Toast['kind'] = 'ok') {
      const id = Date.now() + Math.random()
      this.list.push({ id, text, kind })
      setTimeout(() => { this.list = this.list.filter(t => t.id !== id) }, kind === 'error' ? 6000 : 3000)
    },
    error(e: unknown) {
      this.show(e instanceof ApiError ? e.message : 'Что-то пошло не так', 'error')
    },
  },
})
