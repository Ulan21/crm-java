import type { Problem, TokenResponse } from './types'

const ACCESS = 'crm.access'
const REFRESH = 'crm.refresh'

export class ApiError extends Error {
  constructor(public problem: Problem) {
    super(problem.detail ?? `Ошибка ${problem.status}`)
  }
}

export const tokens = {
  get access() { return localStorage.getItem(ACCESS) },
  get refresh() { return localStorage.getItem(REFRESH) },
  save(t: TokenResponse) {
    localStorage.setItem(ACCESS, t.accessToken)
    localStorage.setItem(REFRESH, t.refreshToken)
  },
  clear() {
    localStorage.removeItem(ACCESS)
    localStorage.removeItem(REFRESH)
  },
}

/** Вызывается, когда сессию продлить нельзя — стор авторизации отправит на вход. */
let onSessionLost: () => void = () => {}
export function setSessionLostHandler(fn: () => void) { onSessionLost = fn }

/**
 * Один refresh на всех: если access истёк, а параллельно ушло пять запросов,
 * они дождутся одного обновления токена. Иначе пять refresh с одним токеном —
 * и сервер решит, что токен украли (повторное использование), и закроет сессию.
 */
let refreshing: Promise<boolean> | null = null
function refreshOnce(): Promise<boolean> {
  if (!refreshing) {
    refreshing = (async () => {
      const refreshToken = tokens.refresh
      if (!refreshToken) return false
      const res = await fetch('/api/auth/refresh', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken }),
      })
      if (!res.ok) return false
      tokens.save(await res.json())
      return true
    })().finally(() => { refreshing = null })
  }
  return refreshing
}

async function request<T>(method: string, url: string, body?: unknown, retry = true): Promise<T> {
  const headers: Record<string, string> = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (tokens.access) headers.Authorization = `Bearer ${tokens.access}`

  const res = await fetch(url, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })

  if (res.status === 401 && retry && !url.startsWith('/api/auth/login')) {
    if (await refreshOnce()) return request<T>(method, url, body, false)
    tokens.clear()
    onSessionLost()
  }
  if (res.status === 204) return undefined as T
  const text = await res.text()
  const data = text ? JSON.parse(text) : undefined
  if (!res.ok) {
    throw new ApiError({ status: res.status, ...(data ?? {}), detail: data?.detail ?? httpText(res.status) })
  }
  return data as T
}

function httpText(status: number) {
  if (status === 429) return 'Слишком много запросов, подождите немного'
  if (status === 403) return 'Нет доступа'
  if (status >= 500) return 'Сервер недоступен, попробуйте позже'
  return `Ошибка ${status}`
}

export function query(params: Record<string, unknown>) {
  const q = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) {
    if (v === undefined || v === null || v === '') continue
    if (Array.isArray(v)) v.forEach(x => q.append(k, String(x)))
    else q.set(k, String(v))
  }
  const s = q.toString()
  return s ? `?${s}` : ''
}

export const http = {
  get: <T>(url: string) => request<T>('GET', url),
  post: <T>(url: string, body?: unknown) => request<T>('POST', url, body ?? {}),
  put: <T>(url: string, body: unknown) => request<T>('PUT', url, body),
  patchJson: <T>(url: string, body: unknown) => request<T>('PATCH', url, body),
  del: <T>(url: string) => request<T>('DELETE', url),
}
