<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { http, query } from '../api/http'
import type { Chat, ChatChannel, ChatMessage, Manager, Page } from '../api/types'
import { fmtDate, fmtPhone } from '../utils/format'
import { useAuth } from '../stores/auth'
import { useToast } from '../stores/toast'
import Modal from '../components/Modal.vue'

/**
 * Чаты WhatsApp через chat-service (линия ChatApp). Правила как в боевой CRM: новый клиент уходит
 * по кругу менеджерам канала, закрытый чат пропадает из списка до нового сообщения клиента.
 * Список и открытый чат обновляются опросом раз в 4 секунды.
 */
const auth = useAuth()
const toast = useToast()
const route = useRoute()
const router = useRouter()

const view = ref<'mine' | 'all' | 'history'>(auth.isHead ? 'all' : 'mine')
const q = ref('')
const chats = ref<Chat[]>([])
const channels = ref<ChatChannel[]>([])
const openId = ref<number | null>(route.query.id ? Number(route.query.id) : null)
const messages = ref<ChatMessage[]>([])
const draft = ref('')
const sending = ref(false)
const feed = ref<HTMLElement | null>(null)
const transferTo = ref<number | ''>('')
const settings = ref(false)

const open = computed(() => chats.value.find(c => c.id === openId.value) ?? openChat.value)
const openChat = ref<Chat | null>(null)
const members = computed(() => channels.value.find(c => c.id === open.value?.channelId)?.managers ?? [])
const canWrite = computed(() => !!open.value && !open.value.group
  && (open.value.managerId === auth.user?.id || !open.value.managerId || auth.isHead))

async function loadList() {
  try {
    const page = await http.get<Page<Chat>>('/api/chats' + query({ mine: view.value === 'mine' || undefined, closed: view.value === 'history' || undefined, q: q.value, size: 100 }))
    chats.value = page.items
  } catch (e) { toast.error(e) }
}

async function loadMessages(scroll = false) {
  if (!openId.value) return
  const id = openId.value
  try {
    const [chat, list] = await Promise.all([
      http.get<Chat>(`/api/chats/${id}`),
      http.get<ChatMessage[]>(`/api/chats/${id}/messages?limit=100`),
    ])
    if (openId.value !== id) return
    const grew = list.length !== messages.value.length
    openChat.value = chat
    messages.value = list
    if (chat.unread && chat.managerId === auth.user?.id) await http.post(`/api/chats/${id}/read`)
    if (scroll || grew) { await nextTick(); feed.value?.scrollTo({ top: feed.value.scrollHeight }) }
  } catch (e) { toast.error(e) }
}

function select(c: Chat) {
  openId.value = c.id
  messages.value = []
  transferTo.value = ''
  router.replace({ query: { id: c.id } })
  loadMessages(true)
}

async function send() {
  const text = draft.value.trim()
  if (!text || !open.value) return
  sending.value = true
  try {
    if (!open.value.managerId) await http.post(`/api/chats/${open.value.id}/assign`, { managerId: auth.user!.id })
    await http.post(`/api/chats/${open.value.id}/messages`, { text })
    draft.value = ''
    await Promise.all([loadMessages(true), loadList()])
  } catch (e) { toast.error(e) } finally { sending.value = false }
}

async function assign(managerId: number | null, ok: string) {
  try {
    openChat.value = await http.post<Chat>(`/api/chats/${open.value!.id}/assign`, { managerId })
    toast.show(ok)
    transferTo.value = ''
    await loadList()
  } catch (e) { toast.error(e) }
}

async function close(silent: boolean) {
  try {
    await http.post(`/api/chats/${open.value!.id}/close`, { silent })
    toast.show(silent ? 'Чат закрыт' : 'Чат закрыт, клиенту отправлено сообщение о завершении')
    openId.value = null
    openChat.value = null
    router.replace({ query: {} })
    await loadList()
  } catch (e) { toast.error(e) }
}

const mediaLabel = (m: ChatMessage) =>
  m.kind === 'image' ? '📷 Фото' : m.kind === 'video' ? '🎥 Видео' : m.kind === 'audio' ? '🎤 Голосовое' : '📎 ' + (m.fileName || 'Файл')
const statusIcon: Record<string, string> = { PENDING: '🕓', SENT: '✓', DELIVERED: '✓✓', READ: '✓✓', FAILED: '⚠' }
const title = (c: Chat) => c.contactName || (c.phone ? fmtPhone(c.phone) : c.extChatId)

// ---------- Настройки канала (руководитель) ----------
const staff = ref<Manager[]>([])
const draftMembers = ref<Record<number, { on: boolean; inQueue: boolean }>>({})
const closeMsg = ref({ enabled: true, text: '' })
const autoAssign = ref(true)
async function openSettings() {
  try {
    const [list, msg] = await Promise.all([
      http.get<Manager[]>('/api/managers'),
      http.get<{ enabled: boolean; text: string }>('/api/chats/close-message'),
    ])
    staff.value = list.filter(m => m.active && m.sections.includes('CHATS'))
    const ch = channels.value[0]
    autoAssign.value = ch?.autoAssign ?? true
    draftMembers.value = Object.fromEntries(staff.value.map(m => {
      const cur = ch?.managers.find(x => x.managerId === m.id)
      return [m.id, { on: !!cur, inQueue: cur?.inQueue ?? true }]
    }))
    closeMsg.value = msg
    settings.value = true
  } catch (e) { toast.error(e) }
}
async function saveSettings() {
  const ch = channels.value[0]
  if (!ch) return
  try {
    await http.put(`/api/chats/channels/${ch.id}/managers`, {
      autoAssign: autoAssign.value,
      managers: staff.value.filter(m => draftMembers.value[m.id]?.on)
        .map(m => ({ managerId: m.id, managerName: m.fullName, inQueue: draftMembers.value[m.id].inQueue })),
    })
    await http.patchJson('/api/chats/close-message', closeMsg.value)
    channels.value = await http.get<ChatChannel[]>('/api/chats/channels')
    settings.value = false
    toast.show('Настройки канала сохранены')
  } catch (e) { toast.error(e) }
}

let timer: number | undefined
let searchTimer: number | undefined
function searchLater() { clearTimeout(searchTimer); searchTimer = window.setTimeout(loadList, 300) }
onMounted(async () => {
  try { channels.value = await http.get<ChatChannel[]>('/api/chats/channels') } catch (e) { toast.error(e) }
  await loadList()
  // своих чатов нет (новый сотрудник, демо-вход) — показываем все, а если открытых нет — историю
  if (!chats.value.length && view.value === 'mine') { view.value = 'all'; await loadList() }
  if (!chats.value.length && view.value === 'all') { view.value = 'history'; await loadList() }
  if (openId.value) await loadMessages(true)
  timer = window.setInterval(() => { loadList(); loadMessages() }, 4000)
})
onUnmounted(() => clearInterval(timer))
</script>

<template>
  <div class="row">
    <h1>Чаты</h1>
    <span class="muted" style="margin-bottom: 16px">{{ channels.map(c => c.name).join(', ') }}</span>
    <span class="spacer" />
    <button v-if="auth.can('MANAGERS')" style="margin-bottom: 16px" @click="openSettings">Настройки канала</button>
  </div>

  <div class="chats card">
    <aside>
      <div class="row tabs">
        <button :class="{ on: view === 'mine' }" @click="view = 'mine'; loadList()">Мои</button>
        <button :class="{ on: view === 'all' }" @click="view = 'all'; loadList()">Все</button>
        <button :class="{ on: view === 'history' }" title="Вместе с закрытыми" @click="view = 'history'; loadList()">История</button>
      </div>
      <input v-model="q" placeholder="Имя или телефон" @input="searchLater" />
      <div class="list">
        <div v-for="c in chats" :key="c.id" class="item" :class="{ active: c.id === openId }" @click="select(c)">
          <div class="row">
            <b class="name">{{ title(c) }}</b><span class="spacer" />
            <span class="muted small">{{ fmtDate(c.lastMessageAt) }}</span>
          </div>
          <div class="row">
            <span class="preview muted">{{ c.lastDirection === 'OUT' ? 'Вы: ' : '' }}{{ c.lastMessage }}</span>
            <span class="spacer" />
            <span v-if="c.waiting" class="badge waiting" title="Клиенту не ответили 10 минут">ждёт</span>
            <span v-if="c.unread" class="badge unread">{{ c.unread }}</span>
          </div>
          <div class="muted small">{{ c.managerName ?? 'Не назначен' }}<template v-if="c.closed"> · закрыт</template></div>
        </div>
        <div v-if="!chats.length" class="empty">{{ view === 'mine' ? 'Ваших открытых чатов нет' : view === 'history' ? 'Чатов нет' : 'Открытых чатов нет' }}</div>
      </div>
    </aside>

    <section v-if="open" class="dialog">
      <header class="row">
        <div>
          <b>{{ title(open) }}</b>
          <div class="muted small">{{ open.phone ? fmtPhone(open.phone) : '' }} · {{ open.channelName }} ·
            {{ open.managerName ? 'ведёт ' + open.managerName : 'ответственный не назначен' }}</div>
        </div>
        <span class="spacer" />
        <button v-if="!open.managerId" class="small primary" @click="assign(auth.user!.id, 'Чат ваш')">Взять себе</button>
        <template v-if="open.managerId === auth.user?.id || auth.isHead">
          <select v-model="transferTo" class="small">
            <option value="">Передать…</option>
            <option v-for="m in members.filter(m => m.managerId !== open!.managerId)" :key="m.managerId" :value="m.managerId">{{ m.managerName }}</option>
          </select>
          <button class="small" :disabled="!transferTo" @click="assign(Number(transferTo), 'Чат передан')">Передать</button>
          <button class="small" @click="close(false)">Закрыть</button>
          <button class="small" title="Без сообщения клиенту" @click="close(true)">Закрыть молча</button>
        </template>
      </header>

      <div ref="feed" class="feed">
        <div v-for="m in messages" :key="m.id" class="bubble" :class="m.direction === 'IN' ? 'in' : 'out'">
          <div v-if="m.direction === 'OUT' && m.authorName" class="author">{{ m.authorName }}</div>
          <div v-if="m.direction === 'IN' && open.group && m.authorName" class="author">{{ m.authorName }}</div>
          <a v-if="m.mediaUrl" :href="m.mediaUrl" target="_blank" rel="noopener" class="media">
            {{ m.kind === 'image' ? '📷 Фото' : m.kind === 'video' ? '🎥 Видео' : m.kind === 'audio' ? '🎤 Голосовое' : '📎 ' + (m.fileName || 'Файл') }}
          </a>
          <div v-else-if="m.kind !== 'text'" class="media-label">{{ mediaLabel(m) }}</div>
          <div v-if="m.text" class="text">{{ m.text }}</div>
          <div class="meta">
            {{ fmtDate(m.createdAt) }}
            <span v-if="m.direction === 'OUT' && m.status" :class="{ read: m.status === 'READ', failed: m.status === 'FAILED' }"
              :title="m.error ?? m.status">{{ statusIcon[m.status] }}</span>
          </div>
        </div>
        <div v-if="!messages.length" class="empty">Загрузка…</div>
      </div>

      <footer v-if="canWrite" class="row">
        <textarea v-model="draft" rows="2" placeholder="Сообщение клиенту… (Ctrl+Enter — отправить)"
          @keydown.ctrl.enter.prevent="send" />
        <button class="primary" :disabled="!draft.trim() || sending" @click="send">Отправить</button>
      </footer>
      <footer v-else class="muted">{{ open.group ? 'Группа — только чтение' : 'Чат ведёт ' + open.managerName }}</footer>
    </section>
    <section v-else class="dialog empty">Выберите чат слева</section>
  </div>

  <Modal v-if="settings" title="Настройки канала" @close="settings = false">
    <label class="row"><input v-model="autoAssign" type="checkbox" /> Автораспределение новых чатов по кругу</label>
    <table style="margin-top: 12px">
      <thead><tr><th>Сотрудник</th><th>Видит канал</th><th>В очереди</th></tr></thead>
      <tr v-for="m in staff" :key="m.id">
        <td>{{ m.fullName }}<div class="muted small">{{ m.branchName ?? 'Все филиалы' }}</div></td>
        <td><input v-model="draftMembers[m.id].on" type="checkbox" /></td>
        <td><input v-model="draftMembers[m.id].inQueue" type="checkbox" :disabled="!draftMembers[m.id].on" /></td>
      </tr>
    </table>
    <h2 style="margin-top: 20px">Сообщение при закрытии чата</h2>
    <label class="row"><input v-model="closeMsg.enabled" type="checkbox" /> Отправлять клиенту</label>
    <textarea v-model="closeMsg.text" rows="8" style="width: 100%; margin-top: 8px" />
    <div class="row" style="justify-content: flex-end; margin-top: 16px">
      <button @click="settings = false">Отмена</button>
      <button class="primary" @click="saveSettings">Сохранить</button>
    </div>
  </Modal>
</template>

<style scoped>
.chats { display: grid; grid-template-columns: 340px 1fr; padding: 0; height: calc(100vh - 120px); min-height: 480px; overflow: hidden; }
aside { border-right: 1px solid var(--border); display: flex; flex-direction: column; gap: 8px; padding: 12px; min-height: 0; }
.list { overflow-y: auto; flex: 1; margin: 0 -12px; }
.item { padding: 10px 12px; border-bottom: 1px solid var(--border); cursor: pointer; display: flex; flex-direction: column; gap: 2px; }
.item:hover { background: var(--hover); }
.item.active { background: var(--brand-soft); }
.name { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; max-width: 190px; }
.preview { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; max-width: 220px; }
.small { font-size: 12px; }
.badge.unread { background: var(--brand); color: #fff; }
.badge.waiting { background: #fef3c7; color: var(--warn); }
.tabs { gap: 4px; }
.tabs button { border: none; background: none; color: var(--muted); }
.tabs button.on { background: var(--brand-soft); color: var(--brand); }
.dialog { display: flex; flex-direction: column; min-height: 0; }
.dialog.empty { justify-content: center; }
.dialog header { padding: 12px 16px; border-bottom: 1px solid var(--border); }
.feed { flex: 1; overflow-y: auto; padding: 16px; display: flex; flex-direction: column; gap: 8px; background: var(--bg); }
.bubble { max-width: 70%; padding: 8px 12px; border-radius: 12px; background: var(--panel); border: 1px solid var(--border); }
.bubble.out { align-self: flex-end; background: var(--brand-soft); }
.bubble .text { white-space: pre-wrap; word-break: break-word; }
.bubble .author { font-size: 12px; color: var(--brand); font-weight: 600; margin-bottom: 2px; }
.bubble .meta { font-size: 11px; color: var(--muted); text-align: right; margin-top: 2px; }
.bubble .meta .read { color: var(--info); }
.bubble .meta .failed { color: var(--brand); }
.media { color: var(--info); }
.media-label { color: var(--muted); }
.dialog footer { padding: 12px 16px; border-top: 1px solid var(--border); }
.dialog footer textarea { flex: 1; resize: none; }
@media (max-width: 900px) { .chats { grid-template-columns: 1fr; height: auto; } aside { max-height: 320px; } }
</style>
